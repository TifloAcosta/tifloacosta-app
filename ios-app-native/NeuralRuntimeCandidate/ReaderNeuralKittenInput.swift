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

/// A local diagnostic session. Its caller supplies an already verified model,
/// vocabulary and voice matrix from the same package revision.
final class ReaderNeuralKittenSession {
    private static let textParts = try! NSRegularExpression(pattern: #"[\p{L}\p{M}]+|[.,!?;:]|\s+"#)
    private let runtime: ReaderNeuralKittenONNX
    private let vocabulary: [String: Int64]
    private let voiceEmbedding: [Float]

    init(model: URL, vocabulary: [String: Int64], voiceEmbedding: [Float]) throws {
        runtime = try ReaderNeuralKittenONNX(model: model)
        self.vocabulary = vocabulary
        self.voiceEmbedding = voiceEmbedding
    }

    func render(spanish text: String, frontend: ReaderNeuralLocalG2P,
                cancelled: () -> Bool) throws -> [Float] {
        let prepared = try ReaderNeuralSpanishText.prepare(text)
        let source = prepared as NSString
        var position = 0
        var ipa = ""
        for match in Self.textParts.matches(in: prepared, range: NSRange(location: 0, length: source.length)) {
            guard !cancelled() else { throw CancellationError() }
            guard match.range.location == position else {
                throw ReaderNeuralKittenInput.Failure.unsupportedPhoneme
            }
            position = NSMaxRange(match.range)
            let part = source.substring(with: match.range)
            if part.rangeOfCharacter(from: .letters) != nil {
                ipa += try frontend.phonemes(for: part)
            } else {
                ipa += part.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? " " : part
            }
        }
        guard position == source.length else {
            throw ReaderNeuralKittenInput.Failure.unsupportedPhoneme
        }
        for (sequence, symbol) in [("t͡ʃ", "ʧ"), ("tʃ", "ʧ"), ("d͡ʒ", "ʤ"), ("dʒ", "ʤ")]
        where vocabulary[symbol] != nil {
            ipa = ipa.replacingOccurrences(of: sequence, with: symbol)
        }
        return try render(ipa: ipa, cancelled: cancelled)
    }

    func render(ipa: String, cancelled: () -> Bool) throws -> [Float] {
        guard !cancelled() else { throw CancellationError() }
        let tensors = try ReaderNeuralKittenInput.tensors(
            ipa: ipa, vocabulary: vocabulary, voiceEmbedding: voiceEmbedding)
        let ids = tensors.inputIDs.withUnsafeBytes { Data($0) }
        let style = tensors.style.withUnsafeBytes { Data($0) }
        let waveform = try runtime.waveform(ids: ids, style: style)
        guard !cancelled() else { throw CancellationError() }
        let stride = MemoryLayout<Float>.stride
        guard waveform.count % stride == 0 else { throw ReaderNeuralKittenInput.Failure.invalidAudio }
        var samples = [Float](repeating: 0, count: waveform.count / stride)
        _ = samples.withUnsafeMutableBytes { waveform.copyBytes(to: $0) }
        return try ReaderNeuralKittenInput.pcmSamples(samples)
    }
}
