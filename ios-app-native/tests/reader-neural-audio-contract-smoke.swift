import Foundation
@main struct AudioSmoke {
    static func main() throws {
        typealias C=ReaderNeuralAudioContract
        var pcm=ReaderLocalPCM(limit:1_440_044)
        try pcm.append([0,0.5,-0.5,0],cancelled:{false})
        let wav=try pcm.finish(cancelled:{false})
        precondition(C.validate(wav)?.frames==4)
        precondition(C.validate(wav)?.duration==4.0/24000)
        for offset in [0,4,8,12,16,20,22,24,28,32,34,36,40] {
            var bad=wav;bad[offset] ^= 1
            precondition(C.validate(bad)==nil)
        }
        precondition(C.validate(Data(wav.dropLast()))==nil)
        precondition(C.validate(wav+Data([0,0]))==nil)
        var silent=wav;silent.replaceSubrange(44..<silent.count,with:Data(repeating:0,count:silent.count-44))
        precondition(C.validate(silent)==nil)
        precondition(C.validate(Data(repeating:0,count:44))==nil)
        var pauses = ReaderLocalPCM(limit: 1_440_044)
        let audible = Array(repeating: Float(0.25), count: 2400)
        let quieterButAudible = Array(repeating: Float(0.01), count: 4800)
        try pauses.append(audible + Array(repeating: 0, count: 48000) + quieterButAudible + audible, cancelled:{false})
        let withPauses = try pauses.finish(cancelled:{false})
        let shortened = C.limitQuietPauses(withPauses, seconds: 0.4)
        precondition(C.validate(shortened)?.frames == 2400 + 9600 + 4800 + 2400)
        precondition(Array(shortened[44..<(44+4800)]) == Array(withPauses[44..<(44+4800)]))
        precondition(shortened.suffix(14400) == withPauses.suffix(14400))
        precondition(C.limitQuietPauses(withPauses, seconds: 0) == withPauses)
        precondition(C.limitQuietPauses(withPauses, seconds: .infinity) == withPauses)
        precondition(C.limitQuietPauses(wav, seconds: 0.4) == wav)
        print("Neural canonical WAV smoke passed")
    }
}
