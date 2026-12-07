import Foundation

@main
struct ReaderPhononCheckpointSmoke {
    static func main() throws {
        var pcm = ReaderLocalPCM(limit: 100)
        try pcm.append([0, 0.5, -0.5, 1, -1], cancelled: { false })
        let wav = try pcm.finish(cancelled: { false })
        let identity = "doc:es:prueba"
        let record = ReaderPhononCheckpoint(identity: identity, start: 100, end: 340, frame: 3, data: wav)!
        let bytes = record.encode()
        let decoded = ReaderPhononCheckpoint.decode(bytes, identity: identity, cursor: 100)!
        precondition(decoded.start == 100 && decoded.end == 340 && decoded.frame == 3 && decoded.data == wav)
        precondition(ReaderPhononCheckpoint.decode(bytes, identity: "other", cursor: 100) == nil)
        precondition(ReaderPhononCheckpoint.decode(bytes, identity: identity, cursor: 99) == nil)
        precondition(ReaderPhononCheckpoint.decode(Data(bytes.dropLast()), identity: identity, cursor: 100) == nil)
        var corrupted = bytes; corrupted[corrupted.count - 5] ^= 1
        precondition(ReaderPhononCheckpoint.decode(corrupted, identity: identity, cursor: 100) == nil)
        precondition(ReaderPhononCheckpoint(identity: identity, start: 100, end: 341, frame: 3, data: wav) == nil)
        precondition(ReaderPhononCheckpoint(identity: identity, start: 100, end: 110, frame: 5, data: wav) == nil)
        var playback = ReaderPlaybackWatchdog()
        playback.begin(frame: 0, total: 240_000, now: 0)
        playback.started(now: 0)
        precondition(playback.sample(24_000, now: 1000))
        precondition(playback.poll(now: 9000) == .releaseForRetry)
        precondition(playback.poll(now: 10000) == .restart(24_000))
        playback.started(now: 10000)
        precondition(playback.poll(now: 18000) == .releaseForRetry)
        precondition(playback.poll(now: 20000) == .restart(24_000))
        playback.started(now: 20000)
        precondition(playback.poll(now: 28000) == .giveUp)
        var synth = ReaderSynthesisWatchdog()
        precondition(synth.begin(now: 0))
        precondition(synth.poll(now: 60_000) == .cancel)
        precondition(synth.poll(now: 70_000) == .blocked)
        precondition(!synth.begin(now: 70_001))
        precondition(synth.finish(now: 70_002) == .timedOut)
        precondition(synth.begin(now: 70_003))
        print("Reader Phonon checkpoint/watchdog checks passed")
    }
}
