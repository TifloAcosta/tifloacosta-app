import Foundation

@main
struct ReaderNeuralCheckpointSmoke {
    static func main() throws {
        let fm = FileManager.default
        let root = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString,isDirectory:true)
        try fm.createDirectory(at:root,withIntermediateDirectories:false)
        defer { try? fm.removeItem(at:root) }
        let stage = root.appendingPathComponent(".stage-12345678-1234-1234-1234-123456789abc",isDirectory:true)
        try fm.createDirectory(at:stage,withIntermediateDirectories:false)
        typealias C = ReaderNeuralCheckpoint
        let a = ReaderNeuralModelVerifier.Artifact(name:"model.onnx",bytes:3,
            sha256:"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        let p = C.Pin(version:"engine-v1",source:"https://example.invalid/v1/model.onnx",artifact:a)
        let file = stage.appendingPathComponent(a.name)
        try Data("a".utf8).write(to:file)
        let r = ReaderNeuralTransferPolicy.Resume(offset:1,etag:"\"v1\"")
        let s = C.Saved(stageName:stage.lastPathComponent,pin:p,resume:r)
        precondition(C.save(root,s,expected:p))
        precondition(C.load(root,expected:p)?.resume.offset == 1)
        precondition(C.load(root,expected:.init(version:"engine-v2",source:p.source,artifact:a)) == nil)
        precondition(C.load(root,expected:.init(version:p.version,source:"https://example.invalid/v2/model.onnx",artifact:a)) == nil)
        precondition(C.load(root,expected:.init(version:p.version,source:p.source,
            artifact:.init(name:a.name,bytes:a.bytes,sha256:String(repeating:"0",count:64)))) == nil)
        precondition(!C.save(root,.init(stageName:"../elsewhere",pin:p,resume:r),expected:p))
        precondition(!C.save(root,.init(stageName:s.stageName,pin:p,resume:.init(offset:1,etag:"W/\"v1\"")),expected:p))
        let store = ReaderNeuralModelStore(root:root)
        let recovered = store.recover(pin:p,artifacts:[a])!
        precondition(recovered.resume.offset == 1)
        precondition(!store.discardAbandonedStages())
        precondition(store.commit(recovered.stage) == nil)
        try Data("ab".utf8).write(to:file)
        precondition(C.load(root,expected:p) == nil)
        try Data("abc".utf8).write(to:file)
        #if canImport(CryptoKit)
        let installed = store.commit(recovered.stage)!
        let installedData = try Data(contentsOf:installed.appendingPathComponent(a.name))
        precondition(installedData == Data("abc".utf8))
        #else
        precondition(store.cancel(recovered.stage))
        #endif
        precondition(C.clear(root))
        precondition(C.load(root,expected:p) == nil)
        print("Reader neural checkpoint smoke passed")
    }
}
