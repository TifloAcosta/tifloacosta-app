#if TIFLO_MOSS_DIAGNOSTIC
import Foundation

// Isolated candidate adapter. Never creates approvals, downloads models or
// enables a build flag. The compiled manifest must independently authorize
// both exact packages after license and runtime review.
enum ReaderNeuralMossAdapter {
    private struct Pin {
        let name: String
        let bytes: Int64
        let sha: String
        let source: String
    }
    private static let tts: [Pin] = [
        Pin(name: "browser_poc_manifest.json", bytes: 503354, sha: "097d80e993dc29f0bae427590b4f77084a161cb578b50d82c29f455d5faa9eee", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/browser_poc_manifest.json"),
        Pin(name: "moss_tts_decode_step.onnx", bytes: 291483, sha: "698cbc2fc1c2feca16e5895614ed52bbb32ded10f236c076f477b2e69abf32d8", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_decode_step.onnx"),
        Pin(name: "moss_tts_global_shared.data", bytes: 440813568, sha: "bce8312c3df6a44545302cae229b61054fe0672e0b252ba59cba47adeed831dc", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_global_shared.data"),
        Pin(name: "moss_tts_local_cached_step.onnx", bytes: 53685, sha: "aa9035fefc1c138a951a8bcfc0374fb03a25f1ece67f7f7f53bce349b84a1dd5", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_local_cached_step.onnx"),
        Pin(name: "moss_tts_local_decoder.onnx", bytes: 49231, sha: "51aa754301b38550a5f9adda0ad93bd3dc95819afb511e6dcabf4a90b345a454", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_local_decoder.onnx"),
        Pin(name: "moss_tts_local_fixed_sampled_frame.onnx", bytes: 471262, sha: "40cdb00efc171c450cf91468e01429caa41b0252222cd308e978f58fe354afa8", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_local_fixed_sampled_frame.onnx"),
        Pin(name: "moss_tts_local_shared.data", bytes: 229678080, sha: "bae7782032c0fb12490ab42afe009f87ae6c75a0f0596fc7b5c08e4d5ee93916", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_local_shared.data"),
        Pin(name: "moss_tts_prefill.onnx", bytes: 283305, sha: "d56126dcd0574c2f15d98fc6b35eda68d0386b5bd9c5e38e28548d6f2ea8f3db", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_prefill.onnx"),
        Pin(name: "tokenizer.model", bytes: 470897, sha: "c353ee1479b536bf414c1b247f5542b6607fb8ae91320e5af1781fee200fddff", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/tokenizer.model"),
        Pin(name: "tts_browser_onnx_meta.json", bytes: 4487, sha: "3edf25232dcd0af3d061c837e9a968a39e2f8592e06777d740503c4f2244f95c", source: "https://huggingface.co/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/tts_browser_onnx_meta.json")
    ]
    private static let codec: [Pin] = [
        Pin(name: "codec_browser_onnx_meta.json", bytes: 17036, sha: "3e291c883bb7d11ff2fe8e964e3e495519760358859f35c951254c7741592731", source: "https://huggingface.co/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/codec_browser_onnx_meta.json"),
        Pin(name: "moss_audio_tokenizer_decode_full.onnx", bytes: 681902, sha: "0fbbafe3fd4afa2a019af5c5ced204af6e2d1db044fa40f021525d2aee95b4ac", source: "https://huggingface.co/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_decode_full.onnx"),
        Pin(name: "moss_audio_tokenizer_decode_shared.data", bytes: 44198912, sha: "e69d52e0f4e84ca27850557ee54face46632d3a5a16c89bd246c7c408466dcad", source: "https://huggingface.co/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_decode_shared.data"),
        Pin(name: "moss_audio_tokenizer_decode_step.onnx", bytes: 351400, sha: "9527c86a29e1837edec1f74db57d5eeaadb3a715af3382703566460afed25855", source: "https://huggingface.co/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_decode_step.onnx"),
        Pin(name: "moss_audio_tokenizer_encode.data", bytes: 44507136, sha: "aa751265b2bab2887eac224484546b194875aa7494b607115439b3dc6b228a2c", source: "https://huggingface.co/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_encode.data"),
        Pin(name: "moss_audio_tokenizer_encode.onnx", bytes: 815775, sha: "eadea4a645abdcf98714c7aead122ee2ce7da6e080f9f80b977cd1ca8e19473a", source: "https://huggingface.co/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_encode.onnx")
    ]
    private static let languages = ["es", "en", "de", "fr", "it", "pt", "zh"]
    #if TIFLO_NEURAL_JOINT_DIAGNOSTIC || TIFLO_NEURAL_INTERNAL_BETA
    static func diagnosticPackages() -> [ReaderNeuralJointDiagnosticRegistry.Group] {
        func pins(_ files:[Pin])->[ReaderNeuralJointDiagnosticRegistry.File] {
            files.map { .init(name:$0.name,bytes:$0.bytes,sha:$0.sha,source:$0.source) }
        }
        return [.init(voices: languages.map { "moss-nano:Junhao:" + $0 }, packages: [pins(tts),pins(codec)])]
    }
    #endif

    private enum Failure: Error { case invalidLease, unavailable }
    private final class Handle {
        var engine: MossReaderProbe?
        init(tts: URL, codec: URL, pins: URL) throws {
            engine = try MossReaderProbe(ttsRoot: tts, codecRoot: codec, pins: pins)
        }
    }

    private static func package(_ expected: [Pin], in manifest: ReaderNeuralApprovedManifest.Compiled) -> String? {
        let matches = manifest.packages.filter { id, actual in
            actual.count == expected.count &&
            Set(actual.map { $0.artifact.name }) == Set(expected.map { $0.name }) &&
            actual.allSatisfy { p in
                p.version == id && expected.contains { pin in
                    pin.name == p.artifact.name && pin.bytes == p.artifact.bytes &&
                    pin.sha == p.artifact.sha256 && pin.source == p.source
                }
            }
        }
        guard matches.count == 1 else { return nil }
        return matches.keys.first
    }

    static func adapters(_ manifest: ReaderNeuralApprovedManifest.Compiled) -> [ReaderNeuralNativeRuntimeOwner.Adapter] {
        guard let ttsID = package(tts, in: manifest), let codecID = package(codec, in: manifest),
              ttsID != codecID,
              let pinFile = Bundle.main.url(forResource: "moss-pins", withExtension: "json") else { return [] }
        let required = Set([ttsID, codecID])
        return languages.compactMap { language in
            let voice = "moss-nano:Junhao:" + language
            guard let approved = manifest.voices[voice], approved.count == 2,
                  Set(approved) == required else { return nil }
            let choice = ReaderNeuralReadingGate.Choice(voice: voice, packages: required)
            return .init(runtime: .init(choice: choice, uses: [.reading, .preview, .audio, .daisy], offline: true),
                         fragmentLimit: 120, open: { access in
                guard Set(access.directories.keys) == required,
                      let ttsRoot = access.directories[ttsID], let codecRoot = access.directories[codecID] else {
                    return .failedClean(Failure.invalidLease)
                }
                do {
                    return .opened(try Handle(tts: ttsRoot, codec: codecRoot, pins: pinFile))
                } catch { return .failedClean(error) }
            }, render: { raw, text, cancelled in
                guard let handle = raw as? Handle, let engine = handle.engine else { throw Failure.unavailable }
                return try engine.wav(text, cancelled: cancelled)
            }, close: { raw in
                guard let handle = raw as? Handle else { throw Failure.unavailable }
                handle.engine = nil
            })
        }
    }
}
#endif
