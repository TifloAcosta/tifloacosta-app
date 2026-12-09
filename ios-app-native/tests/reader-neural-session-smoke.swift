import Foundation
@main struct SessionSmoke {
    enum Probe: Error { case failed }
    static func main() throws {
        typealias G = ReaderNeuralReadingGate
        let c = G.Choice(voice:"fixture", packages:["p"])
        var events:[String]=[]
        var allowed=true
        let s=ReaderNeuralSession<Int,String>(acquire:{ choice in
            precondition(choice==c); events.append("acquire"); return allowed ? 1:nil
        },release:{ n in precondition(n==1); events.append("release") })
        do { try s.open(.denied){_ in fatalError()};fatalError() } catch ReaderNeuralSession<Int,String>.Failure.denied {}
        precondition(events.isEmpty)
        allowed=false
        do { try s.open(.ready(c)){_ in fatalError()};fatalError() } catch ReaderNeuralSession<Int,String>.Failure.unavailable {}
        precondition(events==["acquire"]); allowed=true;events=[]
        do { try s.open(.ready(c)){_ in events.append("open");throw Probe.failed};fatalError() } catch Probe.failed {}
        precondition(events==["acquire","open","release"]);events=[]
        try s.open(.ready(c)){_ in events.append("open");return "handle"}
        do { try s.open(.ready(c)){_ in fatalError()};fatalError() } catch ReaderNeuralSession<Int,String>.Failure.busy {}
        let value=try s.withHandle{$0};precondition(value=="handle")
        do { try s.close{_ in events.append("closeFail");throw Probe.failed};fatalError() } catch ReaderNeuralSession<Int,String>.Failure.closeFailed {}
        precondition(events==["acquire","open","closeFail"])
        do { _ = try s.withHandle{_ in fatalError()};fatalError() } catch ReaderNeuralSession<Int,String>.Failure.unavailable {}
        try s.close{_ in events.append("close")}
        try s.close{_ in fatalError()}
        precondition(events==["acquire","open","closeFail","close","release"])
        do { _ = try s.withHandle{_ in fatalError()};fatalError() } catch ReaderNeuralSession<Int,String>.Failure.unavailable {}
        events=[]
        do { try s.openRecoverable(.ready(c)){_ in events.append("partial");return .failedPartial("partial")};fatalError() }
        catch ReaderNeuralSession<Int,String>.Failure.partialOpen {}
        precondition(events==["acquire","partial"])
        do { _ = try s.withHandle{_ in fatalError()};fatalError() } catch ReaderNeuralSession<Int,String>.Failure.unavailable {}
        do { try s.openRecoverable(.ready(c)){_ in fatalError()};fatalError() } catch ReaderNeuralSession<Int,String>.Failure.busy {}
        do { try s.close{h in precondition(h=="partial");events.append("retryFail");throw Probe.failed};fatalError() }
        catch ReaderNeuralSession<Int,String>.Failure.closeFailed {}
        precondition(events==["acquire","partial","retryFail"])
        try s.close{h in precondition(h=="partial");events.append("retryOK")}
        precondition(events==["acquire","partial","retryFail","retryOK","release"])
        events=[]
        do { try s.openRecoverable(.ready(c)){_ in .failedClean(Probe.failed)};fatalError() } catch Probe.failed {}
        precondition(events==["acquire","release"])
        print("Neural session smoke passed")
    }
}
