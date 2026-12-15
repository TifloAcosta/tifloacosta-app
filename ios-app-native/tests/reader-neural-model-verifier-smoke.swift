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
        // Exact additional data filenames, never executable code or arbitrary paths.
        for name in [
        "05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict",
        "339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict",
        "41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json",
        "61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722",
        "74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt",
        "7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict",
        "c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym",
        "cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict",
        "dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt",
        "magpie_tts_multilingual_357m.v2607.f16.gguf",
        "model_config.yaml",
        "moss_audio_tokenizer_decode_shared.data",
        "moss_audio_tokenizer_encode.data",
        "moss_tts_global_shared.data",
        "moss_tts_local_shared.data",
        "nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf",
        "tokenizer.model"
        ] {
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
        for name in ["unknown.gguf", "unknown.data", "unknown.model", "unknown.dict", "unknown.yaml", "magpie_tts_multilingual_357m.v2607.f16.gguf.dylib", "../tokenizer.model", "TOKENIZER.MODEL", "moss_tts_global_shared.data/other", "magpie_tts_multilingual_357m.v2607.f16.gguf\n"] {
            precondition(V.requiredBytes([.init(name: name, bytes: 3, sha256: sha)]) == nil)
        }
        print("Reader neural model verifier smoke passed")
    }
}
