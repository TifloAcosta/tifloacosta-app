import Foundation

/// Retry only transient transport failures of an identical read-only byte range.
/// HTTP quota, permission, and invalid range responses are never retried here.
enum NativeCinemaDriveRetry {
    static func canRetry(_ error: Error) -> Bool {
        guard let code = (error as? URLError)?.code else { return false }
        switch code {
        case .timedOut, .networkConnectionLost, .cannotConnectToHost, .cannotFindHost, .dnsLookupFailed:
            return true
        default:
            return false
        }
    }

    static func run<T>(
        sleep: (UInt64) async throws -> Void = { try await Task.sleep(nanoseconds: $0) },
        operation: () async throws -> T
    ) async throws -> T {
        let delays: [UInt64] = [500_000_000, 1_000_000_000]
        for delay in delays {
            try Task.checkCancellation()
            do { return try await operation() }
            catch {
                try Task.checkCancellation()
                guard canRetry(error) else { throw error }
                try await sleep(delay)
            }
        }
        try Task.checkCancellation()
        return try await operation()
    }
}
