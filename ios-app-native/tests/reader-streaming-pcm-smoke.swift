import Foundation

@main
struct ReaderStreamingPCMSmoke {
    static func main() async throws {
        let chunks: [[Float]] = [[0, 0.5], [-0.5, 1, -1]]
        let wav = try await ReaderStreamingPCM.render(limit: 54) { sink in
            for chunk in chunks { sink(chunk) }
        }
        var original = ReaderLocalPCM(limit: 54)
        for chunk in chunks { try original.append(chunk, cancelled: { false }) }
        let expected = try original.finish(cancelled: { false })
        precondition(wav == expected && wav.count == 54)
        do {
            _ = try await ReaderStreamingPCM.render(limit: 48) { sink in
                sink([0, 1, -1])
                try Task.checkCancellation()
            }
            preconditionFailure("Accepted oversized audio")
        } catch ReaderLocalPCM.Failure.oversized {}
        do {
            _ = try await ReaderStreamingPCM.render(limit: 54) { sink in sink([Float.nan]) }
            preconditionFailure("Accepted non-finite audio")
        } catch ReaderLocalPCM.Failure.invalidSample {}
        do {
            _ = try await ReaderStreamingPCM.render(limit: 54) { _ in }
            preconditionFailure("Accepted empty audio")
        } catch ReaderLocalPCM.Failure.empty {}
        let task = Task {
            try await ReaderStreamingPCM.render(limit: 100) { sink in
                sink([0.5])
                try await Task.sleep(nanoseconds: 2_000_000_000)
                sink([1])
            }
        }
        task.cancel()
        do {
            _ = try await task.value
            preconditionFailure("Accepted cancelled audio")
        } catch is CancellationError {}
        print("Streaming PCM smoke passed")
    }
}
