import Foundation
import SherpaOnnx

/// Native synthesis for verified Sherpa-format Supertonic 3 packages.
final class ReaderNeuralSupertonicEngine {
    enum Failure: Error { case unavailable, invalidAudio }

    private var engine: SherpaOnnxOfflineTtsWrapper?
    private let language: String
    private let speaker: Int

    init(root: URL, language: String, speaker: Int) throws {
        self.language = language
        self.speaker = speaker
        let config = sherpaOnnxOfflineTtsSupertonicModelConfig(
            durationPredictor: root.appendingPathComponent("duration_predictor.int8.onnx").path,
            textEncoder: root.appendingPathComponent("text_encoder.int8.onnx").path,
            vectorEstimator: root.appendingPathComponent("vector_estimator.int8.onnx").path,
            vocoder: root.appendingPathComponent("vocoder.int8.onnx").path,
            ttsJson: root.appendingPathComponent("tts.json").path,
            unicodeIndexer: root.appendingPathComponent("unicode_indexer.bin").path,
            voiceStyle: root.appendingPathComponent("voice.bin").path)
        let model = sherpaOnnxOfflineTtsModelConfig(numThreads: 2, supertonic: config)
        var options = sherpaOnnxOfflineTtsConfig(model: model)
        let runtime = SherpaOnnxOfflineTtsWrapper(config: &options)
        guard runtime.tts != nil else { throw Failure.unavailable }
        engine = runtime
    }

    private final class Cancellation {
        let check: () -> Bool
        init(_ check: @escaping () -> Bool) { self.check = check }
    }

    func render(_ text: String, cancelled: () -> Bool) throws -> (samples: [Float], sampleRate: Int) {
        guard !cancelled() else { throw CancellationError() }
        guard let engine else { throw Failure.unavailable }
        let config = SherpaOnnxGenerationConfigSwift(sid: speaker, extra: ["lang": language])
        let audio = withoutActuallyEscaping(cancelled) { check in
            let cancellation = Cancellation(check)
            let context = Unmanaged.passUnretained(cancellation).toOpaque()
            return withExtendedLifetime(cancellation) {
                engine.generateWithConfig(text: text, config: config, callback: { _, _, _, raw in
                    guard let raw else { return 0 }
                    return Unmanaged<Cancellation>.fromOpaque(raw).takeUnretainedValue().check() ? 0 : 1
                }, arg: context)
            }
        }
        guard !cancelled() else { throw CancellationError() }
        let rate = Int(audio.sampleRate)
        guard (8_000...96_000).contains(rate), (1...rate * 30).contains(Int(audio.n)),
              audio.samples.allSatisfy(\.isFinite) else { throw Failure.invalidAudio }
        return (audio.samples, rate)
    }

    func close() { engine = nil }
}
