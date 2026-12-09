import Foundation
@main struct SynthesisSmoke {
    static func main() throws {
        typealias G=ReaderNeuralReadingGate
        typealias S=ReaderNeuralSynthesis<Int,String>
        let choice=G.Choice(voice:"fixture",packages:["p"])
        var events:[String]=[], cancelled=false, invalid=false, lateCancel=false
        let s=S(acquire:{c in precondition(c==choice);events.append("acquire");return 1},
                release:{_ in events.append("release")},
                render:{handle,text,stop in
                    precondition(handle=="fixture" && text==" Hola. ")
                    events.append("render")
                    if lateCancel { cancelled=true }
                    if invalid { return Data([0]) }
                    var pcm=ReaderLocalPCM(limit:1_440_044)
                    try pcm.append([0.25,-0.25],cancelled:{false})
                    return try pcm.finish(cancelled:{false})
                },shutdown:{_ in events.append("close")})
        do {try s.open(.denied){_ in fatalError()};fatalError()} catch ReaderNeuralSession<Int,String>.Failure.denied {}
        precondition(events.isEmpty)
        try s.open(.ready(choice)){_ in events.append("open");return "fixture"}
        do {_ = try s.synthesize("  ",cancelled:{false});fatalError()} catch S.Failure.emptyText {}
        do {_ = try s.synthesize(" Hola. ",cancelled:{true});fatalError()} catch S.Failure.cancelled {}
        precondition(events==["acquire","open"])
        let audio=try s.synthesize(" Hola. ",cancelled:{false})
        precondition(audio.frames==2 && audio.wav.count==48)
        invalid=true
        do {_ = try s.synthesize(" Hola. ",cancelled:{false});fatalError()} catch S.Failure.invalidAudio {}
        invalid=false;lateCancel=true
        do {_ = try s.synthesize(" Hola. ",cancelled:{cancelled});fatalError()} catch S.Failure.cancelled {}
        try s.close();try s.close()
        precondition(events==["acquire","open","render","render","render","close","release"])
        print("Neural synthesis smoke passed")
    }
}
