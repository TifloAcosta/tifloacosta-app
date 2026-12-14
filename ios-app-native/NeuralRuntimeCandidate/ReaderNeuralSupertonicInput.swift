import Foundation

/// Turns prepared text into the single-utterance input for Supertonic 3.
struct ReaderNeuralSupertonicInput {
    enum Failure: Error { case invalidIndexer, invalidLanguage, unsupportedCharacter, invalidLength }

    let textIDs: [Int64]
    let textMask: [Float]

    init(preparedText: String, language: String, indexerData: Data) throws {
        let indexer = try JSONDecoder().decode([Int64].self, from: indexerData)
        guard !indexer.isEmpty, indexer.count <= 0x110000 else { throw Failure.invalidIndexer }
        guard language.utf8.count == 2, language.utf8.allSatisfy({ (97...122).contains($0) }) else {
            throw Failure.invalidLanguage
        }
        let text = preparedText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !text.contains("<"), !text.contains(">"), text.unicodeScalars.count <= 512 else {
            throw Failure.invalidLength
        }
        let tagged = "<\(language)>\(text)</\(language)>"
        textIDs = try tagged.unicodeScalars.map { scalar in
            let index = Int(scalar.value)
            guard index < indexer.count, indexer[index] >= 0 else {
                throw Failure.unsupportedCharacter
            }
            return indexer[index]
        }
        textMask = Array(repeating: 1, count: textIDs.count)
    }
}
