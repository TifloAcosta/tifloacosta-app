/// One worker lease, retained until actual completion, even after cancellation.
/// Monotonic time in milliseconds; the adapter owns cancellation and alerts.
struct ReaderSynthesisWatchdog {
    enum Action: Equatable { case none, cancel, blocked }
    enum Completion: Equatable { case stale, normal, cancelled, timedOut }
    private enum State { case idle, rendering, cancelling, blocked }
    private var state = State.idle
    private var deadline: Int64 = 0
    private var lastTime: Int64 = 0
    private var timeout = false
    var busy: Bool { state != .idle }
    var blocked: Bool { state == .blocked }
    mutating func begin(now: Int64) -> Bool {
        guard !busy, now >= 0 else { return false }
        state = .rendering; lastTime = now; deadline = now + 60_000; timeout = false
        return true
    }
    mutating func cancel(now: Int64) -> Action {
        guard state == .rendering, now >= lastTime else { return .none }
        state = .cancelling; lastTime = now; deadline = now + 10_000
        return .cancel
    }
    mutating func poll(now: Int64) -> Action {
        guard busy, now >= lastTime, now >= deadline else { return .none }
        if state == .rendering {
            timeout = true
            return cancel(now: now)
        }
        if state == .cancelling {
            state = .blocked; lastTime = now
            return .blocked
        }
        return .none
    }
    /// Call only for the matching worker, after its native work has ended.
    mutating func finish(now: Int64) -> Completion {
        guard busy, now >= lastTime else { return .stale }
        let result: Completion = timeout || (state == .rendering && now >= deadline) ? .timedOut : state == .rendering ? .normal : .cancelled
        state = .idle; timeout = false; lastTime = now
        return result
    }
}
