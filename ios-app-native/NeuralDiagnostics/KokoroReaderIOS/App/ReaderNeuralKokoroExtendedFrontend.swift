#if TIFLO_KOKORO_EXTENDED_DIAGNOSTIC
import Foundation

// Same pinned phonemizers and word boundaries as the successful Mac corpus.
// Diagnostic-only: limited text coverage, no assertion of reading fidelity.
enum ReaderNeuralKokoroExtendedFrontend {
    enum Failure: Error { case unsupported }
    static func phonemes(_ text: String, language: String, cancelled: () -> Bool) throws -> String? {
        guard ["it","ja","pt-BR","zh-CN"].contains(language) else { return nil }
        guard !cancelled() else { throw CancellationError() }
        let punctuation = CharacterSet(charactersIn: ".,!?;:。！？、，；：'’")
        guard !text.isEmpty, text.unicodeScalars.allSatisfy({
            CharacterSet.letters.contains($0) || CharacterSet.nonBaseCharacters.contains($0) ||
            CharacterSet.whitespacesAndNewlines.contains($0) || punctuation.contains($0)
        }) else { throw Failure.unsupported }
        let result: String
        switch language {
        case "it", "pt-BR":
            let f = LatinPhonemizer(language: language == "it" ? .italian : .portuguese)
            var words = [String]()
            for word in text.split(whereSeparator: { $0.isWhitespace }) {
                guard !cancelled() else { throw CancellationError() }
                let ipa = f.phonemize(String(word))
                guard !ipa.isEmpty else { throw Failure.unsupported }
                words.append(ipa)
            }
            result = words.joined(separator: " ")
        case "ja": result = JapanesePhonemizer().phonemize(text)
        case "zh-CN": result = ChinesePhonemizer().phonemize(text)
        default: throw Failure.unsupported
        }
        guard !cancelled() else { throw CancellationError() }
        let trimmed = result.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { throw Failure.unsupported }
        return trimmed
    }
}
#endif
