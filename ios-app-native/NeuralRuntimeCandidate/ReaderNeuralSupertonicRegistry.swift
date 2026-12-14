import Foundation
import CryptoKit

// Unsigned development diagnostics only. No signing or distribution approval.
enum ReaderNeuralSupertonicRegistry {
    private static let base = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/"
    private static let license = "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f"
    private static let files: [ReaderNeuralApprovedManifest.DataFile] = [
        .init(source: base + "duration_predictor.int8.onnx", artifact: .init(name: "duration_predictor_int8.onnx", bytes: 3700147, sha256: "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db"), license: "OpenRAIL-M", licenseEvidence: license),
        .init(source: base + "text_encoder.int8.onnx", artifact: .init(name: "text_encoder_int8.onnx", bytes: 36416150, sha256: "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff"), license: "OpenRAIL-M", licenseEvidence: license),
        .init(source: base + "vector_estimator.int8.onnx", artifact: .init(name: "vector_estimator_int8.onnx", bytes: 78400833, sha256: "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd"), license: "OpenRAIL-M", licenseEvidence: license),
        .init(source: base + "vocoder.int8.onnx", artifact: .init(name: "vocoder_int8.onnx", bytes: 25991073, sha256: "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152"), license: "OpenRAIL-M", licenseEvidence: license),
        .init(source: base + "tts.json", artifact: .init(name: "tts.json", bytes: 8253, sha256: "42078d3aef1cd43ab43021f3c54f47d2d75ceb4e75f627f118890128b06a0d09"), license: "OpenRAIL-M", licenseEvidence: license),
        .init(source: base + "unicode_indexer.bin", artifact: .init(name: "unicode_indexer.bin", bytes: 262144, sha256: "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30"), license: "OpenRAIL-M", licenseEvidence: license),
        .init(source: base + "voice.bin", artifact: .init(name: "voice.bin", bytes: 517168, sha256: "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8"), license: "OpenRAIL-M", licenseEvidence: license)
    ]
    private static let package = ReaderNeuralApprovedManifest.Package(files: files)
    private struct Variant {
        let speaker: Int
        let name: String
        let language: String
        var id: String { "supertonic3:\(name):\(language)" }
    }
    private static let variants: [Variant] = {
        let names = ["F1","F2","F3","F4","F5","M1","M2","M3","M4","M5"]
        let languages = ["es","en","de","fr","it","pt","ko","ja","hi","ar"]
        return names.enumerated().map { Variant(speaker: $0.offset, name: $0.element, language: "es") }
             + names.enumerated().dropFirst().map { Variant(speaker: $0.offset, name: $0.element, language: languages[$0.offset]) }
    }()
    private static func evidence(_ s: String) -> String {
        SHA256.hash(data: Data(s.utf8)).map { String(format: "%02x", $0) }.joined()
    }
    static func approvals() -> [ReaderNeuralApprovedManifest.Approval] {
        #if TIFLO_SUPERTONIC_DIAGNOSTIC
        return variants.map {
            .init(voice: $0.id, packages: [package],
                  runtimeEvidence: evidence("49333210834: 19 real model Python diagnostic syntheses; iOS native tests pending"),
                  readingEvidence: evidence("49333210834: 19 non-silent waveforms at 44100 Hz; fidelity and iOS export pending"),
                  distributionEvidence: evidence("Unsigned diagnostic only; pinned OpenRAIL-M license; distribution not authorized"),
                  offline: true, noAdditionalCost: true)
        }
        #else
        return []
        #endif
    }
    static func adapters(_ manifest: ReaderNeuralApprovedManifest.Compiled) -> [ReaderNeuralNativeRuntimeOwner.Adapter] {
        #if TIFLO_SUPERTONIC_DIAGNOSTIC
        guard let id = ReaderNeuralApprovedManifest.packageID(package),
              let pins = manifest.packages[id], pins.count == files.count,
              pins.allSatisfy({ pin in files.contains { file in
                  pin.version == id && pin.source == file.source &&
                  pin.artifact.name == file.artifact.name &&
                  pin.artifact.bytes == file.artifact.bytes &&
                  pin.artifact.sha256 == file.artifact.sha256
              } }) else { return [] }
        return variants.compactMap { variant in
            guard manifest.voices[variant.id] == [id] else { return nil }
            let choice = ReaderNeuralReadingGate.Choice(voice: variant.id, packages: [id])
            return .init(runtime: .init(choice: choice, uses: [.reading, .preview, .audio, .daisy], offline: true),
                         fragmentLimit: 120, open: { access in
                guard Set(access.directories.keys) == choice.packages, let root = access.directories[id] else {
                    return .failedClean(ReaderNeuralSupertonicEngine.Failure.unavailable)
                }
                do {
                    return .opened(try ReaderNeuralSupertonicEngine(root: root, language: variant.language, speaker: variant.speaker))
                } catch { return .failedClean(error) }
            }, render: { raw, text, cancelled in
                guard let engine = raw as? ReaderNeuralSupertonicEngine else { throw ReaderNeuralSupertonicEngine.Failure.unavailable }
                return try engine.renderWAV(text, cancelled: cancelled)
            }, close: { raw in
                guard let engine = raw as? ReaderNeuralSupertonicEngine else { throw ReaderNeuralSupertonicEngine.Failure.unavailable }
                engine.close()
            })
        }
        #else
        return []
        #endif
    }
}
