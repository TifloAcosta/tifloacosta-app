import Foundation
import CryptoKit
import MediaPipeTasksAudio

// Diagnostic only. Pinned MediaPipe SDK and exact previously evaluated model bytes.
final class PhononLiteRTProbe {
    struct Model {
        let bytes: Int
        let sha256: String
        let defaultVoice: String
        static let phonon = Model(bytes: 87205888, sha256: "b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe", defaultVoice: "freya")
        static let kokoro = Model(bytes: 294783298, sha256: "e7b931ee5d4b7104012a838c9eee240d19ea69cb3ca269041a3274f83dbb7fa1", defaultVoice: "af_heart")
    }
    enum Failure: Error { case invalidModel, missingVoice, invalidAudio }
    let available: Set<String>
    private let synth: (String, String) throws -> [Float]
    init(model: URL, identity: Model, expected: Set<String>) throws {
        let info = try model.resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey, .fileSizeKey])
        guard info.isRegularFile == true, info.isSymbolicLink == false, info.fileSize == identity.bytes else { throw Failure.invalidModel }
        let handle = try FileHandle(forReadingFrom: model)
        defer { try? handle.close() }
        var hash = SHA256()
        var size = 0
        while let chunk = try handle.read(upToCount: 1024 * 1024), !chunk.isEmpty {
            size += chunk.count
            guard size <= identity.bytes else { throw Failure.invalidModel }
            hash.update(data: chunk)
        }
        let digest = hash.finalize().map { String(format: "%02x", $0) }.joined()
        guard size == identity.bytes, digest == identity.sha256 else { throw Failure.invalidModel }
        let cache = FileManager.default.temporaryDirectory.appendingPathComponent("litert-" + identity.defaultVoice, isDirectory: true)
        try FileManager.default.createDirectory(at: cache, withIntermediateDirectories: true)
        let options = TextToSpeechOptions(
            baseOptions: TTSBaseOptions(modelAssetPath: model.path, delegate: .cpu),
            defaultVoiceId: identity.defaultVoice, speakingRate: 1.0, cacheDirectory: cache.path)
        let tts = try createTextToSpeech(options: options)
        let ids = try tts.listVoices().map { $0.voiceId }
        available = Set(ids)
        guard ids.count == expected.count, available == expected else {
            print("LITERT_MISSING", expected.subtracting(available).sorted(), "LITERT_EXTRA", available.subtracting(expected).sorted())
            throw Failure.missingVoice
        }
        synth = { text, voice in
            let result = try tts.synthesize(text, options: SynthesisOptions(voiceId: voice))
            guard result.sampleRateHz == 24000, !result.samples.isEmpty,
                  result.samples.count <= 720000, result.samples.allSatisfy({ $0.isFinite }),
                  result.samples.contains(where: { abs($0) > 0.0001 }) else { throw Failure.invalidAudio }
            let peak = result.samples.map { abs($0) }.max() ?? 0
            return peak > 0.95 ? result.samples.map { $0 * (0.95 / peak) } : result.samples
        }
    }
    func render(_ text: String, voice: String) throws -> [Float] {
        guard available.contains(voice) else { throw Failure.missingVoice }
        return try synth(text, voice)
    }
}
