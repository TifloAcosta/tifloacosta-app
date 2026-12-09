import Foundation
@main struct SelectionSmoke {
    static func main() {
        typealias S = ReaderNeuralSelection
        let a=String(repeating:"a",count:64), b=String(repeating:"b",count:64)
        let stored=S.Stored.neural(.init(voice:"kokoro:ef_dora",packages:[b,a]))
        let canonical="v1|neural|kokoro:ef_dora|\(a),\(b)"
        precondition(S.encode(stored)==canonical && S.decode(canonical)==stored)
        precondition(S.effective(global:nil,book:nil) == .existingEngine)
        precondition(S.effective(global:canonical,book:nil)==stored)
        precondition(S.effective(global:canonical,book:"v1|existing") == .existingEngine)
        precondition(S.effective(global:"broken",book:canonical)==stored)
        precondition(S.effective(global:canonical,book:"") == .invalid)
        precondition(S.effective(global:"broken",book:nil) == .invalid)
        for bad in ["v2|neural|kokoro:ef_dora|\(a),\(b)","v1|neural|kokoro:ef_dora|\(b),\(a)","v1|neural|kokoro:ef_dora|\(a),\(a)","v1|neural|../voice|\(a)","v1|neural|voice|\(a.uppercased())","v1|neural|voice|","v1|existing|","v1|neural|voice|\(a)\n"] {precondition(S.decode(bad) == .invalid)}
        precondition(S.encode(.neural(.init(voice:"voice",packages:[])))==nil)
        print("Neural selection persistence smoke passed")
    }
}
