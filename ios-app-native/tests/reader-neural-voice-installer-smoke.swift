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
        precondition(s.acquireForReading("kokoro:b",expectedPackages:[])==nil)
        precondition(s.acquireForReading("kokoro:b",expectedPackages:[String(repeating:"c",count:64)])==nil)
        precondition(s.acquireForReading("missing",expectedPackages:[id])==nil)
        // Compose block 4's actual installer with block 5's pure contracts.
        // "abc" is only a synthetic package, not a model or speech runtime.
        typealias G=ReaderNeuralReadingGate
        let choice=G.Choice(voice:"kokoro:b",packages:[id])
        let persisted=ReaderNeuralSelection.encode(.neural(choice))
        precondition(persisted != nil)
        precondition(ReaderNeuralSelection.effective(global:persisted,book:nil) == .neural(choice))
        let decision=G.resolve(choice,use:.reading,approved:[choice.voice:[id]],installed:[id],
                               runtimes:[.init(choice:choice,uses:[.reading],offline:true)])
        precondition(decision == .ready(choice))
        let path=root.appendingPathComponent("packages/"+id+"/model-"+id+"/model.onnx")
        precondition(s.acquireReadingAccess(choice.voice,expectedPackages:[])==nil)
        let session=ReaderNeuralSession<ReaderNeuralVoiceInstaller.ReadingAccess,FileHandle>(
            acquire:{s.acquireReadingAccess($0.voice,expectedPackages:$0.packages)},
            release:{s.releaseReadingAccess($0)})
        try session.open(decision){access in
            precondition(Set(access.directories.keys)==[id])
            let file=access.directories[id]!.appendingPathComponent("model.onnx")
            precondition(file.path==path.path)
            return try FileHandle(forReadingFrom:file)
        }
        precondition(s.remove("kokoro:a") == .retained)
        precondition(s.remove("kokoro:b") == .retained)
        precondition(s.acquireForReading(choice.voice,expectedPackages:choice.packages)==nil)
        precondition(s.maintenance()?.candidates.isEmpty == true)
        precondition(s.cleanupUnused([id]) == .blocked)
        let modelBytes=try session.withHandle{try $0.readToEnd()}
        precondition(modelBytes == Data("abc".utf8))
        let text="Hola. Adiós."
        var cursor=ReaderNeuralTextFragments.Cursor(text)!
        var queue=ReaderNeuralBuffer(total:text.utf16.count)
        let fragment=cursor.next(limit:6)!
        let ticket=queue.reserve(start:fragment.start,end:fragment.end)!
        var pcm=ReaderLocalPCM(limit:1_440_044)
        try pcm.append([0.25,-0.25],cancelled:{false})
        let wav=try pcm.finish(cancelled:{false})
        precondition(ReaderNeuralAudioContract.validate(wav)?.frames==2)
        precondition(queue.generated(ticket) && queue.position==0)
        precondition(queue.beginPlayback()==ticket)
        queue.cancel()
        precondition(!queue.completed(ticket) && queue.position==0)
        try session.close{try $0.close()}
        precondition(fm.fileExists(atPath:path.path))
        precondition(s.maintenance()?.candidates == [id])
        precondition(s.cleanupUnused([id]) == .removed)
        precondition(!fm.fileExists(atPath:path.path))
        let other=String(repeating:"b",count:64)
        let q=ReaderNeuralCheckpoint.Pin(version:other,source:p.source,artifact:a)
        let root2=root.appendingPathComponent("pause",isDirectory:true)
        try fm.createDirectory(at:root2,withIntermediateDirectories:false)
        var transfers=0
        var pause=false
        let service=ReaderNeuralVoiceInstaller.fixture(root:root2,voices:["kokoro:a":[id,other],"kokoro:b":[other]],packages:[id:[p],other:[q]]) {pin,dir,_,_,_ in
            transfers+=1;try! Data("abc".utf8).write(to:dir.appendingPathComponent(pin.artifact.name));return .complete
        }
        let stopped=await service.install("kokoro:a",stop:{pause ? .pause : .proceed},progress:{n,_ in if n==3{pause=true}})
        precondition(stopped == .paused && transfers==1)
        precondition(service.acquireForReading("kokoro:a")==nil)
        let blocked=await service.install("kokoro:b",stop:{.proceed},progress:{_,_ in})
        precondition(blocked == .restartRequired)
        let reopened=ReaderNeuralVoiceInstaller.fixture(root:root2,voices:["kokoro:a":[id,other],"kokoro:b":[other]],packages:[id:[p],other:[q]]) {pin,dir,_,_,_ in
            transfers+=1;try! Data("abc".utf8).write(to:dir.appendingPathComponent(pin.artifact.name));return .complete
        }
        guard case .ready(let pending)=reopened.pending(),pending.references["kokoro:a"]==Set([id,other]) else{fatalError("intent not recovered")}
        let otherBlocked=await reopened.install("kokoro:b",stop:{.proceed},progress:{_,_ in})
        precondition(otherBlocked == .restartRequired)
        precondition(reopened.cancelPaused("kokoro:a") == .cancelled)
        precondition(reopened.maintenance()?.reclaimable == 3)
        precondition(reopened.maintenance()?.candidates == [id])
        precondition(fm.fileExists(atPath:root2.appendingPathComponent("packages/"+id+"/model-"+id+"/model.onnx").path))
        pause=false
        let resumed=await reopened.install("kokoro:a",stop:{.proceed},progress:{_,_ in})
        precondition(resumed == .installed && transfers==2)
        let root3=root.appendingPathComponent("space",isDirectory:true)
        try fm.createDirectory(at:root3,withIntermediateDirectories:false)
        var count=0
        let capacity=ReaderNeuralVoiceInstaller.fixture(root:root3,voices:["voice:a":[id],"voice:b":[id,other]],packages:[id:[p],other:[q]],availableBytes:{3}) {pin,dir,_,_,_ in
            count+=1;try! Data("abc".utf8).write(to:dir.appendingPathComponent(pin.artifact.name));return .complete
        }
        precondition(capacity.storage("unknown") == nil)
        precondition(capacity.storage("voice:b")?.required == 6 && capacity.storage("voice:b")?.free == 3)
        precondition(!fm.fileExists(atPath:root3.appendingPathComponent("packages").path))
        let noSpace=await capacity.install("voice:b",stop:{.proceed},progress:{_,_ in})
        precondition(noSpace == .insufficientSpace && count==0)
        precondition(!fm.fileExists(atPath:root3.appendingPathComponent("packages").path))
        let one=await capacity.install("voice:a",stop:{.proceed},progress:{_,_ in})
        precondition(one == .installed)
        precondition(capacity.storage("voice:b")?.required == 3)
        precondition(capacity.storage("voice:a")?.required == 0)
        let shared=await capacity.install("voice:b",stop:{.proceed},progress:{_,_ in})
        precondition(shared == .installed && count==2)
        print("Reader neural voice installer smoke passed")
    }
}
