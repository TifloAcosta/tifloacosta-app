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
        let voice = choice.voice, otherVoice = "fixture:other"
        let globalProfile = ReaderNeuralPlaybackProfile(rate: 1.15, gain: 0.65, pauseLimit: 0.6)
        precondition(store.effectiveProfile(voice: voice, book: book) == .init())
        precondition(store.saveProfile(globalProfile, voice: voice, book: nil))
        precondition(store.effectiveProfile(voice: voice, book: book) == globalProfile)
        precondition(store.saveProfile(.init(gain: 0.25), voice: voice, book: book))
        precondition(store.effectiveProfile(voice: voice, book: book) == .init(rate: 1.15, gain: 0.25, pauseLimit: 0.6))
        precondition(store.effectiveProfile(voice: voice, book: other) == globalProfile)
        precondition(store.effectiveProfile(voice: otherVoice, book: book) == .init())
        precondition(!store.saveProfile(.init(rate: .infinity), voice: voice, book: book))
        precondition(!store.saveProfile(.init(gain: -0.5), voice: voice, book: book))
        precondition(reopened.effectiveProfile(voice: voice, book: book) == .init(rate: 1.15, gain: 0.25, pauseLimit: 0.6))
        precondition(!store.saveProfile(.init(pauseLimit: -1), voice: voice, book: book))
        precondition(store.saveProfile(.init(pauseLimit: 0), voice: voice, book: book))
        precondition(store.effectiveProfile(voice: voice, book: book).pauseLimit == 0)
        precondition(store.saveProfile(.init(), voice: voice, book: book))
        precondition(store.effectiveProfile(voice: voice, book: book) == globalProfile)
        precondition(store.saveProfile(.init(pitchRatio: 0.9), voice: otherVoice, book: nil))
        precondition(store.effectiveProfile(voice: otherVoice, book: book).pitchRatio == 0.9)
        precondition(store.saveProfile(.init(pitchRatio: 1), voice: otherVoice, book: book))
        precondition(store.effectiveProfile(voice: otherVoice, book: book).pitchRatio == 1)
        precondition(!store.saveProfile(.init(pitchRatio: 0.2), voice: otherVoice, book: book))
        print("Neural preference store smoke passed")
    }
}
