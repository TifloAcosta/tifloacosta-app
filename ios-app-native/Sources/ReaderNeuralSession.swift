import Foundation

// Run on the same serialized worker as the installer. Acquire before opening
// a runtime; close all native handles before releasing the model lease.
// A failed close deliberately retains the lease until a successful retry.
final class ReaderNeuralSession<Lease, Handle> {
    enum Failure: Error { case denied, unavailable, busy, closeFailed, partialOpen }
    // A native constructor can fail after allocating resources. In that case
    // retain the partial handle and lease until shutdown confirms closure.
    enum OpenResult { case opened(Handle), failedClean(Error), failedPartial(Handle) }
    private let acquire: (ReaderNeuralReadingGate.Choice) -> Lease?
    private let release: (Lease) -> Void
    private var current: (lease: Lease, handle: Handle)?
    private var transitioning = false
    private var closingFailed = false
    init(acquire: @escaping (ReaderNeuralReadingGate.Choice) -> Lease?,
         release: @escaping (Lease) -> Void) {
        self.acquire = acquire; self.release = release
    }
    func open(_ decision: ReaderNeuralReadingGate.Decision,
              factory: (Lease) throws -> Handle) throws {
        guard current == nil, !transitioning else { throw Failure.busy }
        guard case .ready(let choice) = decision else { throw Failure.denied }
        transitioning = true; defer { transitioning = false }
        guard let lease = acquire(choice) else { throw Failure.unavailable }
        do { current = (lease, try factory(lease)); closingFailed = false }
        catch {
            // Factory must close any partially opened native resources before throwing.
            release(lease); throw error
        }
    }
    func openRecoverable(_ decision: ReaderNeuralReadingGate.Decision,
                         factory: (Lease) -> OpenResult) throws {
        guard current == nil, !transitioning else { throw Failure.busy }
        guard case .ready(let choice) = decision else { throw Failure.denied }
        transitioning = true; defer { transitioning = false }
        guard let lease = acquire(choice) else { throw Failure.unavailable }
        switch factory(lease) {
        case .opened(let handle):
            current = (lease, handle); closingFailed = false
        case .failedClean(let error):
            release(lease); throw error
        case .failedPartial(let handle):
            current = (lease, handle); closingFailed = true; throw Failure.partialOpen
        }
    }
    func withHandle<T>(_ body: (Handle) throws -> T) throws -> T {
        guard !transitioning, !closingFailed, let current else { throw Failure.unavailable }
        transitioning = true; defer { transitioning = false }
        return try body(current.handle)
    }
    func close(_ closeHandle: (Handle) throws -> Void) throws {
        guard !transitioning else { throw Failure.busy }
        guard let current else { return }
        transitioning = true; defer { transitioning = false }
        do { try closeHandle(current.handle) }
        catch { closingFailed = true; throw Failure.closeFailed }
        self.current = nil; closingFailed = false
        release(current.lease)
    }
}
