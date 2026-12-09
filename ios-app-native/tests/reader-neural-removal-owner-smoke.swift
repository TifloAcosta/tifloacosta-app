import Foundation

@main
struct ReaderNeuralRemovalOwnerSmoke {
    @MainActor static func main() throws {
        let fm=FileManager.default
        let root=fm.temporaryDirectory.appendingPathComponent(UUID().uuidString,isDirectory:true)
        try fm.createDirectory(at:root,withIntermediateDirectories:false)
        defer {try? fm.removeItem(at:root)}
        let a=ReaderNeuralModelVerifier.Artifact(name:"model.onnx",bytes:3,sha256:"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        let e=String(repeating:"a",count:64),b=String(repeating:"b",count:64),c=String(repeating:"c",count:64)
        func dir(_ id:String)->URL {root.appendingPathComponent("packages/"+id+"/model-"+id,isDirectory:true)}
        for id in [e,b,c] {
            try fm.createDirectory(at:dir(id),withIntermediateDirectories:true)
            try Data("abc".utf8).write(to:dir(id).appendingPathComponent(a.name))
        }
        let owner=ReaderNeuralRemovalOwner.fixture(root:root,known:[e:[a],b:[a],c:[a]])
        precondition(owner.removeVoice("voice-a") == .blocked)
        let refs=ReaderNeuralPackageRegistry.Snapshot(references:["voice-a":[e,b],"voice-b":[e,c]])
        precondition(ReaderNeuralPackageRegistry.write(root,expected:.missing,snapshot:refs))
        #if canImport(CryptoKit)
        precondition(owner.removeVoice("voice-a") == .retained)
        precondition(fm.fileExists(atPath:dir(e).path) && !fm.fileExists(atPath:dir(b).path))
        let lease=owner.acquire([e])!
        precondition(owner.removeVoice("voice-b") == .retained)
        precondition(fm.fileExists(atPath:dir(e).path) && !fm.fileExists(atPath:dir(c).path))
        owner.release(lease)
        precondition(fm.fileExists(atPath:dir(e).path))
        #else
        precondition(owner.removeVoice("voice-a") == .retained)
        precondition(fm.fileExists(atPath:dir(b).path))
        #endif
        print("Reader neural removal owner smoke passed")
    }
}
