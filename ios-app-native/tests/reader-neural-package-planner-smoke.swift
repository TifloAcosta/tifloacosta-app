import Foundation

@main
struct ReaderNeuralPackagePlannerSmoke {
    static func main() {
        typealias P = ReaderNeuralPackagePlanner
        let e = String(repeating:"a",count:64), a = String(repeating:"b",count:64)
        let b = String(repeating:"c",count:64), v2 = String(repeating:"d",count:64)
        let packages: [P.Package] = [.init(id:e,bytes:1000),.init(id:a,bytes:20),
            .init(id:b,bytes:30),.init(id:v2,bytes:1100)]
        let voices: [P.Voice] = [.init(id:"a",packages:[e,a]),.init(id:"b",packages:[e,b]),
            .init(id:"a-v2",packages:[v2,a])]
        func plan(_ selected:Set<String>,_ installed:Set<String> = [],
                  _ leased:Set<String> = [],_ pending:Set<String> = []) -> P.Plan? {
            P.plan(packages:packages,voices:voices,selected:selected,
                   verifiedInstalled:installed,leased:leased,pending:pending)
        }
        precondition(plan(["a","b"])?.additionalBytes == 1050)
        let p = plan(["a","b"],[e,a])!
        precondition(p.download == [b] && p.reuse == [e,a] && p.additionalBytes == 30)
        precondition(plan(["b"],[e,a,b])?.removable == [a])
        precondition(plan([],[e,a,b],[e])?.removable == [a,b])
        precondition(plan([],[e,a,b],[e],[a])?.removable == [b])
        precondition(plan([],[e,a,b])?.removable == [e,a,b])
        let update = plan(["a-v2"],[e,a],[e])!
        precondition(update.download == [v2] && update.additionalBytes == 1100 && update.removable.isEmpty)
        precondition(plan(["unknown"]) == nil)
        precondition(plan([],[],["unknown"]) == nil)
        precondition(P.plan(packages:packages+[packages[0]],voices:voices,selected:[],verifiedInstalled:[],leased:[],pending:[]) == nil)
        precondition(P.plan(packages:packages,voices:voices+[.init(id:"broken",packages:["missing"])],selected:[],verifiedInstalled:[],leased:[],pending:[]) == nil)
        let overflow:[P.Package] = [.init(id:e,bytes:Int64.max),.init(id:a,bytes:1)]
        precondition(P.plan(packages:overflow,voices:[voices[0]],selected:["a"],verifiedInstalled:[],leased:[],pending:[]) == nil)
        print("Reader neural package planner smoke passed")
    }
}
