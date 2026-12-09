import Foundation

@main
struct ReaderNeuralPackageRegistrySmoke {
    static func main() throws {
        typealias R = ReaderNeuralPackageRegistry
        let fm = FileManager.default
        let root = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString,isDirectory:true)
        try fm.createDirectory(at:root,withIntermediateDirectories:false)
        defer { try? fm.removeItem(at:root) }
        let e = String(repeating:"a",count:64), a = String(repeating:"b",count:64), b = String(repeating:"c",count:64)
        let installed:Set<String> = [e,a,b]
        let missing = R.read(root)
        precondition(missing == .missing)
        precondition(R.removable(missing,verifiedInstalled:installed,leased:[],pending:[]) == nil)
        let original = R.Snapshot(references:["kokoro:ef_dora":[e,a],"kokoro:em_alex":[e,b]])
        precondition(R.write(root,expected:missing,snapshot:original))
        let saved = R.read(root)
        precondition(saved == .ready(original))
        precondition(R.removable(saved,verifiedInstalled:installed,leased:[],pending:[]) == [])
        let next = R.Snapshot(references:["kokoro:em_alex":[e,b]])
        precondition(!R.write(root,expected:missing,snapshot:next))
        precondition(R.write(root,expected:saved,snapshot:next))
        precondition(R.removable(R.read(root),verifiedInstalled:installed,leased:[],pending:[]) == [a])
        precondition(R.removable(R.read(root),verifiedInstalled:installed,leased:[a],pending:[]) == [])
        precondition(R.removable(R.read(root),verifiedInstalled:installed,leased:[],pending:[a]) == [])
        try Data("broken".utf8).write(to:root.appendingPathComponent("voice-packages.json"))
        let invalid = R.read(root)
        precondition(invalid == .invalid)
        precondition(R.removable(invalid,verifiedInstalled:installed,leased:[],pending:[]) == nil)
        precondition(!R.write(root,expected:invalid,snapshot:.init(references:[:])))
        print("Reader neural package registry smoke passed")
    }
}
