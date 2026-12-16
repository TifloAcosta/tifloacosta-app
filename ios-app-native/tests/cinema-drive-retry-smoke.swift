import Foundation

@main struct CinemaDriveRetrySmoke {
    enum ProviderError: Error { case quota, permission, invalidResponse }
    static func main() async throws {
        var attempts = 0
        var delays: [UInt64] = []
        let value: String = try await NativeCinemaDriveRetry.run(sleep: { delays.append($0) }) {
            attempts += 1
            if attempts < 3 { throw URLError(.networkConnectionLost) }
            return "range intact"
        }
        precondition(value == "range intact" && attempts == 3 && delays == [500_000_000, 1_000_000_000])
        for error: Error in [ProviderError.quota, ProviderError.permission, ProviderError.invalidResponse, URLError(.cancelled), URLError(.notConnectedToInternet), URLError(.badServerResponse)] {
            attempts = 0; delays = []
            do {
                let _: Int = try await NativeCinemaDriveRetry.run(sleep: { delays.append($0) }) {
                    attempts += 1; throw error
                }
                preconditionFailure("Unexpected success")
            } catch { precondition(attempts == 1 && delays.isEmpty) }
        }
        attempts = 0; delays = []
        do {
            let _: Int = try await NativeCinemaDriveRetry.run(sleep: { delays.append($0) }) {
                attempts += 1; throw URLError(.timedOut)
            }
            preconditionFailure("Unexpected success")
        } catch { precondition(attempts == 3 && delays.count == 2) }
        attempts = 0
        do {
            let _: Int = try await NativeCinemaDriveRetry.run(sleep: { _ in throw CancellationError() }) {
                attempts += 1; throw URLError(.networkConnectionLost)
            }
            preconditionFailure("Unexpected success")
        } catch is CancellationError { precondition(attempts == 1) }
        print("PASS: recovery, retry cap, provider errors, cancellation")
    }
}
