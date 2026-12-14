import Foundation
import CryptoKit
import MediaPipeTasksAudio

// Isolated local diagnostic using exactly the model tested in run 48172232741.
// No network synthesis, voice substitution, or production registration.
final class PhononLiteRTProbe {
    static let expected = ["freya", "claire", "lukas", "sofia", "lucas"]
    static let sha256 = "b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe"
    private let tts: TextToSpeech
    enum Failure: Error { case invalidModel, missingVoice, invalidAudio }
    init(model: URL) throws {
        let handle = try FileHandle(forReadingFrom: model)
        defer { try? handle.close() }
        var hash = SHA256()
        var size = 0
        while let chunk = try handle.read(upToCount: 1024 * 1024), !chunk.isEmpty {
            size += chunk.count
            guard size <= 87205888 else { throw Failure.invalidModel }
            hash.update(data: chunk)
        }
        let digest = hash.finalize().map { String(format: "%02x", $0) }.joined()
        guard size == 87205888, digest == Self.sha256 else { throw Failure.invalidModel }
        let cache = FileManager.default.temporaryDirectory.appendingPathComponent("phonon-litert", isDirectory: true)
        try FileManager.default.createDirectory(at: cache, withIntermediateDirectories: true)
        let options = TextToSpeechOptions(
            baseOptions: TTSBaseOptions(modelAssetPath: model.path, delegate: .cpu),
            defaultVoiceId: "freya", cacheDirectory: cache.path)
        tts = try TextToSpeech(options: options)
        let available = Set(try tts.listVoices().map { $0.voiceId })
        guard Set(Self.expected).isSubset(of: available) else { throw Failure.missingVoice }
    }
    func render(_ text: String, voice: String) throws -> [Float] {
        guard Self.expected.contains(voice) else { throw Failure.missingVoice }
        let result = try tts.synthesize(text, options: SynthesisOptions(voiceId: voice))
        guard result.sampleRateHz == 24000, !result.samples.isEmpty,
              result.samples.count <= 720000, result.samples.allSatisfy({ $0.isFinite }),
              result.samples.contains(where: { abs($0) > 0.0001 }) else { throw Failure.invalidAudio }
        return result.samples
    }
}
