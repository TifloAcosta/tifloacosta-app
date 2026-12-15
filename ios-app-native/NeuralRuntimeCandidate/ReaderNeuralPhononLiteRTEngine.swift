#if TIFLO_PHONON_LITERT_DIAGNOSTIC && canImport(MediaPipeTasksAudio)
import Foundation
import CryptoKit
import MediaPipeTasksAudio

// Candidate only; synchronous work belongs on the serialized neural worker.
final class ReaderNeuralPhononLiteRTEngine {
    static let source = "https://huggingface.co/litert-community/phonon-31m-en/resolve/e01ceb6d4b3ddbf46f4853a1d8795b02a2d3b550/phonon_int8.litertlm"
    static let filename = "phonon_int8.litertlm"
    static let bytes = 87_205_888
    static let sha = "b33a9a0d65acec36762db38a2bff6d899f4aab34b196bb56d89fab5665eabebe"
    static let voices: Set<String> = ["freya","claire","lukas","sofia","lucas"]
    enum Failure: Error { case invalidModel, invalidVoice, unavailable, invalidAudio }
    private let cache: URL
    private var synth: ((String,String) throws -> [Float])?

    init(model: URL) throws {
        guard model.isFileURL, model.lastPathComponent == Self.filename else { throw Failure.invalidModel }
        let info = try model.resourceValues(forKeys: [.isRegularFileKey,.isSymbolicLinkKey,.fileSizeKey])
        guard info.isRegularFile == true, info.isSymbolicLink == false, info.fileSize == Self.bytes else { throw Failure.invalidModel }
        let file = try FileHandle(forReadingFrom: model)
        defer { try? file.close() }
        var digest = SHA256(), count = 0
        while let chunk = try file.read(upToCount: 1_048_576), !chunk.isEmpty {
            count += chunk.count
            guard count <= Self.bytes else { throw Failure.invalidModel }
            digest.update(data: chunk)
        }
        guard count == Self.bytes, digest.finalize().map({String(format:"%02x",$0)}).joined() == Self.sha else { throw Failure.invalidModel }
        cache = FileManager.default.temporaryDirectory.appendingPathComponent("phonon-reader-" + UUID().uuidString,isDirectory:true)
        try FileManager.default.createDirectory(at:cache,withIntermediateDirectories:false)
        do {
            let options = TextToSpeechOptions(baseOptions: TTSBaseOptions(modelAssetPath:model.path,delegate:.cpu),
                defaultVoiceId:"freya",speakingRate:1.0,cacheDirectory:cache.path)
            let tts = try createTextToSpeech(options:options)
            let ids = try tts.listVoices().map { $0.voiceId }
            guard ids.count == Self.voices.count, Set(ids) == Self.voices else { throw Failure.invalidVoice }
            synth = { text, voice in
                let result = try tts.synthesize(text,options:SynthesisOptions(voiceId:voice))
                guard result.sampleRateHz == 24_000, (1...720_000).contains(result.samples.count),
                      result.samples.allSatisfy(\.isFinite) else { throw Failure.invalidAudio }
                return result.samples
            }
        } catch {
            try? FileManager.default.removeItem(at:cache)
            throw error
        }
    }

    // SDK call is synchronous. Cancellation suppresses output before/after the
    // call; do not claim that it preempts a running native synthesis.
    func wav(_ text: String, voice: String, cancelled: () -> Bool) throws -> Data {
        guard !cancelled() else { throw CancellationError() }
        guard Self.voices.contains(voice) else { throw Failure.invalidVoice }
        guard let synth, !text.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty,
              !text.utf8.contains(0), text.utf16.count <= 120 else { throw Failure.unavailable }
        var samples = try synth(text,voice)
        guard !cancelled() else { throw CancellationError() }
        guard let peak = samples.map({abs($0)}).max(), peak > 0.0001 else { throw Failure.invalidAudio }
        if peak > 0.95 { samples = samples.map { $0 * (0.95 / peak) } }
        var pcm = ReaderLocalPCM(limit:1_440_044)
        try pcm.append(samples,cancelled:cancelled)
        return try pcm.finish(cancelled:cancelled)
    }

    func close() throws {
        synth = nil
        if FileManager.default.fileExists(atPath:cache.path) { try FileManager.default.removeItem(at:cache) }
    }
    deinit { try? close() }
}
#endif
