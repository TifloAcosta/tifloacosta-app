import Foundation

// Separate namespace: never rewrites existing engine or document preferences.
// A missing record inherits; a record of the wrong type blocks neural routing.
struct ReaderNeuralPreferenceStore {
    typealias S = ReaderNeuralSelection
    typealias G = ReaderNeuralReadingGate
    private let defaults: UserDefaults
    init(defaults: UserDefaults = .standard) { self.defaults = defaults }
    private func key(_ book: UUID?) -> String {
        "native-reader-neural-selection-v1-" + (book?.uuidString.lowercased() ?? "global")
    }
    func stored(book: UUID?) -> S.Stored {
        guard let raw = defaults.object(forKey: key(book)) else { return .inherit }
        guard let value = raw as? String else { return .invalid }
        return S.decode(value)
    }
    func effective(book: UUID?) -> S.Stored {
        if let book {
            let specific = stored(book: book)
            if specific != .inherit { return specific }
        }
        let global = stored(book: nil)
        return global == .inherit ? .existingEngine : global
    }
    // Only explicit inheritance clears a record. Invalid choices do not mutate it.
    @discardableResult func save(_ choice: S.Stored, book: UUID?) -> Bool {
        if choice == .inherit { defaults.removeObject(forKey: key(book)); return true }
        guard let encoded = S.encode(choice) else { return false }
        defaults.set(encoded, forKey: key(book)); return true
    }
    func resolve(book: UUID?, use: G.Use, approved: [String: Set<String>],
                 installed: Set<String>, runtimes: [G.Runtime]) -> G.Decision {
        switch effective(book: book) {
        case .existingEngine: return .existingEngine
        case .invalid, .inherit: return .denied
        case .neural(let choice):
            return G.resolve(choice, use: use, approved: approved, installed: installed, runtimes: runtimes)
        }
    }
}
