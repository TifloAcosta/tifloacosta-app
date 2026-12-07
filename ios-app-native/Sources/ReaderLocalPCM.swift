import Foundation

/// Canonical PCM encoding shared with Android. Limits accumulated bytes;
/// upstream synthesizer allocations are not included in this budget.
struct ReaderLocalPCM {
    enum Failure: Error, Equatable { case oversized, cancelled, invalidSample, empty }
    private var data = Data(repeating: 0, count: 44)
    let limit: Int
    private(set) var failure: Failure?
    init(limit: Int) { self.limit = min(1_440_044, max(0, limit)) }
    mutating func append(_ samples: [Float], cancelled: () -> Bool) throws {
        if let failure { throw failure }
        if cancelled() { failure = .cancelled; throw Failure.cancelled }
        guard limit >= data.count, samples.count <= (limit-data.count)/2 else {
            failure = .oversized; throw Failure.oversized
        }
        for (index, sample) in samples.enumerated() {
            if index % 1024 == 0 && cancelled() { failure = .cancelled; throw Failure.cancelled }
            guard sample.isFinite else { failure = .invalidSample; throw Failure.invalidSample }
            let bits = UInt16(bitPattern: Int16((max(-1, min(1, sample)) * 32767).rounded(.towardZero)))
            data.append(UInt8(bits & 255)); data.append(UInt8(bits >> 8))
        }
    }
    mutating func finish(cancelled: () -> Bool) throws -> Data {
        if let failure { throw failure }
        if cancelled() { failure = .cancelled; throw Failure.cancelled }
        guard data.count > 44 else { failure = .empty; throw Failure.empty }
        func le(_ n: Int, _ bytes: Int) -> [UInt8] { (0..<bytes).map { UInt8((n >> ($0*8)) & 255) } }
        var h = Array("RIFF".utf8) + le(data.count-8,4) + Array("WAVEfmt ".utf8)
        h += le(16,4) + le(1,2) + le(1,2) + le(24000,4) + le(48000,4) + le(2,2) + le(16,2)
        h += Array("data".utf8) + le(data.count-44,4)
        data.replaceSubrange(0..<44, with: h)
        return data
    }
}
