import Foundation

// Serialized adapter. No fallback, network provider or model path selection.
// A runtime factory must bind the exact approved voice and close partial resources on failure.
final class ReaderNeuralSynthesis<Lease, Handle> {
    enum Failure: Error { case emptyText, cancelled, invalidAudio }
    struct Audio {
        let wav: Data
        let frames: Int
    }
    private let session: ReaderNeuralSession<Lease, Handle>
    private let render: (Handle, String, () -> Bool) throws -> Data
    private let shutdown: (Handle) throws -> Void
    init(acquire: @escaping (ReaderNeuralReadingGate.Choice) -> Lease?,
         release: @escaping (Lease) -> Void,
         render: @escaping (Handle, String, () -> Bool) throws -> Data,
         shutdown: @escaping (Handle) throws -> Void) {
        session = ReaderNeuralSession(acquire: acquire, release: release)
        self.render = render; self.shutdown = shutdown
    }
    func open(_ decision: ReaderNeuralReadingGate.Decision,
              factory: (Lease) throws -> Handle) throws {
        try session.open(decision, factory: factory)
    }
    func openRecoverable(_ decision: ReaderNeuralReadingGate.Decision,
                         factory: (Lease) -> ReaderNeuralSession<Lease, Handle>.OpenResult) throws {
        try session.openRecoverable(decision, factory: factory)
    }
    func synthesize(_ text: String, cancelled: () -> Bool) throws -> Audio {
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw Failure.emptyText }
        guard !cancelled() else { throw Failure.cancelled }
        let wav = try session.withHandle { try render($0, text, cancelled) }
        guard !cancelled() else { throw Failure.cancelled }
        guard let clip = ReaderNeuralAudioContract.validate(wav) else { throw Failure.invalidAudio }
        return Audio(wav: wav, frames: clip.frames)
    }
    func close() throws { try session.close(shutdown) }
}
