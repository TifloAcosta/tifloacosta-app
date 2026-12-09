import Foundation

// Local runtime adapter boundary, not a general-purpose WAV parser.
// All local adapters must normalize to the existing export timebase first.
// A valid header does not prove that the entire requested text was spoken.
enum ReaderNeuralAudioContract {
    struct Clip: Equatable {
        let frames: Int
        var duration: Double { Double(frames) / 24_000 }
    }
    static func validate(_ wav: Data) -> Clip? {
        guard wav.count >= 46, wav.count <= 1_440_044 else { return nil }
        return wav.withUnsafeBytes { (b: UnsafeRawBufferPointer) -> Clip? in
            func le(_ offset: Int, _ count: Int) -> UInt32 {
                var value: UInt32 = 0
                for i in 0..<count { value |= UInt32(b[offset+i]) << (8*i) }
                return value
            }
            func tag(_ offset: Int, _ value: String) -> Bool {
                value.utf8.enumerated().allSatisfy { b[offset+$0.offset] == $0.element }
            }
            let bytes = b.count - 44
            guard tag(0,"RIFF"), le(4,4) == UInt32(b.count-8),
                  tag(8,"WAVE"), tag(12,"fmt "), le(16,4)==16,
                  le(20,2)==1, le(22,2)==1, le(24,4)==24000,
                  le(28,4)==48000, le(32,2)==2, le(34,2)==16,
                  tag(36,"data"), le(40,4)==UInt32(bytes), bytes.isMultiple(of:2)
            else { return nil }
            // Nonblank speech requests must not be accepted as digital silence.
            guard (44..<b.count).contains(where: { b[$0] != 0 }) else { return nil }
            return Clip(frames:bytes/2)
        }
    }
}
