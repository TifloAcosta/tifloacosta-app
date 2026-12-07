import Foundation

/// Collect chunks directly from a native producer without building a second
/// full Float32 array. The budget limits accumulated WAV, not SDK allocations.
/// Cancellation does not return until the producer has really returned.
enum ReaderStreamingPCM {
    typealias Sink = @Sendable ([Float]) -> Void
    typealias Producer = @Sendable (@escaping Sink) async throws -> Void

    private final class Collector: @unchecked Sendable {
        private let lock = NSLock()
        private var pcm: ReaderLocalPCM
        private var failure: Error?
        private var cancelWorker: (@Sendable () -> Void)?
        private var finished = false

        init(limit: Int) { pcm = ReaderLocalPCM(limit: limit) }

        func installCancellation(_ cancel: @escaping @Sendable () -> Void) {
            lock.lock()
            cancelWorker = cancel
            let needsCancel = failure != nil
            lock.unlock()
            if needsCancel { cancel() }
        }

        func append(_ samples: [Float]) {
            lock.lock()
            guard failure == nil, !finished else { lock.unlock(); return }
            do {
                try pcm.append(samples, cancelled: { false })
                lock.unlock()
            } catch {
                failure = error
                let cancel = cancelWorker
                lock.unlock()
                cancel?()
            }
        }

        func cancel() {
            lock.lock()
            if failure == nil && !finished { failure = ReaderLocalPCM.Failure.cancelled }
            let cancel = cancelWorker
            lock.unlock()
            cancel?()
        }

        func finish(_ result: Result<Void, Error>) throws -> Data {
            lock.lock()
            defer { lock.unlock() }
            finished = true
            cancelWorker = nil
            if let failure { throw failure }
            try result.get()
            return try pcm.finish(cancelled: { false })
        }
    }

    static func render(limit: Int, produce: @escaping Producer) async throws -> Data {
        try Task.checkCancellation()
        let collector = Collector(limit: limit)
        let worker = Task {
            try Task.checkCancellation()
            try await produce { collector.append($0) }
        }
        collector.installCancellation { worker.cancel() }
        return try await withTaskCancellationHandler {
            let result = await worker.result
            do {
                let output = try collector.finish(result)
                try Task.checkCancellation()
                return output
            } catch {
                try Task.checkCancellation()
                throw error
            }
        } onCancel: {
            collector.cancel()
        }
    }
}
