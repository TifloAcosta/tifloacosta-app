import Foundation
import AVFoundation
import Combine
import MediaPlayer
import UIKit

/// The remote command center is shared by every audio section in the app.
/// A command must only act on the player that currently owns playback.
@MainActor
enum NativeRemotePlaybackOwner {
    enum Destination: Hashable { case reader, music, radio, audius, appleMusic, jamendo, podcast, cinema, youtube }
    private(set) static var current: Destination?
    // Keep each media engine independent while arbitrating a single active
    // audible source. The weak-capturing callbacks belong to view-owned players.
    private static var interruptionHandlers: [Destination: () -> Void] = [:]

    static func onInterrupted(_ destination: Destination, perform: @escaping () -> Void) {
        interruptionHandlers[destination] = perform
    }

    static func claim(_ destination: Destination) {
        switch destination {
        case .reader, .radio, .podcast, .cinema, .youtube:
            NativeMixedMusicQueue.shared.cancelPendingForIndependentMedia()
        case .music, .audius, .appleMusic, .jamendo:
            break
        }
        if let previous = current, previous != destination {
            switch previous {
            case .reader: NativeReaderPlaybackBridge.pauseActiveReader?()
            case .music: NativeMusicPlayer.shared.pauseForReader()
            case .radio: NativeRadioPlayer.shared.pauseForOtherAudio()
            case .audius: NativeAudiusPlayer.shared.pauseForOtherAudio()
            case .appleMusic: NativeAppleMusicPlayer.shared.pauseForOtherAudio()
            case .jamendo: NativeJamendoPlayer.shared.pauseForOtherAudio()
            case .podcast, .cinema, .youtube: interruptionHandlers[previous]?()
            }
        }
        current = destination
        let remote = MPRemoteCommandCenter.shared()
        remote.nextTrackCommand.isEnabled = destination == .music
        remote.previousTrackCommand.isEnabled = destination == .music
    }

    static func release(_ destination: Destination) {
        guard current == destination else { return }
        current = nil
        MPRemoteCommandCenter.shared().nextTrackCommand.isEnabled = false
        MPRemoteCommandCenter.shared().previousTrackCommand.isEnabled = false
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }
}

@MainActor
enum NativeReaderPlaybackBridge {
    static var pauseActiveReader: (() -> Void)?
}

private struct MusicAudioSnapshot: Codable {
    let name: String
    let gains: [Float]
}

/// Motor de Mi Música; no comparte sesión ni preferencias con la lectura TTS.
@MainActor
final class NativeMusicPlayer: ObservableObject {
    static let shared = NativeMusicPlayer()
    var onPlaybackFinished: (() -> Void)?
    var onTrackStarted: ((URL) -> Void)?
    @Published private(set) var currentName = ""
    @Published private(set) var isPlaying = false
    @Published private(set) var position: TimeInterval = 0
    @Published private(set) var duration: TimeInterval = 0
    @Published var error: String?
    @Published private(set) var repeatMode = UserDefaults.standard.string(forKey: "mi-musica-repeat") ?? "off"
    @Published private(set) var shuffleEnabled = UserDefaults.standard.bool(forKey: "mi-musica-shuffle")
    @Published private(set) var sleepRemaining = 0

    static let frequencies: [Float] = [80, 250, 1000, 4000, 12000]
    static let presets: [(name: String, gains: [Float])] = [
        ("Normal", [0, 0, 0, 0, 0]),
        ("Rock", [4, 2, -1, 3, 2]),
        ("Pop", [2, 1, 0, 2, 2]),
        ("Clásica", [0, 0, 0, 1, 2]),
        ("Jazz", [2, 1, 0, 1, 1]),
        ("Claridad vocal", [-2, -1, 1, 3, 2]),
        ("Graves", [5, 3, 0, -1, -1])
    ]
    @Published private(set) var selectedPreset = UserDefaults.standard.string(forKey: "mi-musica-eq-preset") ?? "Normal"
    @Published private(set) var gains: [Float] = [0, 0, 0, 0, 0]
    @Published private(set) var currentHasOverride = false

    private struct SavedTrack: Codable {
        let name: String
        let fileName: String
        let albumKey: String?
    }

    private struct SavedPlayback: Codable {
        let queue: [SavedTrack]
        let originalQueue: [SavedTrack]
        let index: Int
        let seconds: TimeInterval
        let playlistID: UUID?
        var collection: String? = nil
        var shuffle: Bool? = nil
        var repeatMode: String? = nil
    }

    private static let playbackKey = "mi-musica-local-playback-position"
    private static var localDirectory: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("MiMusica", isDirectory: true)
    }

    private let engine = AVAudioEngine()
    private let node = AVAudioPlayerNode()
    private let equalizer = AVAudioUnitEQ(numberOfBands: 5)
    private var file: AVAudioFile?
    private var queue: [(name: String, url: URL)] = []
    private var originalQueue: [(name: String, url: URL)] = []

    /// Position in the actual shuffled or ordered queue, not listening history.
    var queueProgress: (index: Int, total: Int)? {
        guard !currentName.isEmpty, queue.indices.contains(index) else { return nil }
        return (index + 1, queue.count)
    }
    private var currentPlaylistID: UUID?
    private var currentCollection = "library"
    private var lastCheckpoint: TimeInterval = -1
    private var mixedPlayback = false
    private var albumKeysByURL: [URL: String] = [:]
    private var index = -1
    private var timer: Timer?
    private var sleepUntil: Date?
    private var startFrame: AVAudioFramePosition = 0
    private var generation = 0
    private var remoteCommandTokens: [Any] = []

    private func updateNowPlaying() {
        guard NativeRemotePlaybackOwner.current == .music, !currentName.isEmpty else { return }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = [
            MPMediaItemPropertyTitle: currentName,
            MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: position,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? 1.0 : 0.0
        ]
    }

    private func registerRemoteCommands() {
        guard remoteCommandTokens.isEmpty else { return }
        let remoteCommandCenter = MPRemoteCommandCenter.shared()
        UIApplication.shared.beginReceivingRemoteControlEvents()
        remoteCommandCenter.playCommand.isEnabled = true
        remoteCommandCenter.pauseCommand.isEnabled = true
        remoteCommandCenter.togglePlayPauseCommand.isEnabled = true
        let play = remoteCommandCenter.playCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                guard NativeRemotePlaybackOwner.current == .music, let self,
                      !self.isPlaying else { return }
                self.toggle()
            }
            return .success
        }
        let pause = remoteCommandCenter.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                guard NativeRemotePlaybackOwner.current == .music, let self,
                      self.isPlaying else { return }
                self.toggle()
            }
            return .success
        }
        let toggle = remoteCommandCenter.togglePlayPauseCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                guard NativeRemotePlaybackOwner.current == .music else { return }
                self?.toggle()
            }
            return .success
        }
        let next = remoteCommandCenter.nextTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                guard NativeRemotePlaybackOwner.current == .music else { return }
                self?.next()
            }
            return .success
        }
        let previous = remoteCommandCenter.previousTrackCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                guard NativeRemotePlaybackOwner.current == .music else { return }
                self?.previous()
            }
            return .success
        }
        remoteCommandTokens = [play, pause, toggle, next, previous]
    }

    private func unregisterRemoteCommands() {
        guard remoteCommandTokens.count == 5 else { return }
        let remoteCommandCenter = MPRemoteCommandCenter.shared()
        remoteCommandCenter.playCommand.removeTarget(remoteCommandTokens[0])
        remoteCommandCenter.pauseCommand.removeTarget(remoteCommandTokens[1])
        remoteCommandCenter.togglePlayPauseCommand.removeTarget(remoteCommandTokens[2])
        remoteCommandCenter.nextTrackCommand.removeTarget(remoteCommandTokens[3])
        remoteCommandCenter.previousTrackCommand.removeTarget(remoteCommandTokens[4])
        remoteCommandTokens = []
    }

    func pauseForReader() {
        if isPlaying { toggle() }
    }

    init() {
        engine.attach(node)
        engine.attach(equalizer)
        for (index, band) in equalizer.bands.enumerated() {
            band.filterType = .parametric
            band.frequency = Self.frequencies[index]
            band.bandwidth = 1
            band.bypass = false
        }
        if selectedPreset == "Personalizado",
           let saved = UserDefaults.standard.array(forKey: "mi-musica-eq-bands") as? [Double],
           saved.count == 5 {
            gains = saved.map { Float($0).clamped(to: -12...12) }
        } else {
            gains = Self.presets.first(where: { $0.name == selectedPreset })?.gains ?? [0, 0, 0, 0, 0]
        }
        applyEqualizer()
        restorePlayback()
    }

    private func restorePlayback() {
        restoreSavedPlayback(key: Self.playbackKey, allowed: nil, autoplay: false)
    }

    private static func collectionKey(_ collection: String) -> String { playbackKey + "." + collection }

    func savedCollectionTitle(_ collection: String, allowed: Set<String>) -> String? {
        guard let data = UserDefaults.standard.data(forKey: Self.collectionKey(collection)),
              let saved = try? JSONDecoder().decode(SavedPlayback.self, from: data),
              saved.queue.indices.contains(saved.index), allowed.contains(saved.queue[saved.index].fileName) else { return nil }
        return saved.queue[saved.index].name
    }

    func resumeCollection(_ collection: String, allowed: Set<String>) {
        guard savedCollectionTitle(collection, allowed: allowed) != nil else { return }
        checkpoint()
        guard NativeMixedMusicQueue.shared.preparePlaybackRequest(nil) != nil else { return }
        restoreSavedPlayback(key: Self.collectionKey(collection), allowed: allowed, autoplay: true)
    }

    private func restoreSavedPlayback(key: String, allowed: Set<String>?, autoplay: Bool) {
        guard let data = UserDefaults.standard.data(forKey: key),
              let saved = try? JSONDecoder().decode(SavedPlayback.self, from: data),
              saved.queue.indices.contains(saved.index),
              saved.seconds.isFinite, saved.seconds >= 0 else { return }
        let directory = Self.localDirectory
        func availableTrack(_ track: SavedTrack) -> (name: String, url: URL)? {
            let url = directory.appendingPathComponent(track.fileName)
            guard allowed?.contains(track.fileName) != false,
                  url.standardizedFileURL.deletingLastPathComponent().path == directory.standardizedFileURL.path,
                  FileManager.default.fileExists(atPath: url.path) else { return nil }
            if let albumKey = track.albumKey { albumKeysByURL[url] = albumKey }
            return (track.name, url)
        }
        let validTracks = saved.queue.enumerated().compactMap { offset, track in
            availableTrack(track).map { (offset, $0) }
        }
        guard let restoredIndex = validTracks.firstIndex(where: { $0.0 == saved.index }) else {
            UserDefaults.standard.removeObject(forKey: key)
            return
        }
        queue = validTracks.map { $0.1 }
        originalQueue = saved.originalQueue.compactMap(availableTrack)
        if originalQueue.isEmpty { originalQueue = queue }
        currentPlaylistID = saved.playlistID
        currentCollection = saved.collection ?? "library"
        mixedPlayback = false
        if let shuffle = saved.shuffle { shuffleEnabled = shuffle }
        if let mode = saved.repeatMode { repeatMode = mode }
        index = restoredIndex
        startCurrent(at: saved.seconds, autoplay: autoplay)
    }

    private func savePlayback() {
        guard !currentName.isEmpty, queue.indices.contains(index), position.isFinite, position >= 0 else { return }
        if mixedPlayback { NativeMixedMusicQueue.shared.checkpointLocalPosition(); return }
        let localPath = Self.localDirectory.standardizedFileURL.path
        guard queue.allSatisfy({ $0.url.standardizedFileURL.deletingLastPathComponent().path == localPath }) else { return }
        let savedQueue = queue.map {
            SavedTrack(name: $0.name, fileName: $0.url.lastPathComponent, albumKey: albumKeysByURL[$0.url])
        }
        let original = originalQueue.map {
            SavedTrack(name: $0.name, fileName: $0.url.lastPathComponent, albumKey: albumKeysByURL[$0.url])
        }
        let snapshot = SavedPlayback(queue: savedQueue, originalQueue: original,
                                     index: index, seconds: position, playlistID: currentPlaylistID,
                                     collection: currentCollection, shuffle: shuffleEnabled, repeatMode: repeatMode)
        if let data = try? JSONEncoder().encode(snapshot) {
            UserDefaults.standard.set(data, forKey: Self.playbackKey)
            UserDefaults.standard.set(data, forKey: Self.collectionKey(currentCollection))
        }
    }

    func selectPreset(_ name: String) {
        guard let preset = Self.presets.first(where: { $0.name == name }) else { return }
        selectedPreset = preset.name
        gains = preset.gains
        applyEqualizer()
    }

    func adjustBand(_ index: Int, by amount: Float) {
        guard gains.indices.contains(index) else { return }
        gains[index] = (gains[index] + amount).clamped(to: -12...12)
        selectedPreset = "Personalizado"
        applyEqualizer()
    }

    func saveAsGeneral() {
        UserDefaults.standard.set(selectedPreset, forKey: "mi-musica-eq-preset")
        UserDefaults.standard.set(gains.map(Double.init), forKey: "mi-musica-eq-bands")
    }

    func exportProfiles() -> [String: String] {
        let prefixes = ["mi-musica-eq-song-", "mi-musica-eq-playlist-", "mi-musica-eq-album-"]
        var result: [String: String] = [:]
        for (key, value) in UserDefaults.standard.dictionaryRepresentation() {
            guard prefixes.contains(where: { key.hasPrefix($0) }), let data = value as? Data,
                  data.count <= 4_096 else { continue }
            result[key] = data.base64EncodedString()
        }
        let generalName = UserDefaults.standard.string(forKey: "mi-musica-eq-preset") ?? "Normal"
        let generalGains: [Float]
        if let saved = UserDefaults.standard.array(forKey: "mi-musica-eq-bands") as? [Double], saved.count == 5 {
            generalGains = saved.map { Float($0) }
        } else {
            generalGains = Self.presets.first(where: { $0.name == generalName })?.gains ?? [0, 0, 0, 0, 0]
        }
        let general = MusicAudioSnapshot(name: generalName, gains: generalGains)
        if let data = try? JSONEncoder().encode(general) { result["mi-musica-eq-general"] = data.base64EncodedString() }
        return result
    }


    /// Resolve portable song keys to the live file names and validate the
    /// entire profile before staging. Keep current profiles on conflicts.
    func prepareGlobalBackupProfiles(_ profiles: [String: String], songNames: [String: String],
                                     playlistIDs: Set<UUID>, albumKeys: Set<String>,
                                     recovery: NativeBackupRecoveryBuilder?) throws
        -> (omitted: [String], apply: () throws -> Void, rollback: () throws -> Void) {
        let defaults = UserDefaults.standard
        var updates: [String: Any] = [:]
        var omitted = [String]()
        let songPrefix = "mi-musica-eq-song-", listPrefix = "mi-musica-eq-playlist-"
        let albumPrefix = "mi-musica-eq-album-"
        for (key, encoded) in profiles.sorted(by: { $0.key < $1.key }) {
            guard key.count < 250, encoded.count <= 6_000,
                  let data = Data(base64Encoded: encoded),
                  let profile = try? JSONDecoder().decode(MusicAudioSnapshot.self, from: data),
                  profile.gains.count == 5,
                  profile.gains.allSatisfy({ $0.isFinite && (-12...12).contains($0) }),
                  profile.name.count <= 60 else { omitted.append(key); continue }
            if key == "mi-musica-eq-general" {
                guard profile.name == "Personalizado" || Self.presets.contains(where: { $0.name == profile.name })
                else { omitted.append(key); continue }
                if defaults.object(forKey: "mi-musica-eq-preset") == nil &&
                   defaults.object(forKey: "mi-musica-eq-bands") == nil {
                    updates["mi-musica-eq-preset"] = profile.name
                    updates["mi-musica-eq-bands"] = profile.gains.map(Double.init)
                } else {
                    recovery?.recordPreserved(section: "music", kind: "equalizer", identifiers: [key])
                }
                continue
            }
            let target: String
            if key.hasPrefix(songPrefix), let name = songNames[String(key.dropFirst(songPrefix.count))] {
                target = songPrefix + name
            } else if key.hasPrefix(listPrefix), let id = UUID(uuidString: String(key.dropFirst(listPrefix.count))),
                      playlistIDs.contains(id) {
                target = listPrefix + id.uuidString
            } else if key.hasPrefix(albumPrefix), albumKeys.contains(String(key.dropFirst(albumPrefix.count))) {
                target = key
            } else { omitted.append(key); continue }
            guard NativeBackupRecoveryPayload.allowedKey(target) else { omitted.append(key); continue }
            if defaults.object(forKey: target) == nil {
                if updates[target] != nil { omitted.append(key); continue }
                updates[target] = data
            } else {
                recovery?.recordPreserved(section: "music", kind: "equalizer", identifiers: [target])
            }
        }
        let before = NativeBackupDefaultsBeforeState(defaults: defaults, keys: Array(updates.keys), recovery: recovery)
        let oldPreset = selectedPreset, oldGains = gains, oldOverride = currentHasOverride
        let staged = updates
        return (omitted.sorted(), {
            for (key, value) in staged { defaults.set(value, forKey: key) }
            if self.queue.indices.contains(self.index) {
                self.loadProfile(for: self.queue[self.index].url)
            } else if let name = staged["mi-musica-eq-preset"] as? String,
                      let values = staged["mi-musica-eq-bands"] as? [Double] {
                self.selectedPreset = name
                self.gains = values.map(Float.init)
                self.applyEqualizer()
            }
        }, {
            before.restore()
            self.selectedPreset = oldPreset
            self.gains = oldGains
            self.currentHasOverride = oldOverride
            self.applyEqualizer()
        })
    }

    func restoreProfiles(_ profiles: [String: String]) {
        let prefixes = ["mi-musica-eq-song-", "mi-musica-eq-playlist-", "mi-musica-eq-album-"]
        for (key, encoded) in profiles.prefix(5_000) {
            guard (key == "mi-musica-eq-general" || prefixes.contains(where: { key.hasPrefix($0) })),
                  key.count < 250, encoded.count <= 6_000,
                  let data = Data(base64Encoded: encoded),
                  let saved = try? JSONDecoder().decode(MusicAudioSnapshot.self, from: data),
                  saved.gains.count == 5, saved.gains.allSatisfy({ $0.isFinite && (-12...12).contains($0) }),
                  saved.name.count <= 60 else { continue }
            if key == "mi-musica-eq-general" {
                UserDefaults.standard.set(saved.name, forKey: "mi-musica-eq-preset")
                UserDefaults.standard.set(saved.gains.map(Double.init), forKey: "mi-musica-eq-bands")
                selectedPreset = saved.name
                gains = saved.gains
                applyEqualizer()
            } else {
                UserDefaults.standard.set(data, forKey: key)
            }
        }
        if queue.indices.contains(index) { loadProfile(for: queue[index].url) }
    }

    private func overrideKey(_ url: URL) -> String { "mi-musica-eq-song-" + url.lastPathComponent }

    private func playlistOverrideKey(_ playlistID: UUID) -> String {
        "mi-musica-eq-playlist-" + playlistID.uuidString
    }

    private func albumOverrideKey(_ albumKey: String) -> String { "mi-musica-eq-album-" + albumKey }

    func hasAlbumOverride(_ albumKey: String) -> Bool {
        UserDefaults.standard.data(forKey: albumOverrideKey(albumKey)) != nil
    }

    func saveForAlbum(_ albumKey: String) {
        let snapshot = MusicAudioSnapshot(name: selectedPreset, gains: gains)
        guard let data = try? JSONEncoder().encode(snapshot) else { return }
        UserDefaults.standard.set(data, forKey: albumOverrideKey(albumKey))
    }

    func removeAlbumOverride(_ albumKey: String) {
        UserDefaults.standard.removeObject(forKey: albumOverrideKey(albumKey))
        if queue.indices.contains(index), albumKeysByURL[queue[index].url] == albumKey {
            loadProfile(for: queue[index].url)
        }
    }

    func hasPlaylistOverride(_ playlistID: UUID) -> Bool {
        UserDefaults.standard.data(forKey: playlistOverrideKey(playlistID)) != nil
    }

    func saveForPlaylist(_ playlistID: UUID) {
        let snapshot = MusicAudioSnapshot(name: selectedPreset, gains: gains)
        guard let data = try? JSONEncoder().encode(snapshot) else { return }
        UserDefaults.standard.set(data, forKey: playlistOverrideKey(playlistID))
    }

    func removePlaylistOverride(_ playlistID: UUID) {
        UserDefaults.standard.removeObject(forKey: playlistOverrideKey(playlistID))
        if currentPlaylistID == playlistID, queue.indices.contains(index) {
            loadProfile(for: queue[index].url)
        }
    }

    func saveForCurrent() {
        guard queue.indices.contains(index) else { return }
        let snapshot = MusicAudioSnapshot(name: selectedPreset, gains: gains)
        guard let data = try? JSONEncoder().encode(snapshot) else { return }
        UserDefaults.standard.set(data, forKey: overrideKey(queue[index].url))
        currentHasOverride = true
    }

    func removeCurrentOverride() {
        guard queue.indices.contains(index) else { return }
        UserDefaults.standard.removeObject(forKey: overrideKey(queue[index].url))
        loadProfile(for: queue[index].url)
    }

    private func loadProfile(for url: URL) {
        let saved = UserDefaults.standard.data(forKey: overrideKey(url))
            .flatMap { try? JSONDecoder().decode(MusicAudioSnapshot.self, from: $0) }
        let playlistSaved = currentPlaylistID.flatMap { UserDefaults.standard.data(forKey: playlistOverrideKey($0)) }
            .flatMap { try? JSONDecoder().decode(MusicAudioSnapshot.self, from: $0) }
        let albumSaved = albumKeysByURL[url].flatMap { UserDefaults.standard.data(forKey: albumOverrideKey($0)) }
            .flatMap { try? JSONDecoder().decode(MusicAudioSnapshot.self, from: $0) }
        currentHasOverride = saved != nil
        if let saved, saved.gains.count == 5 {
            selectedPreset = saved.name
            gains = saved.gains.map { $0.clamped(to: -12...12) }
        } else if let playlistSaved, playlistSaved.gains.count == 5 {
            selectedPreset = playlistSaved.name
            gains = playlistSaved.gains.map { $0.clamped(to: -12...12) }
        } else if let albumSaved, albumSaved.gains.count == 5 {
            selectedPreset = albumSaved.name
            gains = albumSaved.gains.map { $0.clamped(to: -12...12) }
        } else {
            selectedPreset = UserDefaults.standard.string(forKey: "mi-musica-eq-preset") ?? "Normal"
            if selectedPreset == "Personalizado",
               let custom = UserDefaults.standard.array(forKey: "mi-musica-eq-bands") as? [Double], custom.count == 5 {
                gains = custom.map { Float($0).clamped(to: -12...12) }
            } else {
                gains = Self.presets.first(where: { $0.name == selectedPreset })?.gains ?? [0, 0, 0, 0, 0]
            }
        }
        applyEqualizer()
    }

    private func applyEqualizer() {
        for (index, band) in equalizer.bands.enumerated() { band.gain = gains[index] }
        // Atenuación preventiva al reforzar frecuencias: limita el riesgo de saturación.
        equalizer.globalGain = gains.contains(where: { $0 > 0 }) ? -6 : 0
    }

    // The existing AVAudioFile retains its open descriptor; subsequent tracks
    // and repeat operations must use the new path after the library commits it.
    func relocateLocalFile(from old: URL, to new: URL, name: String) {
        let current = queue.indices.contains(index) && queue[index].url == old
        queue = queue.map { $0.url == old ? (name: name, url: new) : $0 }
        originalQueue = originalQueue.map { $0.url == old ? (name: name, url: new) : $0 }
        if let album = albumKeysByURL.removeValue(forKey: old) { albumKeysByURL[new] = album }
        if current {
            currentName = name
            updateNowPlaying()
        }
    }

    func hasQueuedLocalFile(_ url: URL) -> Bool {
        queue.contains { $0.url == url } || originalQueue.contains { $0.url == url }
    }

    func play(name: String, url: URL, queue: [(name: String, url: URL)], playlistID: UUID? = nil,
              albumKeysByURL: [URL: String] = [:], queueRequest: Int? = nil,
              collection: String = "library", resumeSeconds: TimeInterval = 0) {
        checkpoint()
        guard NativeMixedMusicQueue.shared.preparePlaybackRequest(queueRequest) != nil else { return }
        mixedPlayback = queueRequest != nil
        currentCollection = collection
        currentPlaylistID = playlistID
        self.albumKeysByURL = albumKeysByURL
        originalQueue = queue
        self.queue = shuffleEnabled ? queue.filter { $0.url == url } + queue.filter { $0.url != url }.shuffled() : queue
        guard let position = self.queue.firstIndex(where: { $0.url == url }) else { return }
        index = position
        startCurrent(at: resumeSeconds)
    }

    private func startCurrent(at seconds: TimeInterval = 0, autoplay: Bool = true) {
        guard queue.indices.contains(index) else { stop(); return }
        do {
            let item = queue[index]
            loadProfile(for: item.url)
            generation += 1
            node.stop()
            let audioFile = try AVAudioFile(forReading: item.url)
            file = audioFile
            engine.disconnectNodeOutput(node)
            engine.disconnectNodeOutput(equalizer)
            engine.connect(node, to: equalizer, format: audioFile.processingFormat)
            engine.connect(equalizer, to: engine.mainMixerNode, format: audioFile.processingFormat)
            let sampleRate = audioFile.processingFormat.sampleRate
            duration = Double(audioFile.length) / sampleRate
            position = min(seconds, max(0, duration - 1 / sampleRate))
            startFrame = AVAudioFramePosition(position * sampleRate)
            currentName = item.name
            try schedule(from: startFrame)
            guard autoplay else { return }
            NativeJamendoPlayer.shared.pauseForOtherAudio()
            NativeRadioPlayer.shared.pauseForOtherAudio()
            NativeAppleMusicPlayer.shared.pauseForOtherAudio()
            NativeAudiusPlayer.shared.pauseForOtherAudio()
            NativeReaderPlaybackBridge.pauseActiveReader?()
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
            try AVAudioSession.sharedInstance().setActive(true)
            if !engine.isRunning { try engine.start() }
            node.play()
            isPlaying = true
            onTrackStarted?(item.url)
            NativeRemotePlaybackOwner.claim(.music)
            registerRemoteCommands()
            updateNowPlaying()
            startTimer()
            lastCheckpoint = position
            savePlayback()
        } catch {
            self.error = MusicLocalized.format("No se pudo reproducir la canción: %@", error.localizedDescription)
            stop()
        }
    }

    private func schedule(from frame: AVAudioFramePosition) throws {
        guard let file else { return }
        let remaining = file.length - frame
        guard remaining > 0 else { return }
        let count = AVAudioFrameCount(min(remaining, AVAudioFramePosition(UInt32.max)))
        let thisGeneration = generation
        node.scheduleSegment(file, startingFrame: frame, frameCount: count, at: nil,
                             completionCallbackType: .dataPlayedBack) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.generation == thisGeneration, self.isPlaying,
                      NativeRemotePlaybackOwner.current == .music else { return }
                if let finished = self.onPlaybackFinished { finished() }
                else if self.repeatMode == "one" { self.startCurrent() }
                else { self.next() }
            }
        }
    }

    private func startTimer() {
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            Task { @MainActor in
                guard let self else { return }
                if let audioFile = self.file, let render = self.node.lastRenderTime,
                   let played = self.node.playerTime(forNodeTime: render) {
                    self.position = min(self.duration, Double(self.startFrame) / audioFile.processingFormat.sampleRate + Double(played.sampleTime) / played.sampleRate)
                    self.updateNowPlaying()
                    if abs(self.position - self.lastCheckpoint) >= 5 {
                        self.lastCheckpoint = self.position
                        self.savePlayback()
                    }
                }
                if let until = self.sleepUntil {
                    self.sleepRemaining = max(0, Int(ceil(until.timeIntervalSinceNow)))
                    if self.sleepRemaining == 0 { self.cancelSleep(); self.stop() }
                }
            }
        }
    }

    private func checkpoint() {
        guard !currentName.isEmpty, file != nil else { return }
        if isPlaying, let audioFile = file, let render = node.lastRenderTime,
           let played = node.playerTime(forNodeTime: render) {
            position = min(duration, Double(startFrame) / audioFile.processingFormat.sampleRate + Double(played.sampleTime) / played.sampleRate)
        }
        savePlayback()
    }

    func toggle() {
        guard file != nil else { return }
        if isPlaying {
            if let audioFile = file, let render = node.lastRenderTime,
               let played = node.playerTime(forNodeTime: render) {
                position = min(duration, Double(startFrame) / audioFile.processingFormat.sampleRate +
                    Double(played.sampleTime) / played.sampleRate)
            }
            node.pause()
            savePlayback()
        } else {
            do {
                try AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
                try AVAudioSession.sharedInstance().setActive(true)
                if !engine.isRunning { try engine.start() }
            } catch {
                self.error = MusicLocalized.format("No se pudo reproducir la canción: %@", error.localizedDescription)
                return
            }
            startTimer()
            NativeJamendoPlayer.shared.pauseForOtherAudio()
            NativeRadioPlayer.shared.pauseForOtherAudio()
            NativeAppleMusicPlayer.shared.pauseForOtherAudio()
            NativeAudiusPlayer.shared.pauseForOtherAudio()
            NativeReaderPlaybackBridge.pauseActiveReader?()
            NativeRemotePlaybackOwner.claim(.music)
            registerRemoteCommands()
            node.play()
        }
        isPlaying.toggle()
        updateNowPlaying()
    }

    func next() {
        index += 1
        if index >= queue.count && repeatMode == "all" { index = 0 }
        startCurrent()
    }

    func previous() { index = max(0, index - 1); startCurrent() }

    func skip(seconds: TimeInterval) {
        guard let file, file.length > 0, duration > 0, seconds.isFinite else { return }
        let wasPlaying = isPlaying
        let target = min(max(position + seconds, 0), duration)
        generation += 1
        node.stop()
        startFrame = min(file.length - 1, AVAudioFramePosition(target * file.processingFormat.sampleRate))
        do {
            try schedule(from: startFrame)
            // Seeking a paused song must not start playback or interrupt a
            // podcast, cinema, radio or reader that has since taken control.
            if wasPlaying {
                NativeJamendoPlayer.shared.pauseForOtherAudio()
                NativeRadioPlayer.shared.pauseForOtherAudio()
                NativeAppleMusicPlayer.shared.pauseForOtherAudio()
                NativeAudiusPlayer.shared.pauseForOtherAudio()
                NativeReaderPlaybackBridge.pauseActiveReader?()
                NativeRemotePlaybackOwner.claim(.music)
                registerRemoteCommands()
                node.play()
            }
            isPlaying = wasPlaying
            position = target
            if !wasPlaying { savePlayback() }
            updateNowPlaying()
        } catch {
            self.error = error.localizedDescription
        }
    }

    func changeRepeat() {
        repeatMode = repeatMode == "off" ? "all" : repeatMode == "all" ? "one" : "off"
        UserDefaults.standard.set(repeatMode, forKey: "mi-musica-repeat")
    }

    func toggleShuffle() {
        shuffleEnabled.toggle()
        UserDefaults.standard.set(shuffleEnabled, forKey: "mi-musica-shuffle")
        guard queue.indices.contains(index) else { return }
        let current = queue[index]
        if shuffleEnabled {
            var remaining = queue
            remaining.remove(at: index)
            queue = [current] + remaining.shuffled()
            index = 0
        } else {
            // Preserve the occurrence of a repeated track as far as the
            // original ordering permits, rather than dropping repetitions.
            let occurrence = queue.prefix(index).filter { $0.url == current.url }.count
            queue = originalQueue
            let matches = queue.indices.filter { queue[$0].url == current.url }
            index = matches.isEmpty ? 0 : matches[min(occurrence, matches.count - 1)]
        }
    }

    func setSleep(minutes: Int) {
        sleepUntil = Date().addingTimeInterval(TimeInterval(minutes * 60))
        sleepRemaining = minutes * 60
    }

    func cancelSleep() { sleepUntil = nil; sleepRemaining = 0 }

    func stop() {
        checkpoint()
        UserDefaults.standard.removeObject(forKey: Self.playbackKey)
        generation += 1
        node.stop()
        engine.stop()
        file = nil
        timer?.invalidate()
        timer = nil
        currentName = ""
        isPlaying = false
        position = 0
        duration = 0
        cancelSleep()
        unregisterRemoteCommands()
        NativeRemotePlaybackOwner.release(.music)
    }
}

private extension Float {
    func clamped(to range: ClosedRange<Float>) -> Float { min(max(self, range.lowerBound), range.upperBound) }
}
