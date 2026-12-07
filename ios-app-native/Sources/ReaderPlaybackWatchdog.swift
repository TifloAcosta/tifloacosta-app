/// Pure monotonic-clock policy, owned by the serial native playback adapter.
/// Never considers a timer or sampled position evidence of end-of-file.
struct ReaderPlaybackWatchdog {
    enum Action: Equatable { case none, releaseForRetry, restart(Int), giveUp }
    private enum State { case idle, preparing, playing, waiting }
    private var state = State.idle
    private var lastTime: Int64 = 0
    private var deadline: Int64 = 0
    private var total = 0
    private(set) var frame = 0
    private var retries = 0
    var recovering: Bool { state == .waiting || (state == .preparing && retries > 0) }
    mutating func begin(frame: Int, total: Int, now: Int64) {
        precondition(total > 0 && frame >= 0 && frame < total)
        self.total = total; self.frame = frame; retries = 0
        state = .preparing; lastTime = now; deadline = now + 15_000
    }
    mutating func clear() { state = .idle; total = 0; frame = 0; retries = 0 }
    mutating func started(now: Int64) {
        guard state == .preparing, now >= lastTime else { return }
        state = .playing; lastTime = now; deadline = now + 8_000
    }
    /// A final frame is committed only by the native completion callback.
    @discardableResult mutating func sample(_ value: Int, now: Int64) -> Bool {
        guard state == .playing, now >= lastTime, value >= 0, value <= total else { return false }
        let safe = min(value,total-1)
        guard safe > frame else { return false }
        frame = safe; lastTime = now; deadline = now + 8_000; return true
    }
    mutating func failure(now: Int64) -> Action {
        guard state == .preparing || state == .playing, now >= lastTime else { return .none }
        lastTime = now
        guard retries < 2 else { state = .idle; return .giveUp }
        retries += 1; state = .waiting; deadline = now + Int64(retries*1000)
        return .releaseForRetry
    }
    mutating func poll(now: Int64) -> Action {
        guard state != .idle, now >= lastTime, now >= deadline else { return .none }
        if state == .waiting {
            state = .preparing; lastTime = now; deadline = now + 15_000
            return .restart(frame)
        }
        return failure(now:now)
    }
}
