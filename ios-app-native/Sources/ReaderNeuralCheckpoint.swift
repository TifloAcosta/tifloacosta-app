import Foundation

// Metadata for one partial artifact, independent of production approval.
// Caller owns the private root exclusively; close/sync the writer before save.
enum ReaderNeuralCheckpoint {
    struct Pin: Equatable {
        let version: String
        let source: String
        let artifact: ReaderNeuralModelVerifier.Artifact
        static func == (lhs: Self, rhs: Self) -> Bool {
            lhs.version == rhs.version && lhs.source == rhs.source &&
            lhs.artifact.name == rhs.artifact.name && lhs.artifact.bytes == rhs.artifact.bytes &&
            lhs.artifact.sha256 == rhs.artifact.sha256
        }
    }
    struct Saved {
        let stageName: String
        let pin: Pin
        let resume: ReaderNeuralTransferPolicy.Resume
    }
    private struct Record: Codable {
        let schema: Int
        let stage: String
        let version: String
        let source: String
        let name: String
        let bytes: Int64
        let sha256: String
        let offset: Int64
        let etag: String
    }
    private static let name = ".transfer-checkpoint.json"
    private static let maxBytes = 16 * 1024

    private static func safeDirectory(_ url: URL) -> Bool {
        guard url.isFileURL,
              let v = try? url.resourceValues(forKeys: [.isDirectoryKey,.isSymbolicLinkKey])
        else { return false }
        return v.isDirectory == true && v.isSymbolicLink == false
    }
    private static func valid(_ root: URL, _ value: Saved, _ expected: Pin) -> Bool {
        guard value.pin == expected,
              expected.version.range(of: #"\A[a-z0-9][a-z0-9_-]{0,95}\z"#, options: .regularExpression) != nil,
              value.stageName.range(of: #"\A\.stage-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}\z"#, options: .regularExpression) != nil,
              expected.source.utf8.count <= 4096, ReaderNeuralTransferPolicy.validSource(expected.source),
              ReaderNeuralModelVerifier.requiredBytes([expected.artifact]) != nil,
              value.resume.offset > 0, value.resume.offset < expected.artifact.bytes,
              value.resume.etag.utf8.count <= 1024,
              ReaderNeuralTransferPolicy.strongETag(value.resume.etag) != nil,
              safeDirectory(root) else { return false }
        let stage = root.appendingPathComponent(value.stageName, isDirectory: true)
        let file = stage.appendingPathComponent(expected.artifact.name)
        guard safeDirectory(stage),
              let v = try? file.resourceValues(forKeys: [.isRegularFileKey,.isSymbolicLinkKey,.fileSizeKey])
        else { return false }
        return v.isRegularFile == true && v.isSymbolicLink == false &&
            v.fileSize.map({ Int64($0) }) == value.resume.offset
    }
    static func save(_ root: URL, _ value: Saved, expected: Pin) -> Bool {
        guard valid(root,value,expected) else { return false }
        let a = expected.artifact
        let r = Record(schema:1,stage:value.stageName,version:expected.version,source:expected.source,
            name:a.name,bytes:a.bytes,sha256:a.sha256,offset:value.resume.offset,etag:value.resume.etag)
        do {
            let data = try JSONEncoder().encode(r)
            guard data.count <= maxBytes else { return false }
            try data.write(to: root.appendingPathComponent(name), options: .atomic)
            return true
        } catch { return false }
    }
    static func load(_ root: URL, expected: Pin) -> Saved? {
        guard safeDirectory(root) else { return nil }
        let url = root.appendingPathComponent(name)
        do {
            let v = try url.resourceValues(forKeys: [.isRegularFileKey,.isSymbolicLinkKey,.fileSizeKey])
            guard v.isRegularFile == true, v.isSymbolicLink == false,
                  let size = v.fileSize, size > 0, size <= maxBytes else { return nil }
            let r = try JSONDecoder().decode(Record.self, from: Data(contentsOf: url))
            guard r.schema == 1 else { return nil }
            let s = Saved(stageName:r.stage,pin:Pin(version:r.version,source:r.source,
                artifact:.init(name:r.name,bytes:r.bytes,sha256:r.sha256)),
                resume:.init(offset:r.offset,etag:r.etag))
            return valid(root,s,expected) ? s : nil
        } catch { return nil }
    }
    static func clear(_ root: URL) -> Bool {
        guard safeDirectory(root) else { return false }
        do { try FileManager.default.removeItem(at: root.appendingPathComponent(name)); return true }
        catch let e as NSError where e.domain == NSCocoaErrorDomain && e.code == NSFileNoSuchFileError { return true }
        catch { return false }
    }
}
