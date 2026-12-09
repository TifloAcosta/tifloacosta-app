import Foundation

@main
struct ReaderNeuralModelVerifierSmoke {
    static func main() throws {
        typealias V = ReaderNeuralModelVerifier
        let sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        let a = V.Artifact(name: "model.onnx", bytes: 3, sha256: sha)
        precondition(V.requiredBytes([a]) == 3)
        precondition(V.requiredBytes([]) == nil)
        for name in ["../model.onnx", "preview.wav", "model.onnx\n"] {
            precondition(V.requiredBytes([.init(name: name, bytes: 3, sha256: sha)]) == nil)
        }
        precondition(V.requiredBytes([a, .init(name: "MODEL.onnx", bytes: 3, sha256: sha)]) == nil)
        precondition(V.requiredBytes([a, .init(name: "other.onnx", bytes: Int64.max, sha256: sha)]) == nil)
        precondition(V.requiredBytes([.init(name: "model.onnx", bytes: 0, sha256: sha)]) == nil)
        precondition(V.requiredBytes([.init(name: "model.onnx", bytes: 3, sha256: "invalid")]) == nil)
        let fm = FileManager.default
        let root = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try fm.createDirectory(at: root, withIntermediateDirectories: false)
        defer { try? fm.removeItem(at: root) }
        let stage = root.appendingPathComponent("stage", isDirectory: true)
        try fm.createDirectory(at: stage, withIntermediateDirectories: false)
        let file = stage.appendingPathComponent(a.name)
        try Data("abc".utf8).write(to: file)
        #if canImport(CryptoKit)
        precondition(V.verify(stage, artifacts: [a]))
        #else
        precondition(!V.verify(stage, artifacts: [a]))
        #endif
        try Data("abd".utf8).write(to: file)
        precondition(!V.verify(stage, artifacts: [a]))
        try Data("abcd".utf8).write(to: file)
        precondition(!V.verify(stage, artifacts: [a]))
        try Data("abc".utf8).write(to: file)
        let extra = stage.appendingPathComponent("extra.bin")
        try Data("extra".utf8).write(to: extra)
        precondition(!V.verify(stage, artifacts: [a]))
        try fm.removeItem(at: extra)
        try fm.removeItem(at: file)
        precondition(!V.verify(stage, artifacts: [a]))
        let outside = root.appendingPathComponent("outside")
        try Data("abc".utf8).write(to: outside)
        try fm.createSymbolicLink(at: file, withDestinationURL: outside)
        precondition(!V.verify(stage, artifacts: [a]))
        // Synthetic bytes verify file identity only, not a real model.
        for name in ["kokoro_int8_fp16.litertlm", "kokoro_int8_gpu_fp16.litertlm", "phonon_int8.litertlm"] {
            let item = V.Artifact(name: name, bytes: 3, sha256: sha)
            precondition(V.requiredBytes([item]) == 3)
            try fm.removeItem(at: stage)
            try fm.createDirectory(at: stage, withIntermediateDirectories: false)
            let dataFile = stage.appendingPathComponent(name)
            try Data("abc".utf8).write(to: dataFile)
            #if canImport(CryptoKit)
            precondition(V.verify(stage, artifacts: [item]))
            #else
            precondition(!V.verify(stage, artifacts: [item]))
            #endif
            try Data("abd".utf8).write(to: dataFile)
            precondition(!V.verify(stage, artifacts: [item]))
        }
        for name in ["unknown.litertlm", "pocket_tts_en_int8.litertlm", "../phonon_int8.litertlm",
                     "PHONON_INT8.litertlm", "phonon_int8.litertlm.so", "phonon_int8.litertlm\n", "model.dylib", "model.apk"] {
            precondition(V.requiredBytes([.init(name: name, bytes: 3, sha256: sha)]) == nil)
        }
        print("Reader neural model verifier smoke passed")
    }
}
