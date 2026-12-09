import Foundation

// Owned by the installer's serialized worker, never the UI or a second disk owner.
// Adapters are compiled into the app; only exact approved and verified packages open.
final class ReaderNeuralRuntimeOwner<Lease, Handle> {
    typealias G = ReaderNeuralReadingGate
    typealias S = ReaderNeuralSynthesis<Lease, Handle>
    struct Adapter {
        let runtime: G.Runtime
        let fragmentLimit: Int
        let open: (Lease) -> ReaderNeuralSession<Lease, Handle>.OpenResult
        let render: (Handle, String, () -> Bool) throws -> Data
        let close: (Handle) throws -> Void
    }
    enum Start: Equatable, Sendable { case blocked(G.Decision), busy, started(UUID, Int), failed, cleanupRequired(UUID) }
    enum Failure: Error { case stale, fragmentTooLong }
    private let approved: [String: Set<String>]
    private let adapters: [Adapter]
    private let installed: (G.Choice) -> Bool
    private let acquire: (G.Choice) -> Lease?
    private let release: (Lease) -> Void
    private var active: (id: UUID, limit: Int, session: S, usable: Bool)?
    var hasSession: Bool { active != nil }
    init(approved: [String: Set<String>], adapters: [Adapter],
         installed: @escaping (G.Choice) -> Bool,
         acquire: @escaping (G.Choice) -> Lease?, release: @escaping (Lease) -> Void) {
        self.approved = approved; self.adapters = adapters
        self.installed = installed; self.acquire = acquire; self.release = release
    }
    private func decision(_ stored: ReaderNeuralSelection.Stored, use: G.Use) -> G.Decision {
        switch stored {
        case .existingEngine, .inherit: return .existingEngine
        case .invalid: return .denied
        case .neural(let choice):
            // Avoid disk access for an unknown or changed identity.
            let known = approved[choice.voice] == choice.packages && !choice.packages.isEmpty
            let verified = known && installed(choice) ? choice.packages : []
            return G.resolve(choice, use: use, approved: approved, installed: verified,
                             runtimes: adapters.map(\.runtime))
        }
    }
    func choices(use: G.Use) -> [G.Choice] {
        adapters.compactMap { adapter in
            guard (2...1200).contains(adapter.fragmentLimit),
                  case .ready(let choice) = decision(.neural(adapter.runtime.choice), use: use) else { return nil }
            return choice
        }.sorted { $0.voice < $1.voice }
    }
    func start(_ stored: ReaderNeuralSelection.Stored, use: G.Use) -> Start {
        guard active == nil else { return .busy }
        let route = decision(stored, use: use)
        guard case .ready(let choice) = route else { return .blocked(route) }
        guard let adapter = adapters.first(where: { $0.runtime.choice == choice }),
              (2...1200).contains(adapter.fragmentLimit) else { return .blocked(.unsupported) }
        let session = S(acquire: acquire, release: release, render: adapter.render, shutdown: adapter.close)
        let id = UUID()
        active = (id, adapter.fragmentLimit, session, false)
        do {
            try session.openRecoverable(route, factory: adapter.open)
            active?.usable = true
            return .started(id, adapter.fragmentLimit)
        } catch {
            // Even a partially opened native runtime must stay leased on failure.
            do { try session.close(); active = nil; return .failed }
            catch { return .cleanupRequired(id) }
        }
    }
    func render(_ id: UUID, text: String, cancelled: () -> Bool) throws -> Data {
        guard let active, active.id == id, active.usable else { throw Failure.stale }
        guard text.utf16.count <= active.limit else { throw Failure.fragmentTooLong }
        return try active.session.synthesize(text, cancelled: cancelled).wav
    }
    @discardableResult func close(_ id: UUID) throws -> Bool {
        guard let current = active, current.id == id else { return false }
        active?.usable = false
        try current.session.close()
        active = nil
        return true
    }
}
