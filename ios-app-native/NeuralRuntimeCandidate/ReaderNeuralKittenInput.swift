import Foundation

/// Input contract for the pinned Kitten Pico ES ONNX model. The frontend
/// supplies IPA; orthographic text must go through a Spanish phonemizer first.
enum ReaderNeuralKittenInput {
    enum Failure: Error {
        case emptyInput, unsupportedPhoneme, inputTooLong, invalidVoice, invalidAudio
    }

    struct Tensors {
        let inputIDs: [Int64]
        let style: [Float]
        let speed: [Float]
    }

    static func tensors(ipa: String, vocabulary: [String: Int64],
                        voiceEmbedding: [Float]) throws -> Tensors {
        let normalized = ipa.precomposedStringWithCanonicalMapping
        guard !normalized.isEmpty else { throw Failure.emptyInput }
        guard normalized.unicodeScalars.count <= 350 else { throw Failure.inputTooLong }
        guard voiceEmbedding.count == 510 * 256 else { throw Failure.invalidVoice }
        var tokens: [Int64] = []
        for scalar in normalized.unicodeScalars {
            guard let token = vocabulary[String(scalar)], token >= 0 else {
                throw Failure.unsupportedPhoneme
            }
            tokens.append(token)
        }
        let offset = tokens.count * 256
        let style = Array(voiceEmbedding[offset ..< offset + 256])
        guard style.allSatisfy(\.isFinite) else { throw Failure.invalidVoice }
        return Tensors(inputIDs: [0] + tokens + [0], style: style, speed: [1])
    }

    /// Keep a waveform's dynamics when the model emits peaks above full scale.
    /// The common WAV encoder can then quantize without hard clipping.
    static func pcmSamples(_ waveform: [Float]) throws -> [Float] {
        guard !waveform.isEmpty, waveform.count <= 24_000 * 180 else { throw Failure.invalidAudio }
        var peak: Float = 0
        for sample in waveform {
            guard sample.isFinite else { throw Failure.invalidAudio }
            peak = max(peak, abs(sample))
        }
        guard peak > 1 else { return waveform }
        return waveform.map { $0 / peak }
    }
}
