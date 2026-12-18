import Foundation

// Player-side queue. Two clips maximum, one of which may be playing.
// Positions use UTF-16 internally; the reader translates to its stored units.
// A paused player retains the active clip/frame. Stop and seek discard all tickets.
final class ReaderNeuralPlaybackPipeline {
    typealias Ticket = ReaderNeuralBuffer.Ticket
    struct Request { let ticket: Ticket; let text: String }
    enum Clip { case speech(Ticket, Data), whitespace(Ticket) }
    private let source: String
    private let limit: Int
    private let firstLimit: Int
    private var firstSpeechReserved = false
    private let total: Int
    private var cursor: ReaderNeuralTextFragments.Cursor
    private var buffer: ReaderNeuralBuffer
    private var pending: [UUID: Request] = [:]
    private var ready: [UUID: Clip] = [:]
    private(set) var paused = false
    var position: Int { buffer.position }
    var finished: Bool { position == total }
    init?(text: String, from: Int = 0, limit: Int, firstLimit: Int? = nil) {
        guard (2...1200).contains(limit), let cursor = ReaderNeuralTextFragments.Cursor(text, from: from) else { return nil }
        source = text; self.limit = limit; self.firstLimit = max(2,min(limit,firstLimit ?? limit)); total = text.utf16.count
        self.cursor = cursor; buffer = ReaderNeuralBuffer(total: total, position: from)
    }
    // Whitespace is an ordered, explicit no-audio clip, never a request to TTS.
    func reserve() -> Request? {
        guard !paused, buffer.canReserve, cursor.position == buffer.nextOffset,
              let fragment = cursor.next(limit: firstSpeechReserved ? limit : firstLimit),
              let ticket = buffer.reserve(start: fragment.start, end: fragment.end) else { return nil }
        let request = Request(ticket: ticket, text: fragment.text)
        if fragment.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            guard buffer.generated(ticket) else { return nil }
            ready[ticket.id] = .whitespace(ticket)
        } else { firstSpeechReserved = true; pending[ticket.id] = request }
        return request
    }
    func needsAudio(_ request: Request) -> Bool { pending[request.ticket.id]?.ticket == request.ticket }
    // Late or duplicate results are ignored. Invalid audio aborts this generation.
    func generated(_ ticket: Ticket, wav: Data) -> Bool {
        guard pending[ticket.id]?.ticket == ticket else { return false }
        guard ReaderNeuralAudioContract.validate(wav) != nil else { _ = failed(ticket); return false }
        guard buffer.generated(ticket) else { return false }
        pending.removeValue(forKey: ticket.id); ready[ticket.id] = .speech(ticket, wav)
        return true
    }
    func beginPlayback() -> Clip? {
        guard !paused, let ticket = buffer.beginPlayback() else { return nil }
        return ready.removeValue(forKey: ticket.id)
    }
    // Only the active player's genuine completion (or an explicit whitespace
    // clip) may acknowledge this ticket. Prefetch does not persist progress.
    func completed(_ ticket: Ticket) -> Bool { !paused && buffer.completed(ticket) }
    func failed(_ ticket: Ticket) -> Bool {
        guard buffer.failed(ticket) else { return false }
        reset(); return true
    }
    private func reset() {
        pending.removeAll(); ready.removeAll(); firstSpeechReserved = false
        cursor = ReaderNeuralTextFragments.Cursor(source, from: position)!
    }
    func pause() { paused = true }
    func resume() { paused = false }
    @discardableResult func seek(_ target: Int) -> Bool {
        guard let next = ReaderNeuralTextFragments.Cursor(source, from: target) else { return false }
        buffer.seek(target); pending.removeAll(); ready.removeAll(); firstSpeechReserved = false; cursor = next
        return true
    }
    func stop() { buffer.cancel(); reset(); paused = true }
}
