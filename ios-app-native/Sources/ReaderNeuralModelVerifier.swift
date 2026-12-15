import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

// Block 4: model data verification only. The caller must exclusively own
// the private staging directory. No download, activation or approval.
enum ReaderNeuralModelVerifier {
    struct Artifact {
        let name: String
        let bytes: Int64
        let sha256: String
    }

    // MediaPipe detects these TTS bundles by their original filename.
    // These are data container names, not an approval to download or load.
    // The signed/compiled manifest still has to pin every byte and license.
    private static let liteRTSpeechNames: Set<String> = [
        "kokoro_int8_fp16.litertlm", "kokoro_int8_gpu_fp16.litertlm",
        "phonon_int8.litertlm"
    ]
    // Exact data filenames from the pinned MOSS and Magpie diagnostic inventories.
    // Do not accept arbitrary GGUF, external graph data, tokenizer or archive names.
    // Filename eligibility is not model approval; compiled pins remain mandatory.
    private static let nativeSpeechDataNames: Set<String> = [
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
    ]
    static func requiredBytes(_ artifacts: [Artifact]) -> Int64? {
        guard !artifacts.isEmpty else { return nil }
        var names = Set<String>()
        var total: Int64 = 0
        for artifact in artifacts {
            guard (artifact.name == "voices.npz" || liteRTSpeechNames.contains(artifact.name) ||
                   nativeSpeechDataNames.contains(artifact.name) ||
                   artifact.name.range(of: #"\A[A-Za-z0-9][A-Za-z0-9_-]{0,127}\.(onnx|ort|bin|json|txt|npy)\z"#, options: .regularExpression) != nil),
                  names.insert(artifact.name.lowercased()).inserted,
                  artifact.bytes > 0,
                  artifact.sha256.range(of: #"\A[a-f0-9]{64}\z"#, options: .regularExpression) != nil
            else { return nil }
            let (next, overflow) = total.addingReportingOverflow(artifact.bytes)
            guard !overflow else { return nil }
            total = next
        }
        return total
    }

    static func verify(_ directory: URL, artifacts: [Artifact]) -> Bool {
        guard requiredBytes(artifacts) != nil, directory.isFileURL else { return false }
        #if canImport(CryptoKit)
        do {
            let root = try directory.resourceValues(forKeys: [.isDirectoryKey, .isSymbolicLinkKey])
            guard root.isDirectory == true, root.isSymbolicLink == false else { return false }
            let entries = try FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)
            guard Set(entries.map(\.lastPathComponent)) == Set(artifacts.map(\.name)) else { return false }
            for artifact in artifacts {
                let file = directory.appendingPathComponent(artifact.name, isDirectory: false)
                let values = try file.resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey, .fileSizeKey])
                guard values.isRegularFile == true, values.isSymbolicLink == false,
                      values.fileSize.map({ Int64($0) }) == artifact.bytes else { return false }
                let handle = try FileHandle(forReadingFrom: file)
                defer { try? handle.close() }
                var digest = SHA256()
                var count: Int64 = 0
                while true {
                    let hasMore = try autoreleasepool { () throws -> Bool in
                        guard let data = try handle.read(upToCount: 64 * 1024), !data.isEmpty else { return false }
                        guard Int64(data.count) <= artifact.bytes - count else { throw CocoaError(.fileReadCorruptFile) }
                        count += Int64(data.count)
                        digest.update(data: data)
                        return true
                    }
                    if !hasMore { break }
                }
                guard count == artifact.bytes,
                      digest.finalize().map({ String(format: "%02x", $0) }).joined() == artifact.sha256
                else { return false }
            }
            return true
        } catch { return false }
        #else
        return false
        #endif
    }
}
