import Foundation
import AVFoundation

@main struct NeuralPitchPlayerSmoke {
    static func main() throws {
        typealias C = ReaderNeuralAudioContract
        var pcm = ReaderLocalPCM(limit: 1_440_044)
        // 440 Hz tone for one second on the canonical 24 kHz timebase.
        try pcm.append((0..<24_000).map { Float(0.3 * sin(2 * Double.pi * 440 * Double($0) / 24_000)) }, cancelled: { false })
        let original = try pcm.finish(cancelled: { false })
        precondition(C.validate(original)?.frames == 24_000)
        for pitch in [0.8, 0.9, 1.0, 1.1, 1.2] {
            let wave = C.playbackWave(original, pitchRatio: pitch)
            precondition(wave.count == original.count && wave.suffix(48_000) == original.suffix(48_000))
            let player = try AVAudioPlayer(data: wave)
            precondition(abs(player.duration - 1/pitch) < 0.025)
            for rate in [0.75, 1.0, 1.5] {
                player.enableRate = true
                player.rate = C.playerRate(readingRate: rate, pitchRatio: pitch)
                precondition(abs(Double(player.rate) * pitch - rate) < 0.001)
                precondition(abs(player.duration / Double(player.rate) - 1/rate) < 0.035)
            }
        }
        precondition(C.playbackWave(original, pitchRatio: 1) == original)
        precondition(C.playbackWave(original, pitchRatio: .infinity) == original)
        print("Neural pitch: valid AVAudioPlayer clips, preserved PCM, independently compensated rate")
    }
}
