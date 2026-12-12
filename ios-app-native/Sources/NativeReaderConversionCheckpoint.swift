import Foundation
import CryptoKit

/// Only the conversion owner installs this task-local context. Independent
/// previews and ordinary reading never create or reuse conversion fragments.
enum NativeConversionCheckpointContext {
    @TaskLocal static var current: NativeReaderConversionCheckpoint?
    struct PhononConfiguration: Sendable {
        let language: String
        let revision: String
        func validate() throws {
            guard NativePhononModelStore.resumeRevision == revision else {
                throw NativeReaderConversionCheckpoint.Failure.different
            }
        }
    }
    @TaskLocal static var phononConfiguration: PhononConfiguration?
}

actor NativeReaderConversionCheckpoint {
    enum Failure: Error { case different, uncertain, corrupt, storage }
    private let directory: URL
    private let remote: Bool
    private var ordinal = 0
    private let clipLimit = 16 * 1024 * 1024

    static func folder() throws -> URL {
        try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                    appropriateFor: nil, create: true)
            .appendingPathComponent("ReaderConversionCheckpoint-v1", isDirectory: true)
    }

    static var exists: Bool {
        guard let url = try? folder() else { return false }
        return FileManager.default.fileExists(atPath: url.path)
    }

    static func discard() throws {
        let url = try folder()
        if FileManager.default.fileExists(atPath: url.path) { try FileManager.default.removeItem(at: url) }
    }

    static func authorizeRetry() throws {
        let url = try folder()
        guard FileManager.default.fileExists(atPath: url.path) else { return }
        let files = try FileManager.default.contentsOfDirectory(at: url, includingPropertiesForKeys: [.isRegularFileKey, .isSymbolicLinkKey])
        for file in files where file.lastPathComponent.range(of: #"^[0-9]+-[a-f0-9]{64}\.pending$"#, options: .regularExpression) != nil {
            let properties = try file.resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey])
            guard properties.isRegularFile == true, properties.isSymbolicLink != true else { throw Failure.corrupt }
            try FileManager.default.removeItem(at: file)
        }
    }

    static func hash(_ fields: [String]) -> String {
        var hasher = SHA256()
        for field in fields {
            let bytes = Data(field.utf8)
            var length = UInt64(bytes.count).bigEndian
            withUnsafeBytes(of: &length) { hasher.update(data: Data($0)) }
            hasher.update(data: bytes)
        }
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
    }

    private static func write(_ data: Data, to url: URL) throws {
        try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    init(fields: [String], remote: Bool) throws {
        self.remote = remote
        var root = try Self.folder()
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try root.setResourceValues(values)
        directory = root
        let identity = Self.hash(fields)
        let manifest = root.appendingPathComponent("identity")
        if FileManager.default.fileExists(atPath: manifest.path) {
            let size = try manifest.resourceValues(forKeys: [.fileSizeKey]).fileSize
            guard size == 64, try String(contentsOf: manifest, encoding: .utf8) == identity else { throw Failure.different }
        } else {
            guard try FileManager.default.contentsOfDirectory(atPath: root.path).isEmpty else { throw Failure.corrupt }
            try Self.write(Data(identity.utf8), to: manifest)
        }
    }

    func render(text: String, voice: String, synthesize: () async throws -> Data) async throws -> Data {
        try Task.checkCancellation()
        let name = String(ordinal) + "-" + Self.hash([text, voice])
        ordinal += 1
        let clip = directory.appendingPathComponent(name + ".wav")
        let marker = directory.appendingPathComponent(name + ".pending")
        let fm = FileManager.default
        if fm.fileExists(atPath: clip.path) {
            let size = try clip.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
            guard size >= 76, size <= clipLimit + 32 else { throw Failure.corrupt }
            let bytes = try Data(contentsOf: clip)
            let wav = Data(bytes.dropFirst(32))
            guard Data(bytes.prefix(32)) == Data(SHA256.hash(data: wav)),
                  !(try NativeGeminiAudioExport.pcm(wav)).isEmpty else { throw Failure.corrupt }
            if fm.fileExists(atPath: marker.path) { try fm.removeItem(at: marker) }
            return wav
        }
        if remote && fm.fileExists(atPath: marker.path) { throw Failure.uncertain }
        let attrs = try fm.attributesOfFileSystem(forPath: directory.path)
        guard let free = attrs[.systemFreeSize] as? NSNumber, free.int64Value > Int64(clipLimit * 4) else { throw Failure.storage }
        if remote {
            let files = try fm.contentsOfDirectory(at: directory, includingPropertiesForKeys: [.fileSizeKey])
            let used = try files.reduce(Int64(0)) { $0 + Int64(try $1.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0) }
            guard used + Int64(clipLimit + 32) <= 256 * 1024 * 1024 else { throw Failure.storage }
            // Write the marker before the remote request. Never silently retry a
            // request that might have reached the provider but lost its reply.
            try Self.write(Data([1]), to: marker)
        }
        let wav = try await synthesize()
        guard wav.count <= clipLimit, !(try NativeGeminiAudioExport.pcm(wav)).isEmpty else { throw Failure.corrupt }
        try Self.write(Data(SHA256.hash(data: wav)) + wav, to: clip)
        if remote { try fm.removeItem(at: marker) }
        try Task.checkCancellation()
        return wav
    }
}
