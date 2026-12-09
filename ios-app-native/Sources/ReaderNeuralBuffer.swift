import Foundation

// Serialized state machine. Audio remains with the player, keyed by ticket.
// A ticket is valid only for this queue and until cancel, seek or failure.
struct ReaderNeuralBuffer {
    struct Ticket: Equatable {
        let id: UUID
        let start: Int
        let end: Int
    }
    private enum Phase { case generating, ready, playing }
    private struct Entry { let ticket: Ticket; var phase: Phase }
    private var entries: [Entry] = []
    private let total: Int
    private(set) var position: Int
    init(total: Int, position: Int = 0) {
        self.total = max(0, total)
        self.position = min(max(0, position), self.total)
    }
    var nextOffset: Int { entries.last?.ticket.end ?? position }
    var canReserve: Bool { entries.count < 2 && nextOffset < total }
    mutating func reserve(start: Int, end: Int) -> Ticket? {
        guard canReserve, start == nextOffset, end > start, end <= total else { return nil }
        let ticket = Ticket(id: UUID(), start: start, end: end)
        entries.append(Entry(ticket: ticket, phase: .generating))
        return ticket
    }
    // Call only after validating the audio. Never changes saved position.
    mutating func generated(_ ticket: Ticket) -> Bool {
        guard let i = entries.firstIndex(where: { $0.ticket == ticket }), entries[i].phase == .generating else { return false }
        entries[i].phase = .ready
        return true
    }
    mutating func beginPlayback() -> Ticket? {
        guard entries.first?.phase == .ready else { return nil }
        entries[0].phase = .playing
        return entries[0].ticket
    }
    mutating func completed(_ ticket: Ticket) -> Bool {
        guard entries.first?.ticket == ticket, entries.first?.phase == .playing else { return false }
        position = ticket.end
        entries.removeFirst()
        return true
    }
    // Caller cancels work and discards audio for all invalidated tickets.
    mutating func failed(_ ticket: Ticket) -> Bool {
        guard entries.contains(where: { $0.ticket == ticket }) else { return false }
        cancel(); return true
    }
    mutating func cancel() { entries.removeAll() }
    mutating func seek(_ target: Int) {
        cancel(); position = min(max(0, target), total)
    }
}
