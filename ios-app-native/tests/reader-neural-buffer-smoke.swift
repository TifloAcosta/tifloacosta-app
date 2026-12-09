import Foundation
@main struct Smoke {
    static func main() {
        var q = ReaderNeuralBuffer(total: 100, position: 10)
        precondition(q.reserve(start: 11, end: 20) == nil)
        let a = q.reserve(start: 10, end: 20)!
        let b = q.reserve(start: 20, end: 30)!
        precondition(!q.canReserve && q.reserve(start: 30, end: 40) == nil)
        precondition(q.generated(b) && q.beginPlayback() == nil && q.position == 10)
        precondition(q.generated(a) && !q.generated(a))
        precondition(q.beginPlayback() == a && q.beginPlayback() == nil)
        precondition(!q.completed(b) && q.position == 10)
        precondition(q.completed(a) && q.position == 20 && q.canReserve)
        let c = q.reserve(start: 30, end: 40)!
        precondition(q.beginPlayback() == b && q.failed(c))
        precondition(q.position == 20 && !q.completed(b) && !q.generated(c))
        let retry = q.reserve(start: 20, end: 30)!
        precondition(retry != b && q.generated(retry) && q.beginPlayback() == retry)
        q.cancel(); precondition(q.position == 20 && !q.completed(retry))
        q.seek(90); precondition(q.reserve(start: 90, end: 101) == nil)
        let last = q.reserve(start: 90, end: 100)!
        precondition(q.generated(last) && q.beginPlayback() == last && q.completed(last))
        precondition(q.position == 100 && !q.canReserve && !q.failed(last))
        print("Neural buffer smoke passed")
    }
}
