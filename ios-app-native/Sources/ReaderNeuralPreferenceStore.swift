import Foundation

struct ReaderNeuralPlaybackProfile: Codable, Equatable {
    var rate: Double? = nil
    var gain: Double? = nil
    // nil inherits; zero preserves natural pauses; positive limits quiet runs.
    var pauseLimit: Double? = nil
    var pitchRatio: Double? = nil
    var isValid: Bool {
        (rate.map { $0.isFinite && (0.6...2.0).contains($0) } ?? true) &&
        (gain.map { $0.isFinite && (0.0...1.0).contains($0) } ?? true) &&
        (pauseLimit.map { $0 == 0 || ($0.isFinite && (0.25...2.0).contains($0)) } ?? true) &&
        (pitchRatio.map { $0.isFinite && (0.8...1.2).contains($0) } ?? true)
    }
}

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
    private func profileKey(voice: String, book: UUID?) -> String {
        "native-reader-neural-playback-profile-v1-" + (book?.uuidString.lowercased() ?? "global") + "-" + voice
    }
    func storedProfile(voice: String, book: UUID?) -> ReaderNeuralPlaybackProfile {
        guard let data = defaults.data(forKey: profileKey(voice: voice, book: book)),
              let value = try? JSONDecoder().decode(ReaderNeuralPlaybackProfile.self, from: data),
              value.isValid else { return .init() }
        return value
    }
    func effectiveProfile(voice: String, book: UUID?) -> ReaderNeuralPlaybackProfile {
        let global = storedProfile(voice: voice, book: nil)
        guard let book else { return global }
        let specific = storedProfile(voice: voice, book: book)
        return .init(rate: specific.rate ?? global.rate, gain: specific.gain ?? global.gain,
                     pauseLimit: specific.pauseLimit ?? global.pauseLimit,
                     pitchRatio: specific.pitchRatio ?? global.pitchRatio)
    }
    @discardableResult func saveProfile(_ profile: ReaderNeuralPlaybackProfile, voice: String, book: UUID?) -> Bool {
        guard !voice.isEmpty, profile.isValid else { return false }
        let key = profileKey(voice: voice, book: book)
        if profile == .init() { defaults.removeObject(forKey: key); return true }
        guard let data = try? JSONEncoder().encode(profile) else { return false }
        defaults.set(data, forKey: key)
        return true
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
