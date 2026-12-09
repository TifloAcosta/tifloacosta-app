import Foundation
@main struct PreferenceStoreSmoke {
    static func main() {
        let name = "neural-fixture-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: name)!
        defer { defaults.removePersistentDomain(forName: name) }
        typealias S = ReaderNeuralSelection
        typealias G = ReaderNeuralReadingGate
        let store = ReaderNeuralPreferenceStore(defaults: defaults)
        let book = UUID(), other = UUID(), package = String(repeating: "a", count: 64)
        let choice = G.Choice(voice: "fixture:voice", packages: [package])
        let selected = S.Stored.neural(choice)
        func resolve(_ id: UUID?) -> G.Decision {
            store.resolve(book: id, use: .reading, approved: [choice.voice: [package]], installed: [package],
                          runtimes: [.init(choice: choice, uses: [.reading], offline: true)])
        }
        precondition(resolve(book) == .existingEngine)
        precondition(store.save(selected, book: nil) && resolve(book) == .ready(choice))
        precondition(store.save(.existingEngine, book: book) && resolve(book) == .existingEngine)
        precondition(resolve(other) == .ready(choice))
        precondition(!store.save(.invalid, book: book) && resolve(book) == .existingEngine)
        precondition(store.save(.inherit, book: book) && resolve(book) == .ready(choice))
        let key = "native-reader-neural-selection-v1-" + book.uuidString.lowercased()
        defaults.set(17, forKey: key)
        precondition(resolve(book) == .denied && resolve(other) == .ready(choice))
        defaults.set("v99|existing", forKey: key)
        precondition(resolve(book) == .denied)
        let reopened = ReaderNeuralPreferenceStore(defaults: UserDefaults(suiteName: name)!)
        precondition(reopened.effective(book: book) == .invalid && reopened.effective(book: other) == selected)
        precondition(store.save(.inherit, book: book))
        precondition(store.resolve(book: book, use: .reading, approved: [:], installed: [], runtimes: []) == .denied)
        precondition(store.save(.inherit, book: nil) && resolve(book) == .existingEngine)
        print("Neural preference store smoke passed")
    }
}
