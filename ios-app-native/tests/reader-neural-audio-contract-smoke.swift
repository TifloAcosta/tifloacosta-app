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
        print("Neural canonical WAV smoke passed")
    }
}
