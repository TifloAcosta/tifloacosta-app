import Foundation

@main
struct ReaderNeuralInstallPresentationSmoke {
    static func main() {
        typealias P = ReaderNeuralInstallPresentation
        precondition(P.State(phase:.blocked).actions.isEmpty)
        let space=P.State(phase:.insufficientSpace)
        precondition(space.actions == [.retry,.cancel] && space.percent == nil)
        for language in ["es","en","pt","fr","de","it"] {precondition(!P.status(space,language:language).isEmpty)}
        let d = P.State(phase:.downloading,completed:50,total:100)
        precondition(d.percent == 50 && d.actions == [.pause,.cancel])
        precondition(P.State(phase:.downloading,completed:101,total:100).percent == nil)
        precondition(P.State(phase:.downloading,completed:50,total:0).percent == nil)
        precondition(P.State(phase:.paused).actions == [.resume,.cancel])
        precondition(P.State(phase:.verifying).actions.isEmpty)
        precondition(P.State(phase:.installed).actions == [.remove])
        for language in ["es","en","pt","fr","de","it"] {
            for index in 0...19 { precondition(!P.text(index,language:language).isEmpty) }
        }
        print("Reader neural install presentation smoke passed")
    }
}
