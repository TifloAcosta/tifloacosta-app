import AVFoundation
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
        let files = ["duration_predictor.int8.onnx", "text_encoder.int8.onnx",
                     "vector_estimator.int8.onnx", "vocoder.int8.onnx",
                     "tts.json", "unicode_indexer.bin", "voice.bin"]
        for file in files {
            let resource = try root.appendingPathComponent(file).resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey])
            guard resource.isRegularFile == true, resource.isSymbolicLink == false else { throw Failure.unavailable }
        }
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

    func renderWAV(_ text: String, cancelled: () -> Bool) throws -> Data {
        let audio = try render(text, cancelled: cancelled)
        let samples = try Self.readerSamples(audio.samples, at: audio.sampleRate)
        var pcm = ReaderLocalPCM(limit: 1_440_044)
        try pcm.append(samples, cancelled: cancelled)
        return try pcm.finish(cancelled: cancelled)
    }

    private static func readerSamples(_ samples: [Float], at rate: Int) throws -> [Float] {
        guard rate != 24_000 else { return samples }
        guard let inputFormat = AVAudioFormat(standardFormatWithSampleRate: Double(rate), channels: 1),
              let outputFormat = AVAudioFormat(standardFormatWithSampleRate: 24_000, channels: 1),
              let converter = AVAudioConverter(from: inputFormat, to: outputFormat),
              let input = AVAudioPCMBuffer(pcmFormat: inputFormat, frameCapacity: AVAudioFrameCount(samples.count)),
              let inputChannel = input.floatChannelData?[0],
              let output = AVAudioPCMBuffer(pcmFormat: outputFormat, frameCapacity: 720_032) else {
            throw Failure.invalidAudio
        }
        input.frameLength = AVAudioFrameCount(samples.count)
        samples.withUnsafeBufferPointer { source in
            if let base = source.baseAddress { inputChannel.update(from: base, count: source.count) }
        }
        var provided = false
        var error: NSError?
        let status = converter.convert(to: output, error: &error) { _, flag in
            if provided {
                flag.pointee = .endOfStream
                return nil
            }
            provided = true
            flag.pointee = .haveData
            return input
        }
        guard status != .error, error == nil, (1...720_000).contains(Int(output.frameLength)),
              let channel = output.floatChannelData?[0] else { throw Failure.invalidAudio }
        return Array(UnsafeBufferPointer(start: channel, count: Int(output.frameLength)))
    }

    func close() { engine = nil }
}
