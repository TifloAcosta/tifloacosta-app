import Foundation

@main
struct ReaderNeuralInstallCoordinatorSmoke {
    static func main() async throws {
        let fm = FileManager.default
        let root = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString,isDirectory:true)
        try fm.createDirectory(at:root,withIntermediateDirectories:false)
        defer { try? fm.removeItem(at:root) }
        typealias C = ReaderNeuralInstallCoordinator
        let a = ReaderNeuralModelVerifier.Artifact(name:"model.onnx",bytes:3,sha256:"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        let p = C.Pin(version:"engine-v1",source:"https://example.invalid/v1/model.onnx",artifact:a)
        let denied = await C.production(root:root).run(version:p.version,stop:{ .proceed },progress:{_,_ in})
        precondition(denied == .notApproved)
        var calls = 0
        let c = C.fixture(root:root,pins:[p]) { pin,dir,resume,_,_ in
            calls += 1
            let file = dir.appendingPathComponent(pin.artifact.name)
            if let resume {
                precondition(resume.offset == 1)
                try! Data("abc".utf8).write(to:file)
                return .complete
            }
            try! Data("a".utf8).write(to:file)
            return .interrupted(.init(offset:1,etag:"\"v1\""))
        }
        let paused = await c.run(version:p.version,stop:{ .proceed },progress:{_,_ in})
        precondition(paused == .paused)
        let installed = await c.run(version:p.version,stop:{ .proceed },progress:{_,_ in})
        precondition(installed == .installed)
        let existing = await c.run(version:p.version,stop:{ .proceed },progress:{_,_ in})
        precondition(existing == .alreadyInstalled && calls == 2)
        let p2 = C.Pin(version:"engine-v2",source:p.source,artifact:a)
        let corrupt = C.fixture(root:root,pins:[p2]) { pin,dir,_,_,_ in
            try! Data("abd".utf8).write(to:dir.appendingPathComponent(pin.artifact.name))
            return .complete
        }
        let failed = await corrupt.run(version:p2.version,stop:{ .proceed },progress:{_,_ in})
        precondition(failed == .restartRequired)
        precondition(!fm.fileExists(atPath:root.appendingPathComponent("model-engine-v2").path))
        precondition(fm.fileExists(atPath:root.appendingPathComponent("model-engine-v1").path))
        print("Reader neural install coordinator smoke passed")
    }
}
