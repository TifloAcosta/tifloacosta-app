import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

/// Private cache record, not the library's authoritative text position.
/// CRC detects accidental damage. Native library offsets are used.
struct ReaderPhononCheckpoint {
    static let maxAudio = 1_440_044
    static let maxIdentity = 4096
    static let maxRecord = maxAudio + maxIdentity + 32
    let identity: String
    let start: Int
    let end: Int
    let frame: Int
    let data: Data

    #if canImport(CryptoKit)
    static func identity(document: String, source: String, narration: String,
                         revision: String, voice: String, language: String) -> String? {
        func digest(_ text: String) -> String {
            SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
        }
        let fields = [document, digest(source), digest(narration), revision, voice, language, "phonon-wav-v2-ios"]
        guard !revision.isEmpty, fields.allSatisfy({ $0.utf8.count <= 512 }) else { return nil }
        return "TL-NATIVE-2:" + fields.map { "\($0.utf8.count):\($0)" }.joined()
    }
    #endif

    init?(identity: String, start: Int, end: Int, frame: Int, data: Data) {
        guard !identity.isEmpty, identity.utf8.count <= Self.maxIdentity,
              start >= 0, end > start, end <= Int(Int32.max), end-start <= 240,
              data.count >= 46, data.count <= Self.maxAudio else { return nil }
        let d = [UInt8](data.prefix(44))
        func u16(_ i: Int) -> Int { Int(d[i]) | Int(d[i+1]) << 8 }
        func u32(_ i: Int) -> Int { u16(i) | u16(i+2) << 16 }
        func tag(_ i: Int, _ s: String) -> Bool { Array(d[i..<i+4]) == Array(s.utf8) }
        guard tag(0,"RIFF"), tag(8,"WAVE"), tag(12,"fmt "), tag(36,"data"),
              u32(4) == data.count - 8, u32(16) == 16, u16(20) == 1,
              u16(22) == 1, u32(24) == 24000, u32(28) == 48000,
              u16(32) == 2, u16(34) == 16, u32(40) == data.count - 44,
              u32(40) % 2 == 0, frame >= 0, frame < (data.count-44)/2 else { return nil }
        self.identity = identity; self.start = start; self.end = end; self.frame = frame; self.data = data
    }

    private static func crc(_ d: Data) -> UInt32 {
        var c: UInt32 = 0xffffffff
        for b in d { c ^= UInt32(b); for _ in 0..<8 { c = (c >> 1) ^ ((c & 1) == 1 ? 0xedb88320 : 0) } }
        return c ^ 0xffffffff
    }

    func encode() -> Data {
        var d = Data("TLCP0001".utf8)
        func put(_ v: UInt32) { for i in 0..<4 { d.append(UInt8(truncatingIfNeeded: v >> (i*8))) } }
        for v in [start,end,frame,identity.utf8.count,data.count] { put(UInt32(v)) }
        d.append(contentsOf: identity.utf8); d.append(data); put(Self.crc(d)); return d
    }

    static func decode(_ d: Data, identity: String, cursor: Int) -> Self? {
        guard d.count >= 32, d.count <= maxRecord, d.prefix(8) == Data("TLCP0001".utf8) else { return nil }
        let b = [UInt8](d.prefix(28))
        func u(_ p: Int) -> Int { (0..<4).reduce(0) { $0 | Int(b[p+$1]) << ($1*8) } }
        let start = u(8), end = u(12), frame = u(16), n = u(20), a = u(24)
        guard n > 0, n <= maxIdentity, a >= 46, a <= maxAudio, d.count == 32+n+a, start == cursor else { return nil }
        let stored = d.suffix(4).enumerated().reduce(UInt32(0)) { $0 | UInt32($1.element) << ($1.offset*8) }
        guard crc(Data(d.dropLast(4))) == stored,
              Data(d[28..<28+n]) == Data(identity.utf8) else { return nil }
        return Self(identity:identity,start:start,end:end,frame:frame,data:Data(d[28+n..<28+n+a]))
    }
}

#if os(iOS)
/// FIFO disk I/O, off the main actor. Keep only the latest block in private
/// Caches (not iCloud/backup); eviction falls back to the library text cursor.
enum ReaderPhononCheckpointStore {
    private static let queue = DispatchQueue(label: "tiflo.reader.phonon.checkpoint", qos: .utility)
    private static var url: URL {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("reader-phonon-checkpoint.bin")
    }
    static func save(_ value: ReaderPhononCheckpoint) {
        queue.async {
            try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try? value.encode().write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        }
    }
    static func invalidate() {
        queue.async { try? FileManager.default.removeItem(at: url) }
    }
    static func load(identity: String, cursor: Int, completion: @escaping (ReaderPhononCheckpoint?) -> Void) {
        queue.async {
            var value: ReaderPhononCheckpoint?
            if let handle = try? FileHandle(forReadingFrom: url) {
                defer { try? handle.close() }
                if let data = try? handle.read(upToCount: ReaderPhononCheckpoint.maxRecord + 1) {
                    value = ReaderPhononCheckpoint.decode(data, identity: identity, cursor: cursor)
                }
            }
            let result = value
            DispatchQueue.main.async { completion(result) }
        }
    }
}
#endif
