import Foundation
@main struct ReaderNeuralVoiceInstallerSmoke {
    static func main() async throws {
        let fm=FileManager.default
        let root=fm.temporaryDirectory.appendingPathComponent(UUID().uuidString,isDirectory:true)
        try fm.createDirectory(at:root,withIntermediateDirectories:false)
        defer{try? fm.removeItem(at:root)}
        let id=String(repeating:"a",count:64)
        let a=ReaderNeuralModelVerifier.Artifact(name:"model.onnx",bytes:3,sha256:"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        let p=ReaderNeuralCheckpoint.Pin(version:id,source:"https://example.invalid/v1/model.onnx",artifact:a)
        var calls=0
        let s=ReaderNeuralVoiceInstaller.fixture(root:root,voices:["kokoro:a":[id],"kokoro:b":[id]],packages:[id:[p]]) {pin,dir,_,_,_ in
            calls+=1;try! Data("abc".utf8).write(to:dir.appendingPathComponent(pin.artifact.name));return .complete
        }
        let denied=await s.install("unknown",stop:{.proceed},progress:{_,_ in})
        precondition(denied == .notApproved)
        let first=await s.install("kokoro:a",stop:{.proceed},progress:{_,_ in})
        precondition(first == .installed)
        let second=await s.install("kokoro:b",stop:{.proceed},progress:{_,_ in})
        precondition(second == .installed && calls==1)
        let lease=s.acquireForReading("kokoro:b")!
        precondition(s.remove("kokoro:a") == .retained)
        precondition(s.remove("kokoro:b") == .retained)
        precondition(fm.fileExists(atPath:root.appendingPathComponent("packages/"+id+"/model-"+id+"/model.onnx").path))
        s.release(lease)
        print("Reader neural voice installer smoke passed")
    }
}
