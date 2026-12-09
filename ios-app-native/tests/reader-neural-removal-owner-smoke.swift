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
        precondition(owner.cleanupUnused(expected:[e]) == .blocked)
        let refs=ReaderNeuralPackageRegistry.Snapshot(references:["voice-a":[e,b],"voice-b":[e,c]])
        precondition(ReaderNeuralPackageRegistry.write(root,expected:.missing,snapshot:refs))
        #if canImport(CryptoKit)
        precondition(owner.removeVoice("voice-a") == .retained)
        precondition(fm.fileExists(atPath:dir(e).path) && !fm.fileExists(atPath:dir(b).path))
        let lease=owner.acquire([e])!
        precondition(owner.removeVoice("voice-b") == .retained)
        precondition(fm.fileExists(atPath:dir(e).path) && !fm.fileExists(atPath:dir(c).path))
        let held=owner.summary()!
        precondition(held.occupied==3 && held.reclaimable==0 && held.candidates.isEmpty)
        precondition(owner.cleanupUnused(expected:[e]) == .blocked)
        owner.release(lease)
        precondition(fm.fileExists(atPath:dir(e).path))
        let ready=owner.summary()!
        precondition(ready.occupied==3 && ready.reclaimable==3 && ready.candidates==[e])
        precondition(owner.cleanupUnused(expected:[e,b]) == .blocked)
        let pending=ReaderNeuralPackageRegistry.Snapshot(references:["voice-pending":[e]])
        precondition(ReaderNeuralPackageRegistry.writePending(root,expected:.missing,snapshot:pending))
        precondition(owner.cleanupUnused(expected:[e]) == .blocked)
        precondition(ReaderNeuralPackageRegistry.writePending(root,expected:.ready(pending),snapshot:.init(references:[:])))
        let unknown=root.appendingPathComponent("packages/unknown",isDirectory:true)
        try fm.createDirectory(at:unknown,withIntermediateDirectories:false)
        precondition(owner.cleanupUnused(expected:ready.candidates) == .removed)
        precondition(!fm.fileExists(atPath:dir(e).path) && fm.fileExists(atPath:unknown.path))
        precondition(owner.summary()?.occupied==0)
        #else
        precondition(owner.removeVoice("voice-a") == .retained)
        precondition(fm.fileExists(atPath:dir(b).path))
        #endif
        print("Reader neural removal owner smoke passed")
    }
}
