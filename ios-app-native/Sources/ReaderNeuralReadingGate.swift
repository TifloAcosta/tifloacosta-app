import Foundation

// Pure routing contract. No I/O, network, runtime loading, or authorization.
// Evidence is supplied only by the compiled manifest and serialized owner.
enum ReaderNeuralReadingGate {
    enum Use: Hashable, Sendable { case reading, preview, audio, daisy }
    struct Choice: Equatable, Sendable {
        let voice: String
        let packages: Set<String>
    }
    struct Runtime {
        let choice: Choice
        let uses: Set<Use>
        let offline: Bool
    }
    enum Decision: Equatable, Sendable { case existingEngine, denied, needsInstall, needsReselection, unsupported, ready(Choice) }
    static func resolve(_ selection: Choice?, use: Use,
                        approved: [String: Set<String>],
                        installed: Set<String>, runtimes: [Runtime]) -> Decision {
        guard let selection else { return .existingEngine }
        guard let packages = approved[selection.voice], !packages.isEmpty else { return .denied }
        guard selection.packages == packages else { return .needsReselection }
        guard packages.isSubset(of: installed) else { return .needsInstall }
        let matching = runtimes.filter { $0.choice == selection }
        guard matching.count == 1, let runtime = matching.first,
              runtime.offline, runtime.uses.contains(use) else { return .unsupported }
        // Ready permits requesting an exact-package lease, not opening files.
        return .ready(selection)
    }
    struct Playback {
        private(set) var position: Int
        private(set) var active: UUID?
        private var end: Int?
        init(position: Int) { self.position = max(0, position) }
        mutating func begin(until next: Int) -> UUID? {
            guard next > position else { return nil }
            let token = UUID(); active = token; end = next; return token
        }
        mutating func completed(_ token: UUID) -> Bool {
            guard active == token, let end else { return false }
            position = end; active = nil; self.end = nil; return true
        }
        mutating func stop() { active = nil; end = nil }
        mutating func seek(_ target: Int) { stop(); position = max(0, target) }
    }
}
