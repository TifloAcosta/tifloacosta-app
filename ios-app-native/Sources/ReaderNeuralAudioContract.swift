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
    // Reduce only runs of very quiet 10 ms blocks. Never cut audible blocks
    // or change the ticket/source offset. Preserve both ends of a quiet run.
    // The existing RIFF contract is checked before and after the edit.
    static func limitQuietPauses(_ input: Data, seconds: Double) -> Data {
        let wav = Data(input)
        guard seconds.isFinite, (0.25...2.0).contains(seconds), let clip = validate(wav) else { return wav }
        let block = 240 // 10 ms at the canonical 24 kHz
        let cap = Int((seconds * 100).rounded())
        let count = clip.frames / block
        guard count > cap else { return wav }
        var removals = [Range<Int>]()
        wav.withUnsafeBytes { (bytes: UnsafeRawBufferPointer) in
            var start: Int?
            func close(at end: Int) {
                guard let first = start else { return }
                if end - first > cap {
                    let before = cap / 2
                    let after = cap - before
                    removals.append((44 + (first + before) * block * 2)..<(44 + (end - after) * block * 2))
                }
                start = nil
            }
            for index in 0..<count {
                let first = 44 + index * block * 2
                var quiet = true
                for offset in stride(from: first, to: first + block * 2, by: 2) {
                    let sample = Int(Int16(bitPattern: UInt16(bytes[offset]) | UInt16(bytes[offset + 1]) << 8))
                    if abs(sample) > 64 { quiet = false; break }
                }
                if quiet { if start == nil { start = index } }
                else { close(at: index) }
            }
            close(at: count)
        }
        guard !removals.isEmpty else { return wav }
        var output = Data(capacity: wav.count)
        var offset = 0
        for removal in removals {
            output.append(wav[offset..<removal.lowerBound])
            offset = removal.upperBound
        }
        output.append(wav[offset..<wav.count])
        func sizeBytes(_ value: Int) -> [UInt8] { (0..<4).map { UInt8((value >> (8 * $0)) & 255) } }
        output.replaceSubrange(4..<8, with: sizeBytes(output.count - 8))
        output.replaceSubrange(40..<44, with: sizeBytes(output.count - 44))
        return validate(output) == nil ? wav : output
    }
    // Playback-only WAV: interpret these same PCM frames at a proportional
    // sample rate to change pitch. The canonical 24 kHz queue/export data is
    // never rewritten. AVAudioPlayer rate independently preserves pitch.
    static func playbackWave(_ input: Data, pitchRatio: Double) -> Data {
        guard pitchRatio != 1, pitchRatio.isFinite, (0.8...1.2).contains(pitchRatio),
              validate(input) != nil else { return input }
        let sampleRate = Int((24_000 * pitchRatio).rounded())
        func le(_ value: Int) -> [UInt8] { (0..<4).map { UInt8((value >> (8 * $0)) & 255) } }
        var result = Data(input)
        result.replaceSubrange(24..<28, with: le(sampleRate))
        result.replaceSubrange(28..<32, with: le(sampleRate * 2))
        return result
    }
    static func playerRate(readingRate: Double, pitchRatio: Double) -> Float {
        let pitch = pitchRatio.isFinite && (0.8...1.2).contains(pitchRatio) ? pitchRatio : 1
        let rate = readingRate.isFinite ? readingRate : 1
        return Float(max(0.5,min(2,rate / pitch)))
    }
}
