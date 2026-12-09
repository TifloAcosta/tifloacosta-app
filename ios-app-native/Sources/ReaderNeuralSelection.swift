import Foundation

// Portable preference record. An invalid explicit choice must never become
// an implicit system voice or inherit a different voice from global settings.
enum ReaderNeuralSelection {
    typealias Choice = ReaderNeuralReadingGate.Choice
    enum Stored: Equatable, Sendable { case inherit, existingEngine, neural(Choice), invalid }
    private static func validVoice(_ s: String) -> Bool {
        s.range(of: #"\A[A-Za-z0-9][A-Za-z0-9_.:+-]{0,255}\z"#, options: .regularExpression) != nil
    }
    private static func validPackage(_ s: String) -> Bool {
        s.range(of: #"\A[a-f0-9]{64}\z"#, options: .regularExpression) != nil
    }
    static func encode(_ stored: Stored) -> String? {
        switch stored {
        case .inherit, .invalid: return nil
        case .existingEngine: return "v1|existing"
        case .neural(let choice):
            guard validVoice(choice.voice), !choice.packages.isEmpty,
                  choice.packages.allSatisfy(validPackage) else { return nil }
            return "v1|neural|" + choice.voice + "|" + choice.packages.sorted().joined(separator: ",")
        }
    }
    static func decode(_ value: String?) -> Stored {
        guard let value else { return .inherit }
        if value == "v1|existing" { return .existingEngine }
        let fields = value.components(separatedBy: "|")
        guard fields.count == 4, fields[0] == "v1", fields[1] == "neural", validVoice(fields[2]) else { return .invalid }
        let packages = fields[3].components(separatedBy: ",")
        let choice = Choice(voice: fields[2], packages: Set(packages))
        guard encode(.neural(choice)) == value else { return .invalid }
        return .neural(choice)
    }
    static func effective(global: String?, book: String?) -> Stored {
        let specific = decode(book)
        guard specific == .inherit else { return specific }
        let general = decode(global)
        return general == .inherit ? .existingEngine : general
    }
}
