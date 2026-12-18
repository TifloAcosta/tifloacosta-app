import Foundation
import AVFoundation

private final class ReaderNeuralAudioDelegate: NSObject, AVAudioPlayerDelegate {
    var finished: ((AVAudioPlayer, Bool) -> Void)?
    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) { finished?(player, flag) }
}

// Player lifecycle runs on the main actor. Inference and model leases remain
// with ReaderNeuralInstallController's actor. The only prefetched data is PCM.
@MainActor final class ReaderNeuralNativePlayback {
    private let owner = ReaderNeuralInstallController.shared
    private let delegate = ReaderNeuralAudioDelegate()
    private var generation = UUID()
    private var work: Task<Void, Never>?
    private var closing: Task<Void, Never>?
    private var cleanupToken: UUID?
    private var session: UUID?
    private var queue: ReaderNeuralPlaybackPipeline?
    private var audio: AVAudioPlayer?
    private var activeTicket: ReaderNeuralBuffer.Ticket?
    private var completedWhilePaused = false
    private var paused = false
    private var rate:Float=1
    private var gain:Float=1
    private var pitchRatio:Double=1
    private var pauseLimit:Double=0
    private var fastStart = false
    private var onProgress: ((Int) -> Void)?
    private var onFinish: (() -> Void)?
    private var onError: ((String) -> Void)?
    private var failureMessage: String { MusicLocalized.message("No se pudo completar el fragmento de voz.") }

    init() {
        delegate.finished = { [weak self] player, success in
            Task { @MainActor [weak self] in self?.finished(player, success: success) }
        }
    }

    func start(text: String, book: UUID, speed:Double, onProgress: @escaping (Int) -> Void,
               onFinish: @escaping () -> Void, onError: @escaping (String) -> Void) {
        stop()
        self.onProgress = onProgress; self.onFinish = onFinish; self.onError = onError
        let store = ReaderNeuralPreferenceStore()
        let profile: ReaderNeuralPlaybackProfile
        if case .neural(let choice) = store.effective(book: book) {
            profile = store.effectiveProfile(voice: choice.voice, book: book)
            fastStart = choice.voice.hasPrefix("magpie:")
            pauseLimit = profile.pauseLimit ?? (fastStart ? 0.6 : 0)
        } else { profile = .init(); pauseLimit = 0; fastStart = false }
        paused = false; rate=Float(max(0.6,min(2,profile.rate ?? speed)))
        gain=Float(profile.gain ?? 1)
        pitchRatio=profile.pitchRatio ?? 1
        let token = generation, previousClose = closing
        work = Task { [weak self] in
            guard let self else { return }
            await previousClose?.value
            guard self.generation == token, !Task.isCancelled else { return }
            if let cleanup = self.cleanupToken {
                guard await self.release(cleanup) else { self.fail(); return }
            }
            let opened = await self.owner.startLocal(book: book, use: .reading)
            guard self.generation == token, !Task.isCancelled else {
                switch opened {
                case .started(let id, _), .cleanupRequired(let id): _ = await self.release(id)
                default: break
                }
                return
            }
            self.work = nil
            switch opened {
            case .started(let id, let limit):
                self.session = id
                guard let queue = ReaderNeuralPlaybackPipeline(text: text, limit: limit, firstLimit: self.fastStart ? 48 : nil) else { self.fail(); return }
                self.queue = queue
                if self.paused { queue.pause() }
                self.pump()
            case .cleanupRequired(let id):
                self.cleanupToken = id; self.fail()
            default: self.fail()
            }
        }
    }

    private func release(_ id: UUID) async -> Bool {
        do {
            guard try await owner.closeLocal(id) else { throw CocoaError(.fileReadUnknown) }
            if cleanupToken == id { cleanupToken = nil }
            return true
        } catch { cleanupToken = id; return false }
    }

    private func pump() {
        guard !paused, let queue, let session else { return }
        // Consume a bounded number of whitespace clips per main-actor turn.
        for _ in 0..<4 {
            if audio == nil, let clip = queue.beginPlayback() {
                switch clip {
                case .whitespace(let ticket):
                    guard queue.completed(ticket) else { fail(); return }
                    onProgress?(queue.position)
                case .speech(let ticket, let wav):
                    do {
                        try AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
                        try AVAudioSession.sharedInstance().setActive(true)
                        let player = try AVAudioPlayer(data: ReaderNeuralAudioContract.playbackWave(wav, pitchRatio: pitchRatio))
                        player.delegate = delegate
                        player.enableRate=true;player.rate=ReaderNeuralAudioContract.playerRate(readingRate: Double(rate), pitchRatio: pitchRatio);player.volume=gain
                        activeTicket = ticket; audio = player
                        player.prepareToPlay()
                        guard player.play() else { fail(); return }
                    } catch { fail(); return }
                }
            }
            if queue.finished { let done = onFinish; stop(); done?(); return }
            if work == nil, let request = queue.reserve() {
                if !queue.needsAudio(request) { continue }
                let token = generation
                work = Task { [weak self] in
                    guard let self else { return }
                    do {
                        let original = try await self.owner.renderLocal(session, text: request.text)
                        guard self.generation == token, !Task.isCancelled else { return }
                        let cap = self.pauseLimit
                        // The bounded PCM pass runs off the UI actor; source positions stay unchanged.
                        let data: Data
                        if cap > 0 {
                            data = await Task.detached(priority: .userInitiated) {
                                ReaderNeuralAudioContract.limitQuietPauses(original, seconds: cap)
                            }.value
                        } else { data = original }
                        guard self.generation == token, !Task.isCancelled else { return }
                        self.work = nil
                        guard queue.generated(request.ticket, wav: data) else { self.fail(); return }
                        self.pump()
                    } catch {
                        guard self.generation == token, !Task.isCancelled else { return }
                        self.work = nil; self.fail()
                    }
                }
            }
            // If playing and a request is outstanding, its callback will pump.
            if audio != nil || work != nil { return }
        }
        let token = generation
        Task { @MainActor [weak self] in
            guard let self, self.generation == token else { return }
            self.pump()
        }
    }

    private func finished(_ player: AVAudioPlayer, success: Bool) {
        guard audio === player, let ticket = activeTicket, let queue else { return }
        guard success else { fail(); return }
        if paused { completedWhilePaused = true; return }
        audio = nil; activeTicket = nil
        guard queue.completed(ticket) else { fail(); return }
        onProgress?(queue.position); pump()
    }

    func updateRate(_ value: Double) {
        guard value.isFinite else { return }
        rate = Float(max(0.6,min(2,value)))
        audio?.rate = ReaderNeuralAudioContract.playerRate(readingRate: Double(rate), pitchRatio: pitchRatio)
    }

    func pause() {
        paused = true; queue?.pause(); audio?.pause()
    }
    func resume() {
        paused = false; queue?.resume()
        if completedWhilePaused, let player = audio {
            completedWhilePaused = false; finished(player, success: true); return
        }
        if let audio {
            do {
                try AVAudioSession.sharedInstance().setActive(true)
                guard audio.play() else { fail(); return }
            } catch { fail(); return }
        }
        pump()
    }

    func waitForClose() async { await closing?.value }
    private func fail() { let callback = onError; let message = failureMessage; stop(); callback?(message) }
    func stop() {
        generation = UUID(); paused = true
        let oldWork = work, oldSession = session, previousClose = closing
        oldWork?.cancel(); work = nil; session = nil
        queue?.stop(); queue = nil
        audio?.delegate = nil; audio?.stop(); audio = nil; activeTicket = nil
        completedWhilePaused = false
        onProgress = nil; onFinish = nil; onError = nil
        // Await even a cancelled native render before releasing its package.
        if oldWork != nil || oldSession != nil {
            closing = Task { [self] in
                await previousClose?.value; await oldWork?.value
                if let id = oldSession { _ = await self.release(id) }
            }
        }
    }
}
