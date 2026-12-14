import Foundation
// Diagnostic only. Pinned upstream Swift phonemizers are fetched separately.
// Use word-level Latin/Hindi paths to preserve explicit word boundaries.
let samples: [String: [String]] = [
 "hi": ["आज हम किताब पढ़ना जारी रखते हैं।", "यह एक नई आवाज़ है।"],
 "it": ["Oggi continuiamo a leggere il libro.", "Questa è una nuova voce."],
 "ja": ["今日は本の続きを読みます。", "これは新しい声です。"],
 "pt-BR": ["Hoje continuamos a ler o livro.", "Esta é uma nova voz."],
 "zh-CN": ["今天我们继续读这本书。", "这是一个新的声音。"]
]
func convert(_ text: String, _ language: String) -> String {
    switch language {
    case "hi":
        return text.split(whereSeparator: { $0.isWhitespace }).map { HindiPhonemizer().phonemize(String($0)) }.joined(separator: " ")
    case "it", "pt-BR":
        let f = LatinPhonemizer(language: language == "it" ? .italian : .portuguese)
        return text.split(whereSeparator: { $0.isWhitespace }).map { f.phonemize(String($0)) }.joined(separator: " ")
    case "ja": return JapanesePhonemizer().phonemize(text)
    case "zh-CN": return ChinesePhonemizer().phonemize(text)
    default: fatalError("unsupported diagnostic locale")
    }
}
var result: [[String: String]] = []
for locale in samples.keys.sorted() {
    for text in samples[locale]! {
        let phonemes = convert(text, locale).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !phonemes.isEmpty else { fatalError("Empty phonemes: " + locale) }
        result.append(["locale":locale,"text":text,"phonemes":phonemes])
    }
}
let bytes = try JSONSerialization.data(withJSONObject: result, options: [.prettyPrinted,.sortedKeys])
try bytes.write(to: URL(fileURLWithPath: CommandLine.arguments[1]))
