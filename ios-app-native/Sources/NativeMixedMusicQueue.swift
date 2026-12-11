import SwiftUI

/// Ordered playlist coordinator. Provider completion signals are connected separately.
@MainActor
final class NativeMixedMusicQueue: ObservableObject {
    static let shared = NativeMixedMusicQueue()

    @Published private(set) var entries: [MusicPlaylistEntry] = []
    @Published private(set) var currentIndex = -1
    @Published var error: String?

    private var localURLs: [UUID: URL] = [:]
    private var albumKeysByURL: [URL: String] = [:]
    private var playlistID: UUID?
    private var playbackGeneration = 0
    private var pendingRemoteTask: Task<Void, Never>?
    private var resumeSeconds: TimeInterval = 0
    private struct SavedList: Codable { let entries: [UUID]; let current: UUID; let seconds: TimeInterval }
    private func savedKey(_ id: UUID) -> String { "mi-musica-mixed-position." + id.uuidString }
    private func saved(_ id: UUID) -> SavedList? {
        UserDefaults.standard.data(forKey: savedKey(id)).flatMap { try? JSONDecoder().decode(SavedList.self, from: $0) }
    }
    func savedTitle(playlistID: UUID, entries: [MusicPlaylistEntry]) -> String? {
        guard let value = saved(playlistID) else { return nil }
        return entries.first(where: { $0.id == value.current })?.title
    }
    private func persistCurrent() {
        guard let playlistID, entries.indices.contains(currentIndex) else { return }
        let entry = entries[currentIndex]
        // Local tracks support exact time; online providers resume at the track boundary.
        let seconds = entry.provider == .local && NativeMusicPlayer.shared.currentName == entry.title ? NativeMusicPlayer.shared.position : 0
        let value = SavedList(entries: entries.map(\.id), current: entry.id, seconds: seconds.isFinite ? max(0, seconds) : 0)
        if let data = try? JSONEncoder().encode(value) { UserDefaults.standard.set(data, forKey: savedKey(playlistID)) }
    }
    func checkpointLocalPosition() { persistCurrent() }
    func resume(entries: [MusicPlaylistEntry], playlistID: UUID, localURLs: [UUID: URL], albumKeysByURL: [URL: String]) {
        guard let value = saved(playlistID) else { return }
        let lookup = Dictionary(entries.map { ($0.id,$0) }, uniquingKeysWith: { first,_ in first })
        let restored = value.entries.compactMap { lookup[$0] }
        guard let index = restored.firstIndex(where: { $0.id == value.current }) else { return }
        play(entries: restored, playlistID: playlistID, localURLs: localURLs, albumKeysByURL: albumKeysByURL, startIndex: index, seconds: value.seconds)
    }

    func play(entries: [MusicPlaylistEntry], playlistID: UUID, localURLs: [UUID: URL],
              albumKeysByURL: [URL: String], startIndex: Int = 0, seconds: TimeInterval = 0) {
        persistCurrent()
        stopPlaying()
        self.entries = entries
        self.playlistID = playlistID
        self.localURLs = localURLs
        self.albumKeysByURL = albumKeysByURL
        currentIndex = startIndex
        resumeSeconds = seconds
        error = nil
        playCurrent()
    }

    func relocateLocalFile(from old: URL, to new: URL) {
        for id in Array(localURLs.keys) where localURLs[id] == old { localURLs[id] = new }
        if let album = albumKeysByURL.removeValue(forKey: old) { albumKeysByURL[new] = album }
    }

    func next() {
        guard !entries.isEmpty else { return }
        stopPlaying()
        resumeSeconds = 0
        currentIndex += 1
        playCurrent()
    }

    func previous() {
        guard !entries.isEmpty else { return }
        stopPlaying()
        resumeSeconds = 0
        currentIndex = max(0, currentIndex - 1)
        playCurrent()
    }

    func stop() {
        persistCurrent()
        stopPlaying()
        resetQueue()
    }

    private func resetQueue() {
        entries = []
        localURLs = [:]
        albumKeysByURL = [:]
        playlistID = nil
        currentIndex = -1
    }

    // Independent playback must not inherit callbacks from an abandoned list.
    func preparePlaybackRequest(_ existing: Int?) -> Int? {
        if let existing { return isCurrentPlaybackRequest(existing) ? existing : nil }
        persistCurrent()
        invalidatePlaybackRequest()
        resetQueue()
        error = nil
        return playbackGeneration
    }

    func isCurrentPlaybackRequest(_ request: Int) -> Bool {
        request == playbackGeneration
    }

    func cancelPendingForIndependentMedia() {
        guard pendingRemoteTask != nil else { return }
        invalidatePlaybackRequest()
        resetQueue()
    }

    private func invalidatePlaybackRequest() {
        playbackGeneration += 1
        pendingRemoteTask?.cancel()
        pendingRemoteTask = nil
        NativeMusicPlayer.shared.onPlaybackFinished = nil
        NativeAppleMusicPlayer.shared.onPlaybackFinished = nil
        NativeAudiusPlayer.shared.onPlaybackFinished = nil
        NativeJamendoPlayer.shared.onPlaybackFinished = nil
    }

    private func stopPlaying() {
        invalidatePlaybackRequest()
        NativeMusicPlayer.shared.stop()
        NativeAppleMusicPlayer.shared.stop()
        NativeAudiusPlayer.shared.stop()
        NativeJamendoPlayer.shared.stop()
    }

    func finishedNaturally(generation: Int) {
        guard generation == playbackGeneration else { return }
        next()
    }

    private func playCurrent() {
        while entries.indices.contains(currentIndex) {
            let entry = entries[currentIndex]
            let generation = playbackGeneration
            let finished: () -> Void = { [weak self] in
                self?.finishedNaturally(generation: generation)
            }
            switch entry.provider {
            case .local:
                guard let id = entry.localId, let url = localURLs[id],
                      FileManager.default.fileExists(atPath: url.path) else {
                    error = MusicLocalized.format("Esta canción ya no está disponible. Se conserva en tu lista.")
                    currentIndex += 1
                    continue
                }
                NativeMusicPlayer.shared.onPlaybackFinished = finished
                NativeMusicPlayer.shared.play(name: entry.title, url: url,
                    queue: [(name: entry.title, url: url)], playlistID: playlistID,
                    albumKeysByURL: albumKeysByURL, queueRequest: generation, resumeSeconds: resumeSeconds)
                guard NativeMusicPlayer.shared.isPlaying else {
                    error = MusicLocalized.message("Esta canción no se pudo reproducir. Se conserva en tu lista.")
                    currentIndex += 1
                    continue
                }
            case .appleMusic:
                guard let remoteID = entry.appleMusicSongId, !remoteID.isEmpty else {
                    currentIndex += 1
                    continue
                }
                NativeAppleMusicPlayer.shared.onPlaybackFinished = finished
                pendingRemoteTask = Task { @MainActor in
                    guard generation == playbackGeneration else { return }
                    defer { if generation == playbackGeneration { pendingRemoteTask = nil } }
                    let played = await NativeAppleMusicPlayer.shared.playSaved(id: remoteID, title: entry.title, queueRequest: generation)
                    if !played && generation == playbackGeneration {
                        error = MusicLocalized.format("Esta canción no se pudo reproducir. Se conserva en tu lista.")
                        next()
                    }
                }
            case .audius:
                guard let remoteID = entry.appleMusicSongId, !remoteID.isEmpty else {
                    currentIndex += 1
                    continue
                }
                NativeAudiusPlayer.shared.onPlaybackFinished = finished
                let played = NativeAudiusPlayer.shared.play(id: remoteID, title: entry.title, queueRequest: generation)
                if !played {
                    error = MusicLocalized.format("Esta canción no se pudo reproducir. Se conserva en tu lista.")
                    currentIndex += 1
                    continue
                }
            case .jamendo:
                guard let remoteID = entry.appleMusicSongId, !remoteID.isEmpty else {
                    currentIndex += 1
                    continue
                }
                NativeJamendoPlayer.shared.onPlaybackFinished = finished
                pendingRemoteTask = Task { @MainActor in
                    guard generation == playbackGeneration else { return }
                    defer { if generation == playbackGeneration { pendingRemoteTask = nil } }
                    let played = await NativeJamendoPlayer.shared.playSaved(id: remoteID, queueRequest: generation)
                    if !played && generation == playbackGeneration {
                        error = MusicLocalized.format("Esta canción no se pudo reproducir. Se conserva en tu lista.")
                        next()
                    }
                }
            }
            resumeSeconds = 0
            persistCurrent()
            return
        }
        stop()
    }
}
