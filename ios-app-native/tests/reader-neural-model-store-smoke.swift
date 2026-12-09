import Foundation

@main
struct ReaderNeuralModelStoreSmoke {
    static func main() throws {
        let fm = FileManager.default
        let root = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try fm.createDirectory(at: root, withIntermediateDirectories: false)
        defer { try? fm.removeItem(at: root) }
        let a = ReaderNeuralModelVerifier.Artifact(name: "model.onnx", bytes: 3,
            sha256: "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        let store = ReaderNeuralModelStore(root: root)
        precondition(store.begin(version: "../outside", artifacts: [a]) == nil)
        let first = store.begin(version: "engine-v1", artifacts: [a])!
        precondition(store.begin(version: "engine-other", artifacts: [a]) == nil)
        precondition(!store.discardAbandonedStages())
        try Data("abc".utf8).write(to: first.directory.appendingPathComponent(a.name))
        #if canImport(CryptoKit)
        let installed = store.commit(first)!
        precondition(installed.lastPathComponent == "model-engine-v1")
        precondition(!fm.fileExists(atPath: first.directory.path))
        precondition(store.commit(first) == nil)
        precondition(store.begin(version: "engine-v1", artifacts: [a]) == nil)
        let second = store.begin(version: "engine-v2", artifacts: [a])!
        try Data("abd".utf8).write(to: second.directory.appendingPathComponent(a.name))
        precondition(store.commit(second) == nil)
        let previousData = try Data(contentsOf: installed.appendingPathComponent(a.name))
        precondition(previousData == Data("abc".utf8))
        precondition(!fm.fileExists(atPath: root.appendingPathComponent("model-engine-v2").path))
        precondition(store.cancel(second))
        precondition(!fm.fileExists(atPath: second.directory.path))
        let third = store.begin(version: "engine-v2", artifacts: [a])!
        try Data("partial".utf8).write(to: third.directory.appendingPathComponent(a.name))
        // Simulate process death; original owner is not used thereafter.
        let recovered = ReaderNeuralModelStore(root: root)
        precondition(recovered.discardAbandonedStages())
        precondition(!fm.fileExists(atPath: third.directory.path))
        precondition(fm.fileExists(atPath: installed.path))
        let replacement = recovered.begin(version: "engine-v2", artifacts: [a])!
        try Data("abc".utf8).write(to: replacement.directory.appendingPathComponent(a.name))
        precondition(recovered.commit(replacement) != nil)
        precondition(fm.fileExists(atPath: installed.path))
        #else
        precondition(store.commit(first) == nil)
        precondition(store.cancel(first))
        #endif
        print("Reader neural model store smoke passed")
    }
}
