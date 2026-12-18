import CryptoKit
import SwiftUI
import UniformTypeIdentifiers
import ZIPFoundation
import UIKit
import AVFoundation

private struct MusicArchiveSelection: Identifiable {
    let url: URL
    var id: URL { url }
}

private struct MusicArchiveShareSheet: UIViewControllerRepresentable {
    let archiveURL: URL
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [archiveURL], applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

private struct MusicBackupDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.json] }
    var text: String = ""
    init(text: String = "") { self.text = text }
    init(configuration: ReadConfiguration) throws {
        guard let bytes = configuration.file.regularFileContents, let value = String(data: bytes, encoding: .utf8) else {
            throw CocoaError(.fileReadCorruptFile)
        }
        text = value
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: Data(text.utf8))
    }
}

private struct MusicIndexBackup: Codable {
    let format: String
    let version: Int
    let createdAt: String
    let includesAudioFiles: Bool
    let catalog: MusicPortableCatalog
    let folders: [MusicPortableFolder]
    let playlists: [MusicPortablePlaylist]
    let smartFolders: [MusicPortableSmartFolder]
    let audioProfiles: [String: String]
}

private struct MusicPortablePlaylist: Codable {
    let id: String
    let name: String
    let trackIds: [String]
    var orderedEntries: [MusicPlaylistEntry]? = nil
}

struct MusicPlaylistEntry: Codable, Identifiable {
    enum Provider: String, Codable { case local, appleMusic, audius, jamendo }
    let id: UUID
    let provider: Provider
    let localId: UUID?
    // Legacy JSON key also holds the stable remote track ID for Audius/Jamendo.
    let appleMusicSongId: String?
    let title: String
    let artist: String?

    fileprivate static func local(_ file: MusicLocalFile) -> Self {
        Self(id: UUID(), provider: .local, localId: file.id, appleMusicSongId: nil,
             title: file.name, artist: nil)
    }

    static func remote(provider: Provider, id: String, title: String, artist: String) -> Self {
        Self(id: UUID(), provider: provider, localId: nil, appleMusicSongId: id,
             title: title, artist: artist)
    }
}

private struct MusicPortableSmartFolder: Codable {
    let id: String
    let name: String
    let titleContains: String
    var rule: String? = nil
}

private struct MusicPortableCatalog: Codable {
    let version: Int
    let tracks: [String: MusicPortableTrack]
}

private struct MusicPortableTrack: Codable {
    let id: String
    let title: String
    let locations: [MusicPortableLocation]
    var album: String? = nil
    var artist: String? = nil
    var genre: String? = nil
    var importedAt: Date? = nil
    var playCount: Int? = nil
    var hasEditedTrackInformation: Bool? = nil
}

private struct MusicPortableLocation: Codable {
    let provider: String
    let remoteId: String
}

private struct MusicPortableFolder: Codable {
    let id: String
    let name: String
    let trackIds: [String]
}

private struct MusicLocalFile: Identifiable, Codable {
    let id: UUID
    var name: String
    var fileName: String
    var album: String? = nil
    var artist: String? = nil
    var genre: String? = nil
    var importedAt: Date? = nil
    var playCount: Int? = nil
    var hasEditedTrackInformation: Bool? = nil

    var albumKey: String? {
        guard let album = album?.trimmingCharacters(in: .whitespacesAndNewlines), !album.isEmpty else { return nil }
        let stableLocale = Locale(identifier: "en_US_POSIX")
        let title = album.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: stableLocale).lowercased()
        let author = (artist ?? "").folding(options: [.diacriticInsensitive, .caseInsensitive], locale: stableLocale).lowercased()
        return "\(author)|\(title)"
    }
}

private struct MusicVirtualFolder: Identifiable, Codable {
    let id: UUID
    var name: String
    var trackIds: [UUID]
}

private struct MusicPlaylist: Identifiable, Codable {
    let id: UUID
    var name: String
    var trackIds: [UUID]
    var orderedEntries: [MusicPlaylistEntry]? = nil
}

private struct MusicSmartFolder: Identifiable, Codable {
    let id: UUID
    var name: String
    var titleContains: String
    var rule: String? = nil

    var ruleKind: MusicSmartRuleKind { MusicSmartRuleKind(rawValue: rule ?? "title") ?? .title }
}

private enum MusicSmartRuleKind: String, CaseIterable, Identifiable {
    case title, artist, genre, importDate, playCount
    var id: Self { self }
    var label: String {
        switch self {
        case .title: return "Título contiene"
        case .artist: return "Artista contiene"
        case .genre: return "Género contiene"
        case .importDate: return "Importada desde fecha (AAAA-MM-DD)"
        case .playCount: return "Reproducciones como mínimo"
        }
    }
}

private struct MusicAlbumGroup: Identifiable {
    let id: String
    let name: String
}

@MainActor
private final class NativeMusicLibrary: ObservableObject {
    static let shared = NativeMusicLibrary()
    @Published private(set) var files: [MusicLocalFile] = []
    @Published private(set) var folders: [MusicVirtualFolder] = []
    @Published private(set) var playlists: [MusicPlaylist] = []
    @Published private(set) var smartFolders: [MusicSmartFolder] = []
    @Published var error: String?
    @Published private(set) var autoBackupDays = UserDefaults.standard.integer(forKey: "mi-musica-auto-backup-days")
    @Published private(set) var lastAutomaticBackup: Date?
    @Published private(set) var automaticBackupDestinationName = UserDefaults.standard.string(
        forKey: "mi-musica-auto-backup-destination-name") ?? "Carpeta interna de Mi Música"
    private let automaticBackupBookmarkKey = "mi-musica-auto-backup-destination-bookmark"

    private var directory: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("MiMusica", isDirectory: true)
    }

    init() {
        let manifest = directory.appendingPathComponent("library.json")
        if let data = try? Data(contentsOf: manifest),
           let decoded = try? JSONDecoder().decode([MusicLocalFile].self, from: data) {
            files = decoded
        }
        let folderManifest = directory.appendingPathComponent("folders.json")
        if let data = try? Data(contentsOf: folderManifest),
           let decoded = try? JSONDecoder().decode([MusicVirtualFolder].self, from: data) {
            folders = decoded
        }
        if let data = try? Data(contentsOf: directory.appendingPathComponent("playlists.json")),
           let decoded = try? JSONDecoder().decode([MusicPlaylist].self, from: data) { playlists = decoded }
        if let data = try? Data(contentsOf: directory.appendingPathComponent("smart-folders.json")),
           let decoded = try? JSONDecoder().decode([MusicSmartFolder].self, from: data) { smartFolders = decoded }
        lastAutomaticBackup = UserDefaults.standard.object(forKey: "mi-musica-last-auto-backup") as? Date
        NativeMusicPlayer.shared.onTrackStarted = { [weak self] url in self?.recordPlay(for: url) }
        performAutomaticBackupIfDue()
        Task { await refreshMissingAlbumMetadata() }
    }

    func refreshMissingAlbumMetadata() async {
        await refreshAlbumMetadata(for: files.filter { $0.album == nil }.map(\.id))
    }

    private var metadataRefreshes = 0
    var readyForGlobalRestore: Bool { metadataRefreshes == 0 && recognizingTrackIDs.isEmpty }

    private func refreshAlbumMetadata(for ids: [UUID], renameImports: Bool = false) async {
        metadataRefreshes += 1
        defer { metadataRefreshes -= 1 }
        for id in ids {
            guard !Task.isCancelled, let current = files.first(where: { $0.id == id }) else { continue }
            let original = audioURL(for: current)
            let asset = AVURLAsset(url: original)
            let metadata = (try? await asset.load(.commonMetadata)) ?? []
            func value(_ identifier: AVMetadataIdentifier) async -> String? {
                guard let item = AVMetadataItem.metadataItems(from: metadata, filteredByIdentifier: identifier).first,
                      let raw = try? await item.load(.stringValue) else { return nil }
                let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !cleaned.isEmpty, !["unknown", "unknown artist", "unknown title", "untitled", "desconocido",
                    "artista desconocido", "sin título"].contains(cleaned.lowercased()) else { return nil }
                return cleaned
            }
            let album = await value(.commonIdentifierAlbumName)
            let artist = await value(.commonIdentifierArtist)
            let title = await value(.commonIdentifierTitle)
            guard !Task.isCancelled, let index = files.firstIndex(where: { $0.id == id }),
                  audioURL(for: files[index]) == original else { continue }
            var updated = files[index]
            updated.album = updated.album ?? album
            let canRename = renameImports && updated.hasEditedTrackInformation != true
            if updated.hasEditedTrackInformation != true { updated.artist = updated.artist ?? artist }
            if canRename, let title { updated.name = title }
            do {
                try storeTrack(updated, at: index, rename: canRename && title != nil && artist != nil)
            } catch {
                self.error = error.localizedDescription
                continue
            }
        }
    }

    private var recognizingTrackIDs: Set<UUID> = []

    // Recognition reads the local file directly, without starting playback or changing its metadata.
    func recognizeTrack(_ id: UUID) async throws -> NativeShazamRecognition.Match? {
        guard let current = files.first(where: { $0.id == id }) else { return nil }
        guard recognizingTrackIDs.insert(id).inserted else { return nil }
        defer { recognizingTrackIDs.remove(id) }
        let match = try await NativeShazamRecognition.identify(audioURL(for: current))
        try Task.checkCancellation()
        return match
    }

    func updateTrackInformation(_ id: UUID, title: String, artist: String) throws {
        guard let index = files.firstIndex(where: { $0.id == id }) else { return }
        let title = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let artist = artist.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { return }
        var track = files[index]
        track.name = title
        track.artist = artist.isEmpty ? nil : artist
        track.hasEditedTrackInformation = true
        try storeTrack(track, at: index, rename: !artist.isEmpty)
    }

    private func storeTrack(_ update: MusicLocalFile, at index: Int, rename: Bool) throws {
        let previous = files[index]
        let original = audioURL(for: previous)
        var updated = update
        var renamed: URL?
        if rename, let artist = updated.artist {
            renamed = linkImportedAudio(original, title: updated.name, artist: artist)
            if let renamed { updated.fileName = renamed.lastPathComponent }
        }
        files[index] = updated
        do { try saveTracks() }
        catch {
            files[index] = previous
            if let renamed { try? FileManager.default.removeItem(at: renamed) }
            throw error
        }
        if let renamed {
            let defaults = UserDefaults.standard
            let previousProfile = "mi-musica-eq-song-" + original.lastPathComponent
            let newProfile = "mi-musica-eq-song-" + renamed.lastPathComponent
            if let profile = defaults.data(forKey: previousProfile) {
                defaults.set(profile, forKey: newProfile)
                defaults.removeObject(forKey: previousProfile)
            }
            NativeMusicPlayer.shared.relocateLocalFile(from: original, to: renamed, name: updated.name)
            NativeMixedMusicQueue.shared.relocateLocalFile(from: original, to: renamed)
            try? FileManager.default.removeItem(at: original)
        }
    }

    private func linkImportedAudio(_ source: URL, title: String, artist: String) -> URL? {
        let forbidden = CharacterSet.controlCharacters.union(CharacterSet(charactersIn: "/\\:"))
        func component(_ value: String) -> String {
            let safe = value.components(separatedBy: forbidden).joined(separator: " ")
                .trimmingCharacters(in: .whitespacesAndNewlines.union(CharacterSet(charactersIn: ".")))
            var result = ""
            var size = 0
            for character in safe {
                let length = String(character).utf8.count
                guard size + length <= 96 else { break }
                result.append(character)
                size += length
            }
            return result
        }
        let artistPart = component(artist)
        let titlePart = component(title)
        guard !artistPart.isEmpty, !titlePart.isEmpty, !source.pathExtension.isEmpty else { return nil }
        let name = artistPart + " - " + titlePart
        for attempt in 1...1000 {
            let suffix = attempt == 1 ? "" : " (\(attempt))"
            let candidate = directory.appendingPathComponent(name + suffix).appendingPathExtension(source.pathExtension)
            if candidate == source { return nil }
            do {
                try FileManager.default.linkItem(at: source, to: candidate)
                return candidate
            } catch {
                // Hard-link creation is exclusive. Never remove or replace an existing track.
                guard (error as NSError).domain == NSCocoaErrorDomain,
                      (error as NSError).code == CocoaError.fileWriteFileExists.rawValue else { return nil }
            }
        }
        return nil
    }

    func importFiles(_ urls: [URL]) {
        let previousFiles = files
        var copiedDestinations: [URL] = []
        var newlyImported: [UUID] = []
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            for url in urls {
                let allowed = ["mp3", "m4a", "m4b", "aac", "wav", "aif", "aiff", "caf", "flac"]
                guard allowed.contains(url.pathExtension.lowercased()) else { continue }
                let accessed = url.startAccessingSecurityScopedResource()
                defer { if accessed { url.stopAccessingSecurityScopedResource() } }
                let fileName = UUID().uuidString + "." + url.pathExtension.lowercased()
                let target = directory.appendingPathComponent(fileName)
                try FileManager.default.copyItem(at: url, to: target)
                copiedDestinations.append(target)
                let newID = UUID()
                files.append(MusicLocalFile(id: newID, name: url.deletingPathExtension().lastPathComponent,
                                            fileName: fileName, importedAt: Date(), playCount: 0))
                newlyImported.append(newID)
            }
            try save()
            let importedIDs = newlyImported
            Task { await refreshAlbumMetadata(for: importedIDs, renameImports: true) }
        } catch {
            files = previousFiles
            copiedDestinations.forEach { try? FileManager.default.removeItem(at: $0) }
            try? save()
            self.error = MusicLocalized.format("No se pudo importar la música: %@", error.localizedDescription)
        }
    }

    /// A file received from iOS Share has a stable manifest UUID. Use it as
    /// its music library ID so retrying after a crash/cleanup failure never
    /// adds the same received track twice.
    func importSharedFile(_ url: URL, sharingID: UUID) throws {
        if let existing = files.first(where: { $0.id == sharingID }) {
            // A stale index must not make us throw away the only copy in Recibidos.
            guard FileManager.default.fileExists(atPath: audioURL(for: existing).path) else {
                throw CocoaError(.fileNoSuchFile)
            }
            return
        }
        let allowed: Set<String> = [
            "mp3", "m4a", "m4b", "aac", "wav", "aif", "aiff", "caf", "flac"
        ]
        let ext = url.pathExtension.lowercased()
        guard allowed.contains(ext) else { throw CocoaError(.fileReadUnsupportedScheme) }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let targetName = sharingID.uuidString + "." + ext
        let target = directory.appendingPathComponent(targetName)
        let previouslyStored = files
        // If a previous attempt copied audio but never saved the index, retry
        // with the same deterministic destination and no orphan duplicate.
        let wasAlreadyCopied = FileManager.default.fileExists(atPath: target.path)
        if !wasAlreadyCopied { try FileManager.default.copyItem(at: url, to: target) }
        let newTrack = MusicLocalFile(id: sharingID,
            name: url.deletingPathExtension().lastPathComponent,
            fileName: targetName, importedAt: Date(), playCount: 0)
        files.append(newTrack)
        do {
            try save()
        } catch {
            files = previouslyStored
            if !wasAlreadyCopied { try? FileManager.default.removeItem(at: target) }
            throw error
        }
        Task { await refreshAlbumMetadata(for: [sharingID], renameImports: true) }
    }

    func importFolder(_ folder: URL) {
        let accessed = folder.startAccessingSecurityScopedResource()
        defer { if accessed { folder.stopAccessingSecurityScopedResource() } }
        guard let enumerator = FileManager.default.enumerator(at: folder,
            includingPropertiesForKeys: [.isRegularFileKey], options: [.skipsHiddenFiles]) else {
            error = MusicLocalized.format("No se pudo acceder al contenido de la carpeta seleccionada")
            return
        }
        let allowed = Set(["mp3", "m4a", "m4b", "aac", "wav", "aif", "aiff", "caf", "flac"])
        var candidates: [URL] = []
        for case let url as URL in enumerator {
            guard allowed.contains(url.pathExtension.lowercased()),
                  (try? url.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true else { continue }
            candidates.append(url)
            if candidates.count >= 5_000 { break }
        }
        if candidates.isEmpty {
            error = MusicLocalized.format("No se encontraron archivos musicales compatibles en esa carpeta")
        } else {
            importFiles(candidates)
        }
    }

    private func saveTracks() throws {
        let data = try JSONEncoder().encode(files)
        try data.write(to: directory.appendingPathComponent("library.json"), options: .atomic)
    }

    private func save() throws {
        try saveTracks()
        try JSONEncoder().encode(folders).write(to: directory.appendingPathComponent("folders.json"), options: .atomic)
        try JSONEncoder().encode(playlists).write(to: directory.appendingPathComponent("playlists.json"), options: .atomic)
        try JSONEncoder().encode(smartFolders).write(to: directory.appendingPathComponent("smart-folders.json"), options: .atomic)
    }

    func addFolder(_ name: String) {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        folders.append(MusicVirtualFolder(id: UUID(), name: trimmed, trackIds: []))
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func assign(_ trackId: UUID, to folderId: UUID) {
        guard let index = folders.firstIndex(where: { $0.id == folderId }) else { return }
        if !folders[index].trackIds.contains(trackId) { folders[index].trackIds.append(trackId) }
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func addPlaylist(_ name: String) {
        let clean = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        playlists.append(MusicPlaylist(id: UUID(), name: clean, trackIds: []))
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func addToPlaylist(_ trackId: UUID, playlistId: UUID) {
        guard let index = playlists.firstIndex(where: { $0.id == playlistId }) else { return }
        let oldEntries = playlistEntries(playlists[index])
        playlists[index].trackIds.append(trackId)
        if let file = files.first(where: { $0.id == trackId }) {
            playlists[index].orderedEntries = oldEntries + [.local(file)]
        }
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func addRemoteToPlaylist(provider: MusicPlaylistEntry.Provider, songID: String,
                             title: String, artist: String, playlistID: UUID) {
        guard provider != .local, !songID.isEmpty,
              let index = playlists.firstIndex(where: { $0.id == playlistID }) else { return }
        let previous = playlistEntries(playlists[index])
        playlists[index].orderedEntries = previous + [.remote(provider: provider, id: songID,
                                                               title: title, artist: artist)]
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func playlistEntries(_ playlist: MusicPlaylist) -> [MusicPlaylistEntry] {
        playlist.orderedEntries ?? playlist.trackIds.enumerated().compactMap { offset, id in
            guard let file = files.first(where: { $0.id == id }) else { return nil }
            // Stable occurrence identity for legacy local-only lists.
            let bytes = Array(SHA256.hash(data: Data((playlist.id.uuidString + ":" + String(offset) + ":" + id.uuidString).utf8)))
            let occurrence = UUID(uuid: (bytes[0],bytes[1],bytes[2],bytes[3],bytes[4],bytes[5],bytes[6],bytes[7],bytes[8],bytes[9],bytes[10],bytes[11],bytes[12],bytes[13],bytes[14],bytes[15]))
            return MusicPlaylistEntry(id: occurrence, provider: .local, localId: id, appleMusicSongId: nil, title: file.name, artist: file.artist)
        }
    }

    func removePlaylistEntries(playlistID: UUID, entryIDs: Set<UUID>) throws -> Int {
        guard NativeMixedMusicQueue.shared.entries.isEmpty, NativeMusicPlayer.shared.currentName.isEmpty,
              let index = playlists.firstIndex(where: { $0.id == playlistID }) else { throw CocoaError(.fileWriteNoPermission) }
        let old = playlists[index]
        let entries = playlistEntries(old)
        let remaining = entries.filter { !entryIDs.contains($0.id) }
        playlists[index].orderedEntries = remaining
        playlists[index].trackIds = remaining.compactMap(\.localId)
        do { try save(); return entries.count - remaining.count }
        catch { playlists[index] = old; try? save(); throw error }
    }

    func movePlaylistEntry(playlistID: UUID, entryID: UUID, by offset: Int) {
        guard offset == -1 || offset == 1,
              let index = playlists.firstIndex(where: { $0.id == playlistID }) else { return }
        var orderedEntries = playlistEntries(playlists[index])
        guard let position = orderedEntries.firstIndex(where: { $0.id == entryID }),
              orderedEntries.indices.contains(position + offset) else { return }
        let destination = position + offset
        orderedEntries.swapAt(position, destination)
        playlists[index].orderedEntries = orderedEntries
        playlists[index].trackIds = orderedEntries.compactMap(\.localId)
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func updateGenre(_ id: UUID, genre: String) {
        guard let index = files.firstIndex(where: { $0.id == id }) else { return }
        let clean = genre.trimmingCharacters(in: .whitespacesAndNewlines)
        files[index].genre = clean.isEmpty ? nil : clean
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func recordPlay(for url: URL) {
        guard let index = files.firstIndex(where: { audioURL(for: $0) == url }) else { return }
        files[index].playCount = min(Int.max - 1, max(0, min(Int.max - 2, files[index].playCount ?? 0)) + 1)
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func removePlaylist(_ id: UUID) {
        playlists.removeAll { $0.id == id }
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func addSmartFolder(_ name: String, titleContains: String, rule: MusicSmartRuleKind = .title) {
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let keyword = titleContains.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanName.isEmpty, !keyword.isEmpty else { return }
        smartFolders.append(MusicSmartFolder(id: UUID(), name: cleanName, titleContains: keyword,
                                             rule: rule.rawValue))
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func removeSmartFolder(_ id: UUID) {
        smartFolders.removeAll { $0.id == id }
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func matchingTracks(for smart: MusicSmartFolder) -> [MusicLocalFile] {
        let query = smart.titleContains.trimmingCharacters(in: .whitespacesAndNewlines)
        return files.filter { file in
            switch smart.ruleKind {
            case .title: return file.name.localizedStandardContains(query)
            case .artist: return file.artist?.localizedStandardContains(query) == true
            case .genre: return file.genre?.localizedStandardContains(query) == true
            case .playCount:
                guard let minimum = Int(query), minimum >= 0 else { return false }
                return (file.playCount ?? 0) >= minimum
            case .importDate:
                let formatter = DateFormatter()
                formatter.dateFormat = "yyyy-MM-dd"
                formatter.locale = Locale(identifier: "en_US_POSIX")
                formatter.timeZone = TimeZone(secondsFromGMT: 0)
                formatter.isLenient = false
                guard let since = formatter.date(from: query) else { return false }
                let recorded = file.importedAt ?? ((try? FileManager.default.attributesOfItem(atPath: audioURL(for: file).path))?[.creationDate] as? Date)
                return recorded.map { $0 >= since } ?? false
            }
        }
    }

    func removeFolder(_ id: UUID) {
        folders.removeAll { $0.id == id }
        do { try save() } catch { self.error = error.localizedDescription }
    }

    func removeFromLibrary(_ id: UUID) {
        files.removeAll { $0.id == id }
        for index in folders.indices { folders[index].trackIds.removeAll { $0 == id } }
        for index in playlists.indices {
            playlists[index].trackIds.removeAll { $0 == id }
            playlists[index].orderedEntries?.removeAll { $0.localId == id }
        }
        do { try save() } catch { self.error = error.localizedDescription }
    }

    /// Remove references only. The batch is scoped to the confirmed IDs.
    /// Require idle local/mixed playback before altering library references.
    func removeSelected(_ ids: Set<UUID>, folderID: UUID?) throws -> Int {
        guard readyForGlobalRestore else { throw CocoaError(.fileWriteUnknown) }
        let oldFiles = files, oldFolders = folders, oldLists = playlists
        var count = 0
        if let folderID {
            guard let index = folders.firstIndex(where: { $0.id == folderID }) else { return 0 }
            count = folders[index].trackIds.filter { ids.contains($0) }.count
            folders[index].trackIds.removeAll { ids.contains($0) }
        } else {
            guard NativeMusicPlayer.shared.currentName.isEmpty,
                  NativeMixedMusicQueue.shared.entries.isEmpty else { throw CocoaError(.fileWriteNoPermission) }
            count = files.filter { ids.contains($0.id) }.count
            files.removeAll { ids.contains($0.id) }
            for index in folders.indices { folders[index].trackIds.removeAll { ids.contains($0) } }
            for index in playlists.indices {
                playlists[index].trackIds.removeAll { ids.contains($0) }
                playlists[index].orderedEntries?.removeAll { entry in
                    entry.localId.map { ids.contains($0) } ?? false
                }
            }
        }
        do { try save(); return count }
        catch {
            files = oldFiles; folders = oldFolders; playlists = oldLists
            do { try save() } catch { self.error = error.localizedDescription }
            throw error
        }
    }

    struct CopyRemovalResult {
        var removed = 0
        var bytes: Int64 = 0
        var skipped = 0
        var failed = 0
    }

    /// Explicit deletion only of regular files in the private import directory.
    /// Reference removal succeeds first; failed unlink preserves the file.
    func removePrivateCopies(_ ids: Set<UUID>) throws -> CopyRemovalResult {
        guard readyForGlobalRestore, NativeMusicPlayer.shared.currentName.isEmpty,
              NativeMixedMusicQueue.shared.entries.isEmpty else { throw CocoaError(.fileWriteNoPermission) }
        var result = CopyRemovalResult()
        let manager = FileManager.default
        for id in ids {
            guard let file = files.first(where: { $0.id == id }) else { result.skipped += 1; continue }
            let url = audioURL(for: file).standardizedFileURL
            guard url.deletingLastPathComponent() == directory.standardizedFileURL,
                  url.resolvingSymlinksInPath() == directory.resolvingSymlinksInPath().appendingPathComponent(url.lastPathComponent),
                  !files.contains(where: { $0.id != id && audioURL(for: $0).standardizedFileURL == url }),
                  let attributes = try? manager.attributesOfItem(atPath: url.path),
                  attributes[.type] as? FileAttributeType == .typeRegular,
                  let size = (attributes[.size] as? NSNumber)?.int64Value else { result.skipped += 1; continue }
            do {
                guard try removeSelected([id], folderID: nil) == 1 else { result.failed += 1; continue }
                try manager.removeItem(at: url)
                result.removed += 1
                result.bytes += size
            } catch { result.failed += 1 }
        }
        return result
    }

    func audioURL(for file: MusicLocalFile) -> URL {
        directory.appendingPathComponent(file.fileName)
    }

    func exportIndex() -> MusicBackupDocument? {
        do {
            let tracks = Dictionary(uniqueKeysWithValues: files.map { file in
                (file.id.uuidString, MusicPortableTrack(id: file.id.uuidString, title: file.name,
                    locations: [MusicPortableLocation(provider: "ios-local", remoteId: file.fileName)],
                    album: file.album, artist: file.artist, genre: file.genre,
                    importedAt: file.importedAt, playCount: file.playCount))
            })
            let portableFolders = folders.map { folder in
                MusicPortableFolder(id: folder.id.uuidString, name: folder.name,
                    trackIds: folder.trackIds.map { $0.uuidString })
            }
            let backup = MusicIndexBackup(format: "tifloacosta-mi-musica", version: 1,
                createdAt: ISO8601DateFormatter().string(from: Date()), includesAudioFiles: false,
                catalog: MusicPortableCatalog(version: 1, tracks: tracks),
                folders: portableFolders,
                playlists: playlists.map { MusicPortablePlaylist(id: $0.id.uuidString, name: $0.name,
                    trackIds: $0.trackIds.map { $0.uuidString }, orderedEntries: $0.orderedEntries) },
                smartFolders: smartFolders.map { MusicPortableSmartFolder(id: $0.id.uuidString, name: $0.name,
                    titleContains: $0.titleContains, rule: $0.rule) }, audioProfiles: NativeMusicPlayer.shared.exportProfiles())
            let bytes = try JSONEncoder().encode(backup)
            return MusicBackupDocument(text: String(decoding: bytes, as: UTF8.self))
        } catch { self.error = MusicLocalized.format("No se pudo preparar el respaldo: %@", error.localizedDescription); return nil }
    }

    func setAutomaticBackup(days: Int) {
        guard [0, 7, 30].contains(days) else { return }
        autoBackupDays = days
        UserDefaults.standard.set(days, forKey: "mi-musica-auto-backup-days")
        performAutomaticBackupIfDue()
    }

    func chooseAutomaticBackupDestination(_ url: URL) {
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }
        guard accessed else {
            error = MusicLocalized.message("No se obtuvo permiso para guardar copias en la carpeta seleccionada.")
            return
        }
        do {
            let bookmark = try url.bookmarkData(options: [],
                includingResourceValuesForKeys: nil, relativeTo: nil)
            guard let document = exportIndex() else { return }
            try writeAutomaticBackup(document, to: url, custom: true)
            UserDefaults.standard.set(bookmark, forKey: automaticBackupBookmarkKey)
            UserDefaults.standard.set(url.lastPathComponent,
                forKey: "mi-musica-auto-backup-destination-name")
            automaticBackupDestinationName = url.lastPathComponent
            lastAutomaticBackup = Date()
            UserDefaults.standard.set(lastAutomaticBackup, forKey: "mi-musica-last-auto-backup")
            error = nil
        } catch {
            self.error = MusicLocalized.format("No se pudo guardar el destino elegido: %@", error.localizedDescription)
        }
    }

    func resetAutomaticBackupDestination() {
        guard let document = exportIndex() else { return }
        do {
            try writeAutomaticBackup(document, to: directory.appendingPathComponent("Respaldos", isDirectory: true), custom: false)
            UserDefaults.standard.removeObject(forKey: automaticBackupBookmarkKey)
            UserDefaults.standard.removeObject(forKey: "mi-musica-auto-backup-destination-name")
            automaticBackupDestinationName = "Carpeta interna de Mi Música"
            lastAutomaticBackup = Date()
            UserDefaults.standard.set(lastAutomaticBackup, forKey: "mi-musica-last-auto-backup")
            error = nil
        } catch { self.error = MusicLocalized.format("No se pudo restablecer el destino interno: %@", error.localizedDescription) }
    }

    private func automaticBackupDirectory() throws -> URL {
        guard let bookmark = UserDefaults.standard.data(forKey: automaticBackupBookmarkKey) else {
            return directory.appendingPathComponent("Respaldos", isDirectory: true)
        }
        var stale = false
        let folder = try URL(resolvingBookmarkData: bookmark, options: [],
            relativeTo: nil, bookmarkDataIsStale: &stale)
        guard !stale else { throw CocoaError(.fileReadNoPermission) }
        return folder
    }

    private func writeAutomaticBackup(_ document: MusicBackupDocument, to folder: URL, custom: Bool) throws {
        // The caller holds any security-scoped access while choosing a new destination.
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let destination = folder.appendingPathComponent("MiMusica-indice-automatico.json")
        try Data(document.text.utf8).write(to: destination, options: .atomic)
    }

    func performAutomaticBackupIfDue() {
        guard autoBackupDays > 0 else { return }
        if let previous = lastAutomaticBackup,
           Date().timeIntervalSince(previous) < Double(autoBackupDays) * 86_400 { return }
        guard let document = exportIndex() else { return }
        do {
            let folder = try automaticBackupDirectory()
            let custom = UserDefaults.standard.data(forKey: automaticBackupBookmarkKey) != nil
            let accessed = custom ? folder.startAccessingSecurityScopedResource() : false
            defer { if accessed { folder.stopAccessingSecurityScopedResource() } }
            guard !custom || accessed else { throw CocoaError(.fileWriteNoPermission) }
            try writeAutomaticBackup(document, to: folder, custom: custom)
            lastAutomaticBackup = Date()
            UserDefaults.standard.set(lastAutomaticBackup, forKey: "mi-musica-last-auto-backup")
        } catch { self.error = MusicLocalized.format("No se pudo guardar la copia automática: %@", error.localizedDescription) }
    }

    func restoreIndex(_ url: URL) {
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }
        do {
            let imported = try JSONDecoder().decode(MusicIndexBackup.self, from: Data(contentsOf: url))
            guard imported.format == "tifloacosta-mi-musica", imported.version == 1,
                  !imported.includesAudioFiles else { throw CocoaError(.fileReadCorruptFile) }
            let originalFiles = files
            let originalFolders = folders
            let originalPlaylists = playlists
            let originalSmart = smartFolders
            let importable = imported.catalog.tracks.values.compactMap { track -> MusicLocalFile? in
                guard let location = track.locations.first(where: { $0.provider == "ios-local" }),
                      let id = UUID(uuidString: track.id),
                      URL(fileURLWithPath: location.remoteId).lastPathComponent == location.remoteId,
                      FileManager.default.fileExists(atPath: directory.appendingPathComponent(location.remoteId).path) else { return nil }
                return MusicLocalFile(id: id, name: track.title, fileName: location.remoteId,
                    album: track.album, artist: track.artist, genre: track.genre,
                    importedAt: track.importedAt, playCount: track.playCount)
            }
            files = Array(Dictionary((files + importable).map { ($0.id, $0) }, uniquingKeysWith: { existing, _ in existing }).values)
            let importedFolders = imported.folders.map { folder in
                MusicVirtualFolder(id: UUID(uuidString: folder.id) ?? UUID(), name: folder.name,
                    trackIds: folder.trackIds.compactMap { UUID(uuidString: $0) })
            }
            folders = Array(Dictionary((folders + importedFolders).map { ($0.name, $0) }, uniquingKeysWith: { existing, _ in existing }).values)
            let addedLists = imported.playlists.map { item in
                MusicPlaylist(id: UUID(uuidString: item.id) ?? UUID(), name: item.name,
                    trackIds: item.trackIds.compactMap { UUID(uuidString: $0) }, orderedEntries: item.orderedEntries)
            }
            playlists = Array(Dictionary((playlists + addedLists).map { ($0.name, $0) }, uniquingKeysWith: { existing, _ in existing }).values)
            let addedSmart = imported.smartFolders.map { item in
                MusicSmartFolder(id: UUID(uuidString: item.id) ?? UUID(), name: item.name,
                                 titleContains: item.titleContains, rule: item.rule)
            }
            smartFolders = Array(Dictionary((smartFolders + addedSmart).map { ($0.name, $0) }, uniquingKeysWith: { existing, _ in existing }).values)
            do { try save() } catch { files = originalFiles; folders = originalFolders; playlists = originalPlaylists; smartFolders = originalSmart; throw error }
            NativeMusicPlayer.shared.restoreProfiles(imported.audioProfiles)
            let unavailable = imported.catalog.tracks.count - importable.count
            if unavailable > 0 { self.error = MusicLocalized.format("Organización restaurada. Canciones sin audio local: %d. Tendrás que importarlas para reproducirlas.", unavailable) }
        } catch { self.error = MusicLocalized.format("No se pudo restaurar el índice: %@", error.localizedDescription) }
    }

    /// Generate a restorable section archive from one captured index and
    /// its referenced local songs. Cloud tracks remain references only.

    /// Global restore preserves original UUIDs, unlike the legacy ZIP import.
    /// Existing tracks and collections always win on identity conflicts.
    func prepareGlobalBackupRestore(staging: URL, recovery: NativeBackupRecoveryBuilder? = nil) throws
        -> (NativeBackupRestoreTransaction.Step<NativeBackupManifest.Section>, [String]) {
        let backup = try JSONDecoder().decode(MusicIndexBackup.self,
            from: Data(contentsOf: staging.appendingPathComponent("manifest.json")))
        let oldFiles = files, oldFolders = folders, oldLists = playlists, oldSmart = smartFolders
        var trackIDs = Set(files.map(\.id))
        recovery?.recordPreserved(section: "music", kind: "track",
            identifiers: backup.catalog.tracks.keys.compactMap { key in
                guard let id = UUID(uuidString: key), trackIDs.contains(id) else { return nil }
                return id.uuidString
            })
        var additions: [MusicLocalFile] = []
        var moves: [NativeBackupFileRestore.Move] = []
        for (key, track) in backup.catalog.tracks.sorted(by: { $0.key < $1.key }) {
            guard let id = UUID(uuidString: key), let stored = track.locations.first else {
                throw CocoaError(.fileReadCorruptFile)
            }
            guard trackIDs.insert(id).inserted else { continue }
            let source = staging.appendingPathComponent(stored.remoteId)
            let fileName = id.uuidString + "." + source.pathExtension
            moves.append(.init(source: source, target: directory.appendingPathComponent(fileName)))
            additions.append(.init(id: id, name: track.title, fileName: fileName,
                album: track.album, artist: track.artist, genre: track.genre,
                importedAt: track.importedAt, playCount: track.playCount,
                hasEditedTrackInformation: track.hasEditedTrackInformation))
        }
        var folderIDs = Set(folders.map(\.id)), listIDs = Set(playlists.map(\.id))
        var smartIDs = Set(smartFolders.map(\.id))
        recovery?.recordPreserved(section: "music", kind: "folder", identifiers: backup.folders.compactMap {
            guard let id = UUID(uuidString: $0.id), folderIDs.contains(id) else { return nil }
            return id.uuidString
        })
        recovery?.recordPreserved(section: "music", kind: "playlist", identifiers: backup.playlists.compactMap {
            guard let id = UUID(uuidString: $0.id), listIDs.contains(id) else { return nil }
            return id.uuidString
        })
        recovery?.recordPreserved(section: "music", kind: "smart-folder", identifiers: backup.smartFolders.compactMap {
            guard let id = UUID(uuidString: $0.id), smartIDs.contains(id) else { return nil }
            return id.uuidString
        })
        var nextFolders = folders, nextLists = playlists, nextSmart = smartFolders
        var omitted = [String]()
        for folder in backup.folders {
            guard let id = UUID(uuidString: folder.id) else { throw CocoaError(.fileReadCorruptFile) }
            guard folderIDs.insert(id).inserted else { continue }
            nextFolders.append(.init(id: id, name: folder.name,
                trackIds: folder.trackIds.compactMap { UUID(uuidString: $0) }))
        }
        for list in backup.playlists {
            guard let id = UUID(uuidString: list.id) else { throw CocoaError(.fileReadCorruptFile) }
            guard listIDs.insert(id).inserted else { continue }
            nextLists.append(.init(id: id, name: list.name,
                trackIds: list.trackIds.compactMap { UUID(uuidString: $0) }, orderedEntries: list.orderedEntries))
        }
        for item in backup.smartFolders {
            guard let id = UUID(uuidString: item.id) else { throw CocoaError(.fileReadCorruptFile) }
            guard !smartIDs.contains(id) else { continue }
            guard MusicSmartRuleKind(rawValue: item.rule ?? "title") != nil else {
                omitted.append("smart-folder:" + item.id)
                continue
            }
            smartIDs.insert(id)
            nextSmart.append(.init(id: id, name: item.name, titleContains: item.titleContains, rule: item.rule))
        }
        let combined = files + additions
        var songNames: [String: String] = [:]
        let combinedByID = Dictionary(combined.map { ($0.id, $0) }, uniquingKeysWith: { current, _ in current })
        for (key, track) in backup.catalog.tracks {
            guard let id = UUID(uuidString: key),
                  let location = track.locations.first,
                  let file = combinedByID[id] else { continue }
            songNames[(location.remoteId as NSString).lastPathComponent] = file.fileName
        }
        let profilePlan = try NativeMusicPlayer.shared.prepareGlobalBackupProfiles(backup.audioProfiles,
            songNames: songNames, playlistIDs: Set(nextLists.map(\.id)),
            albumKeys: Set(combined.compactMap(\.albumKey)), recovery: recovery)
        omitted.append(contentsOf: profilePlan.omitted)
        let preparedFolders = nextFolders, preparedLists = nextLists, preparedSmart = nextSmart
        let encoder = JSONEncoder()
        let disk = try NativeBackupFileRestore(moves: moves, indexes: [
            (directory.appendingPathComponent("library.json"), try encoder.encode(combined)),
            (directory.appendingPathComponent("folders.json"), try encoder.encode(preparedFolders)),
            (directory.appendingPathComponent("playlists.json"), try encoder.encode(preparedLists)),
            (directory.appendingPathComponent("smart-folders.json"), try encoder.encode(preparedSmart))
        ], recovery: recovery)
        return (.init(section: .music, apply: {
            try disk.apply()
            self.files = combined
            self.folders = preparedFolders
            self.playlists = preparedLists
            self.smartFolders = preparedSmart
            try profilePlan.apply()
        }, rollback: {
            var profileError: Error?
            do { try profilePlan.rollback() } catch { profileError = error }
            try disk.rollback()
            self.files = oldFiles
            self.folders = oldFolders
            self.playlists = oldLists
            self.smartFolders = oldSmart
            if let profileError { throw profileError }
        }), omitted)
    }

    func createGlobalBackupArchive() async throws -> URL {
        guard let index = exportIndex()?.text,
              let snapshot = try? JSONDecoder().decode(MusicIndexBackup.self, from: Data(index.utf8)) else {
            throw CocoaError(.fileReadCorruptFile)
        }
        let sourceFiles = files
        let root = directory
        let worker = Task.detached(priority: .utility) {
            var tracks = snapshot.catalog.tracks
            var profiles = snapshot.audioProfiles
            var media: [NativeBackupSectionArchive.File] = []
            let allowed = Set(["mp3", "m4a", "m4b", "aac", "wav", "aif", "aiff", "caf", "flac", "ogg"])
            for file in sourceFiles {
                try Task.checkCancellation()
                let source = root.appendingPathComponent(file.fileName)
                let ext = source.pathExtension.lowercased()
                guard allowed.contains(ext),
                      !file.fileName.isEmpty, file.fileName != ".", file.fileName != "..",
                      !file.fileName.contains("/"), !file.fileName.contains("\\"),
                      let track = tracks[file.id.uuidString] else {
                    throw NativeBackupSectionArchive.Failure.invalidPath
                }
                let relative = "audio/\(file.id.uuidString).\(ext)"
                let oldProfile = "mi-musica-eq-song-" + file.fileName
                let stableProfile = "mi-musica-eq-song-" + (relative as NSString).lastPathComponent
                if let profile = snapshot.audioProfiles[oldProfile], oldProfile != stableProfile {
                    profiles.removeValue(forKey: oldProfile)
                    profiles[stableProfile] = profile
                }
                media.append(.init(path: relative, source: source, trustedRoot: root))
                tracks[file.id.uuidString] = MusicPortableTrack(id: track.id, title: track.title,
                    locations: [MusicPortableLocation(provider: "archive", remoteId: relative)],
                    album: track.album, artist: track.artist, genre: track.genre,
                    importedAt: track.importedAt, playCount: track.playCount,
                    hasEditedTrackInformation: file.hasEditedTrackInformation)
            }
            guard tracks.count == media.count else { throw CocoaError(.fileReadCorruptFile) }
            let complete = MusicIndexBackup(format: snapshot.format, version: snapshot.version,
                createdAt: snapshot.createdAt, includesAudioFiles: true,
                catalog: MusicPortableCatalog(version: 1, tracks: tracks),
                folders: snapshot.folders, playlists: snapshot.playlists,
                smartFolders: snapshot.smartFolders, audioProfiles: profiles)
            let manifest = try JSONEncoder().encode(complete)
            guard manifest.count <= 8_388_608 else {
                throw NativeBackupSectionArchive.Failure.exceedsRestoreLimit
            }
            return try NativeBackupSectionArchive.create(metadata: ["manifest.json": manifest],
                files: media, maxBytes: 2_147_483_648, maxEntries: 10_000)
        }
        let archive = try await withTaskCancellationHandler {
            try await worker.value
        } onCancel: { worker.cancel() }
        if Task.isCancelled {
            try? FileManager.default.removeItem(at: archive.deletingLastPathComponent())
            throw CancellationError()
        }
        return archive
    }

    func createCompleteArchive() -> URL? {
        let staging = FileManager.default.temporaryDirectory.appendingPathComponent("music-export-\(UUID().uuidString)", isDirectory: true)
        let output = FileManager.default.temporaryDirectory.appendingPathComponent("MiMusica-completa-\(UUID().uuidString).zip")
        do {
            try FileManager.default.createDirectory(at: staging.appendingPathComponent("audio"), withIntermediateDirectories: true)
            guard let text = exportIndex()?.text,
                  let bytes = text.data(using: .utf8),
                  let backup = try? JSONDecoder().decode(MusicIndexBackup.self, from: bytes) else {
                throw CocoaError(.fileReadCorruptFile)
            }
            var tracks = backup.catalog.tracks
            var copied: [String] = []
            for file in files {
                let original = audioURL(for: file)
                guard FileManager.default.fileExists(atPath: original.path) else {
                    throw NSError(domain: "MiMusica", code: 1, userInfo: [NSLocalizedDescriptionKey: "No se puede completar la copia: falta el audio de \(file.name)"])
                }
                let relative = "audio/\(UUID().uuidString).\(original.pathExtension.lowercased())"
                try FileManager.default.copyItem(at: original, to: staging.appendingPathComponent(relative))
                copied.append(relative)
                if let track = tracks[file.id.uuidString] {
                    tracks[file.id.uuidString] = MusicPortableTrack(id: track.id, title: track.title,
                        locations: track.locations + [MusicPortableLocation(provider: "archive", remoteId: relative)],
                        album: track.album, artist: track.artist, genre: track.genre,
                        importedAt: track.importedAt, playCount: track.playCount)
                }
            }
            let complete = MusicIndexBackup(format: backup.format, version: backup.version,
                createdAt: backup.createdAt, includesAudioFiles: true,
                catalog: MusicPortableCatalog(version: 1, tracks: tracks),
                folders: backup.folders, playlists: backup.playlists,
                smartFolders: backup.smartFolders, audioProfiles: backup.audioProfiles)
            try JSONEncoder().encode(complete).write(to: staging.appendingPathComponent("manifest.json"))
            guard let archive = Archive(url: output, accessMode: .create) else { throw CocoaError(.fileWriteUnknown) }
            try archive.addEntry(with: "manifest.json", relativeTo: staging)
            for relative in copied { try archive.addEntry(with: relative, relativeTo: staging) }
            try? FileManager.default.removeItem(at: staging)
            return output
        } catch {
            try? FileManager.default.removeItem(at: staging)
            try? FileManager.default.removeItem(at: output)
            self.error = MusicLocalized.format("No se pudo crear la copia con audio: %@", error.localizedDescription)
            return nil
        }
    }

    func restoreCompleteArchive(_ source: URL) {
        let accessed = source.startAccessingSecurityScopedResource()
        defer { if accessed { source.stopAccessingSecurityScopedResource() } }
        let staging = FileManager.default.temporaryDirectory.appendingPathComponent("music-import-\(UUID().uuidString)", isDirectory: true)
        var createdFiles: [URL] = []
        do {
            try FileManager.default.createDirectory(at: staging, withIntermediateDirectories: true)
            guard let archive = Archive(url: source, accessMode: .read) else { throw CocoaError(.fileReadCorruptFile) }
            var total: Int64 = 0
            for entry in archive {
                let name = entry.path
                guard name == "manifest.json" || name.range(of: #"^audio/[a-zA-Z0-9-]+\.(mp3|m4a|m4b|aac|wav|aif|aiff|caf|flac|ogg)$"#, options: .regularExpression) != nil,
                      entry.type == .file else { throw CocoaError(.fileReadCorruptFile) }
                total += Int64(entry.uncompressedSize)
                guard total <= 2_147_483_648 else { throw CocoaError(.fileReadCorruptFile) }
                let target = staging.appendingPathComponent(name)
                try FileManager.default.createDirectory(at: target.deletingLastPathComponent(), withIntermediateDirectories: true)
                _ = try archive.extract(entry, to: target)
            }
            let manifest = staging.appendingPathComponent("manifest.json")
            guard let attributes = try? FileManager.default.attributesOfItem(atPath: manifest.path),
                  let size = attributes[.size] as? NSNumber, size.intValue <= 8_388_608 else { throw CocoaError(.fileReadCorruptFile) }
            let backup = try JSONDecoder().decode(MusicIndexBackup.self, from: Data(contentsOf: manifest))
            guard backup.format == "tifloacosta-mi-musica", backup.version == 1, backup.includesAudioFiles else { throw CocoaError(.fileReadCorruptFile) }
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            var imported: [MusicLocalFile] = []
            var ids: [String: UUID] = [:]
            for (id, track) in backup.catalog.tracks {
                guard let stored = track.locations.first(where: { $0.provider == "archive" }),
                      stored.remoteId.range(of: #"^audio/[a-zA-Z0-9-]+\.(mp3|m4a|m4b|aac|wav|aif|aiff|caf|flac|ogg)$"#, options: .regularExpression) != nil else { continue }
                let original = staging.appendingPathComponent(stored.remoteId)
                guard FileManager.default.fileExists(atPath: original.path) else { throw CocoaError(.fileReadCorruptFile) }
                let newID = UUID()
                let fileName = UUID().uuidString + "." + original.pathExtension
                let destination = directory.appendingPathComponent(fileName)
                try FileManager.default.copyItem(at: original, to: destination)
                createdFiles.append(destination)
                imported.append(MusicLocalFile(id: newID, name: track.title, fileName: fileName,
                    album: track.album, artist: track.artist, genre: track.genre,
                    importedAt: track.importedAt, playCount: track.playCount,
                    hasEditedTrackInformation: track.hasEditedTrackInformation))
                ids[id] = newID
            }
            let additions = backup.folders.map { folder in
                MusicVirtualFolder(id: UUID(), name: folder.name, trackIds: folder.trackIds.compactMap { ids[$0] })
            }
            let importedLists = backup.playlists.map { item in
                let restored = item.orderedEntries?.compactMap { entry -> MusicPlaylistEntry? in
                    guard entry.provider == .local else { return entry }
                    guard let localId = entry.localId, let mapped = ids[localId.uuidString] else { return nil }
                    return MusicPlaylistEntry(id: entry.id, provider: .local, localId: mapped,
                                              appleMusicSongId: nil, title: entry.title, artist: entry.artist)
                }
                return MusicPlaylist(id: UUID(), name: item.name,
                                     trackIds: item.trackIds.compactMap { ids[$0] }, orderedEntries: restored)
            }
            let importedSmart = backup.smartFolders.map { item in
                MusicSmartFolder(id: UUID(), name: item.name, titleContains: item.titleContains,
                                 rule: item.rule)
            }
            let originalFiles = files
            let originalFolders = folders
            let originalPlaylists = playlists
            let originalSmart = smartFolders
            files += imported
            folders += additions
            playlists += importedLists
            smartFolders += importedSmart
            do { try save() } catch { files = originalFiles; folders = originalFolders; playlists = originalPlaylists; smartFolders = originalSmart; throw error }
            NativeMusicPlayer.shared.restoreProfiles(backup.audioProfiles)
        } catch {
            createdFiles.forEach { try? FileManager.default.removeItem(at: $0) }
            self.error = MusicLocalized.format("No se pudo restaurar la copia con audio: %@", error.localizedDescription)
        }
        try? FileManager.default.removeItem(at: staging)
    }
}

struct NativeMyMusicScreen: View {
    @AppStorage("music.cellularPlayback") private var allowCellularPlayback = true
    @AppStorage("music.cellularDownloads") private var allowCellularDownloads = false
    @AppStorage("music.detailedVoiceOver") private var detailedVoiceOver = false
    @ObservedObject private var network = NativeMusicConnectionPolicy.shared
    @StateObject private var library = NativeMusicLibrary.shared
    @ObservedObject private var player = NativeMusicPlayer.shared
    @ObservedObject private var mixedQueue = NativeMixedMusicQueue.shared
    @State private var isImporting = false
    @State private var isImportingFolder = false
    @State private var searchText = ""
    @State private var librarySearchDraft = ""
    @State private var showLibrarySearch = false
    @AppStorage("mi-musica-library-order-v1") private var musicOrder = "title"
    @State private var newFolderName = ""
    @State private var showingFolderEditor = false
    @State private var showingPlaylistEditor = false
    @State private var showingSmartFolderEditor = false
    @State private var newPlaylistName = ""
    @State private var newSmartFolderName = ""
    @State private var newSmartFolderKeyword = ""
    @State private var selectedSmartRule = MusicSmartRuleKind.title
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOverEnabled
    @State private var showPlaybackOptions = false
    private struct TrackDestination: Identifiable {
        let id = UUID()
        let trackID: UUID
        let isPlaylist: Bool
    }
    @State private var trackDestination: TrackDestination?
    private enum MusicPage: String {
        case library = "Mi Música", organize = "Organizar mi música", albums = "Álbumes"
        case folders = "Mis carpetas", playlists = "Listas de reproducción", smartFolders = "Carpetas inteligentes"
    }
    @State private var musicPage: MusicPage = .library
    @AppStorage("mi-musica-shazam-consent-v1") private var recognitionConsent = false
    @State private var recognitionSelection: [UUID]?
    @State private var recognitionTask: Task<Void, Never>?
    @State private var recognitionResult: String?
    private struct RecognitionRow: Identifiable {
        let id: UUID
        let fileName: String
        let match: NativeShazamRecognition.Match
    }
    @State private var recognitionMatches: [RecognitionRow] = []
    @State private var recognitionCompleted = 0
    @State private var recognitionMatched = 0
    @State private var recognitionFailed = 0
    @State private var recognitionTotal = 0

    private func requestIdentification(_ ids: [UUID]) {
        guard !ids.isEmpty, recognitionTask == nil else { return }
        if recognitionConsent { identify(ids) }
        else { recognitionSelection = ids }
    }

    private func identify(_ ids: [UUID]) {
        guard !ids.isEmpty, recognitionTask == nil, recognitionConsent else { return }
        recognitionCompleted = 0
        recognitionMatched = 0
        recognitionFailed = 0
        recognitionTotal = ids.count
        recognitionResult = nil
        recognitionMatches = []
        recognitionTask = Task {
            defer { recognitionTask = nil }
            var prefix = ""
            for id in ids {
                do {
                    try Task.checkCancellation()
                    guard recognitionConsent else { throw CancellationError() }
                    if let file = library.files.first(where: { $0.id == id }),
                       let match = try await library.recognizeTrack(id) {
                        try Task.checkCancellation()
                        guard recognitionConsent else { throw CancellationError() }
                        recognitionMatches.append(RecognitionRow(id: id, fileName: file.name, match: match))
                        recognitionMatched += 1
                    }
                    recognitionCompleted += 1
                } catch is CancellationError {
                    prefix = MusicLocalized.message("Identificación cancelada.") + " "
                    break
                } catch {
                    if Task.isCancelled {
                        prefix = MusicLocalized.message("Identificación cancelada.") + " "
                        break
                    }
                    recognitionFailed += 1
                    recognitionCompleted += 1
                }
            }
            guard recognitionConsent else { recognitionMatches = []; return }
            recognitionResult = prefix + MusicLocalized.format(
                "Identificadas: %d de %d. Errores: %d.",
                recognitionMatched, recognitionTotal, recognitionFailed)
                + " " + MusicLocalized.format("Procesadas: %d de %d.", recognitionCompleted, recognitionTotal)
                + " " + MusicLocalized.format("Sin identificar: %d.", max(0, recognitionCompleted - recognitionMatched - recognitionFailed))
        }
    }

    @State private var editingTrackInformation: MusicLocalFile?
    @State private var editedTrackTitle = ""
    @State private var editedTrackArtist = ""
    @State private var editingGenreFile: MusicLocalFile?
    @State private var editingGenreValue = ""
    @State private var pendingRemoval: MusicLocalFile?
    @State private var bulkRequest: MusicBulkSelectionRequest?
    @State private var playlistBulkRequest: MusicPlaylistBulkRequest?
    @State private var pendingCollectionRemoval: (id: UUID, name: String, kind: String)?
    @State private var exportingBackup = false
    @State private var importingBackup = false
    @State private var backupDocument: MusicBackupDocument?
    @State private var completeArchiveURL: URL?
    @State private var importingCompleteBackup = false
    @State private var selectingBackupDestination = false
    @State private var connectionWarning: String?

    private var playbackConnection: Binding<Int> {
        Binding(get: { allowCellularPlayback ? 1 : 0 }, set: { allowCellularPlayback = $0 == 1 })
    }

    private var downloadConnection: Binding<Int> {
        Binding(get: { allowCellularDownloads ? 1 : 0 }, set: { allowCellularDownloads = $0 == 1 })
    }

    private var voiceOverInformation: Binding<Int> {
        Binding(get: { detailedVoiceOver ? 1 : 0 }, set: { detailedVoiceOver = $0 == 1 })
    }

    private func playOnline(_ action: () -> Void) {
        guard network.canStream(allowCellular: allowCellularPlayback) else {
            connectionWarning = "La reproducción necesita una conexión permitida. Puedes cambiarla en Ajustes, Conexión."
            return
        }
        action()
    }

    private func stopOnlineIfConnectionIsRestricted() {
        guard !network.canStream(allowCellular: allowCellularPlayback) else { return }
        NativeRadioPlayer.shared.stop()
        NativeAudiusPlayer.shared.stop()
        NativeJamendoPlayer.shared.stop()
        NativeAppleMusicPlayer.shared.stop()
    }

    private func editTrackInformation(_ file: MusicLocalFile) {
        editedTrackTitle = file.name
        editedTrackArtist = file.artist ?? ""
        editingTrackInformation = file
    }

    private var visibleFiles: [MusicLocalFile] {
        let query = searchText.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current)
        return orderedMusicFiles(library.files.filter {
            query.isEmpty || [$0.name, $0.artist ?? "", $0.album ?? ""].contains {
                $0.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current).contains(query)
            }
        })
    }

    private func orderedMusicFiles(_ files: [MusicLocalFile]) -> [MusicLocalFile] {
        files.enumerated().sorted { a, b in
            if musicOrder == "added" {
                // Older imports may not contain dates. Keep their recorded array order.
                let left = a.element.importedAt ?? .distantPast
                let right = b.element.importedAt ?? .distantPast
                return left == right ? a.offset < b.offset : left < right
            }
            if musicOrder == "artist" {
                let result = (a.element.artist ?? "").localizedStandardCompare(b.element.artist ?? "")
                if result != .orderedSame { return result == .orderedAscending }
            }
            let result = a.element.name.localizedStandardCompare(b.element.name)
            return result == .orderedSame ? a.element.id.uuidString < b.element.id.uuidString : result == .orderedAscending
        }.map { $0.element }
    }

    private var musicOrderControl: some View {
        let keys = ["title", "artist", "added"]
        return NativeChoiceMenu(
            title: nativeMusicOrderLabel(),
            choices: [MusicLocalized.message("Título"), MusicLocalized.message("Intérprete"), nativeMusicAddedOrderLabel()],
            selectedIndex: Binding(
                get: { keys.firstIndex(of: musicOrder) ?? 0 },
                set: { index in
                    guard keys.indices.contains(index) else { return }
                    musicOrder = keys[index]
                }
            )
        )
    }

    private var musicAlbums: [MusicAlbumGroup] {
        let groups = library.files.compactMap { file -> MusicAlbumGroup? in
            guard let key = file.albumKey, let name = file.album else { return nil }
            return MusicAlbumGroup(id: key, name: name)
        }
        return Array(Dictionary(groups.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first }).values)
            .sorted { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
    }

    private var albumKeysByURL: [URL: String] {
        Dictionary(uniqueKeysWithValues: library.files.compactMap { file -> (URL, String)? in
            guard let albumKey = file.albumKey else { return nil }
            return (library.audioURL(for: file), albumKey)
        })
    }

    private var automaticBackupChoice: Binding<Int> {
        Binding(
            get: { [0, 7, 30].firstIndex(of: library.autoBackupDays) ?? 0 },
            set: { index in
                guard [0, 7, 30].indices.contains(index) else { return }
                library.setAutomaticBackup(days: [0, 7, 30][index])
            }
        )
    }

    private var equalizerPresetChoice: Binding<Int> {
        let names = NativeMusicPlayer.presets.map(\.name)
        return Binding(
            get: { names.firstIndex(of: player.selectedPreset) ?? names.count },
            set: { index in
                guard names.indices.contains(index) else { return }
                player.selectPreset(names[index])
            }
        )
    }

    // Match the five engine bands in ascending frequency order. Descriptions
    // are intentionally about the perceived sound, not engineering units.
    private var equalizerBandTitles: [String] {
        ["Graves profundos", "Graves y cuerpo", "Medios y voces",
         "Medios altos y claridad", "Agudos y brillo"]
    }

    private var equalizerBandValues: [String] {
        (-12...12).map { gain in
            if gain < 0 { return MusicLocalized.format("Reducción %d de 12", -gain) }
            if gain > 0 { return MusicLocalized.format("Realce %d de 12", gain) }
            return MusicLocalized.message("Sin cambios")
        }
    }

    private func equalizerBandChoice(_ index: Int) -> Binding<Int> {
        Binding(
            get: { min(24, max(0, Int(player.gains[index].rounded()) + 12)) },
            set: { selected in
                guard (0...24).contains(selected) else { return }
                let change = Float(selected - 12) - player.gains[index]
                player.adjustBand(index, by: change)
            }
        )
    }

    private var musicSettings: some View {
        List {
            NavigationLink("Conexión") { musicConnectionSettings }
            if recognitionConsent {
                Button("Retirar permiso de identificación con Shazam", role: .destructive) {
                    recognitionConsent = false
                    recognitionTask?.cancel()
                    recognitionMatches = []
                    recognitionResult = nil
                }
            }
            NavigationLink("Información de VoiceOver") { musicVoiceOverSettings }
            NavigationLink("Copias de seguridad") { musicBackupSettings }
            NavigationLink("Ecualizador") { musicEqualizerSettings }
        }
        .tifloScreenSurface()
        .navigationTitle("Ajustes de Mi Música")
    }

    private var musicConnectionSettings: some View {
        List {
            Section {
                NativeChoiceMenu(title: "Reproducción",
                    choices: ["Solo Wi-Fi", "Wi-Fi y datos móviles"], selectedIndex: playbackConnection)
                NativeChoiceMenu(title: "Descargas",
                    choices: ["Solo Wi-Fi", "Wi-Fi y datos móviles"], selectedIndex: downloadConnection)
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Conexión")
    }

    private var musicVoiceOverSettings: some View {
        List {
            Section {
                NativeChoiceMenu(title: "Información de VoiceOver",
                    choices: ["Normal", "Detallada"], selectedIndex: voiceOverInformation)
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Información de VoiceOver")
    }

    private var musicBackupSettings: some View {
        List {
            Section {
                Button("Exportar respaldo de biblioteca") {
                    backupDocument = library.exportIndex()
                    exportingBackup = backupDocument != nil
                }
                Button("Restaurar respaldo de biblioteca") { importingBackup = true }
                Button("Exportar copia completa con audio") { completeArchiveURL = library.createCompleteArchive() }
                Button("Restaurar copia completa con audio") { importingCompleteBackup = true }
                NativeChoiceMenu(
                    title: "Copia automática",
                    choices: ["Desactivada", "Cada 7 días", "Cada 30 días"],
                    selectedIndex: automaticBackupChoice
                )
                if library.automaticBackupDestinationName == "Carpeta interna de Mi Música" {
                    Text("Destino de copias: Carpeta interna de Mi Música")
                } else {
                    Text(MusicLocalized.format("Destino de copias: %@", library.automaticBackupDestinationName))
                }
                Button("Elegir destino de copias automáticas") {
                    selectingBackupDestination = true
                }
                Button("Restablecer destino interno") {
                    library.resetAutomaticBackupDestination()
                }
                Text("Las copias automáticas del índice se crean al abrir Mi Música cuando corresponde; no se ejecutan en segundo plano.")
                Text("Este respaldo conserva el índice y las carpetas, pero no incluye los archivos de audio. Para recuperar música en otro dispositivo tendrás que importar también las canciones.")
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Copias de seguridad")
    }

    private var musicEqualizerSettings: some View {
        List {
            Section {
                NativeChoiceMenu(
                    title: "Perfil de ecualización",
                    choices: NativeMusicPlayer.presets.map(\.name) + ["Personalizado"],
                    selectedIndex: equalizerPresetChoice
                )
                ForEach(NativeMusicPlayer.frequencies.indices, id: \.self) { index in
                    NativeChoiceMenu(
                        title: equalizerBandTitles[index],
                        choices: equalizerBandValues,
                        selectedIndex: equalizerBandChoice(index)
                    )
                }
                Button("Guardar como perfil general") { player.saveAsGeneral() }
                Button("Guardar perfil para esta canción") { player.saveForCurrent() }
                    .disabled(player.currentName.isEmpty)
                if player.currentHasOverride {
                    Button("Quitar perfil de esta canción") { player.removeCurrentOverride() }
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Ecualizador")
    }

    @ViewBuilder private var musicPlayerSection: some View {
        if !player.currentName.isEmpty {
            Section("Reproductor") {
                musicTransportControls
                DisclosureGroup("Opciones de reproducción", isExpanded: $showPlaybackOptions) {
                    musicPlaybackOptions
                    NavigationLink("Ecualizador") { musicEqualizerSettings }
                }
            }
        }
    }

    @ViewBuilder private var musicTransportControls: some View {
        Text(player.currentName.isEmpty ? MusicLocalized.message("Ninguna canción en reproducción") : player.currentName)
            .accessibilityAddTraits(.isHeader)
        if mixedQueue.entries.indices.contains(mixedQueue.currentIndex) == false,
           let progress = player.queueProgress {
            Text(nativeMusicQueueProgress(progress.index, progress.total))
        }
        Button(MusicLocalized.message(player.isPlaying ? "Pausar" : "Reproducir")) { player.toggle() }
            .disabled(player.currentName.isEmpty)
        Button("Canción anterior") { player.previous() }
            .disabled(player.currentName.isEmpty)
        Button("Canción siguiente") { player.next() }
            .disabled(player.currentName.isEmpty)
    }

    @ViewBuilder private var musicPlaybackOptions: some View {
        Button("Retroceder 15 segundos") { player.skip(seconds: -15) }
        Button("Avanzar 15 segundos") { player.skip(seconds: 15) }
        Button(MusicLocalized.format("Reproducción aleatoria: %@", MusicLocalized.message(player.shuffleEnabled ? "Activado" : "Desactivado"))) { player.toggleShuffle() }
        Button(MusicLocalized.format("Repetición: %@", musicRepeatDescription)) { player.changeRepeat() }
        Button("Temporizador de 15 minutos") { player.setSleep(minutes: 15) }
            .disabled(player.currentName.isEmpty)
        Button("Temporizador de 30 minutos") { player.setSleep(minutes: 30) }
            .disabled(player.currentName.isEmpty)
        if player.sleepRemaining > 0 {
            Text(MusicLocalized.format("Temporizador: %d segundos restantes", player.sleepRemaining))
            Button("Cancelar temporizador") { player.cancelSleep() }
        }
        Text(MusicLocalized.format("Tiempo: %@ de %@", NativeYouTubeTime.clock(player.position), NativeYouTubeTime.clock(player.duration)))
            .accessibilityLabel(Text(MusicLocalized.format("Tiempo: %@ de %@",
                NativeYouTubeTime.spoken(player.position), NativeYouTubeTime.spoken(player.duration))))
    }

    private var musicRepeatDescription: String {
        switch player.repeatMode {
        case "off": return MusicLocalized.message("desactivada")
        case "all": return MusicLocalized.message("toda la lista")
        default: return MusicLocalized.message("una canción")
        }
    }

    private var possibleDuplicateSongs: Set<UUID> {
        let locale = Locale(identifier: "en_US_POSIX")
        let indexed = library.files.compactMap { file -> (key: [String], id: UUID)? in
            guard let artist = file.artist else { return nil }
            let key = [file.name, artist].map {
                $0.split(whereSeparator: \.isWhitespace).joined(separator: " ")
                    .folding(options: [.caseInsensitive, .diacriticInsensitive], locale: locale)
            }
            guard key.allSatisfy({ !$0.isEmpty }) else { return nil }
            return (key, file.id)
        }
        let groups = Dictionary(grouping: indexed, by: { $0.key })
        return Set(groups.values.filter { $0.count > 1 }.flatMap { group in group.map { $0.id } })
    }

    @ViewBuilder private func musicTrackActions(_ file: MusicLocalFile) -> some View {
        Button("Identificar canción") { requestIdentification([file.id]) }
            .disabled(recognitionTask != nil)
        Button("Editar información de la canción") { editTrackInformation(file) }
        Button("Editar género") {
            editingGenreFile = file
            editingGenreValue = file.genre ?? ""
        }
        if !library.folders.isEmpty {
            Button("Añadir a carpeta") {
                trackDestination = TrackDestination(trackID: file.id, isPlaylist: false)
            }
        }
        if !library.playlists.isEmpty {
            Button("Añadir a lista de reproducción") {
                trackDestination = TrackDestination(trackID: file.id, isPlaylist: true)
            }
        }
        Button("Eliminar de la biblioteca", role: .destructive) { pendingRemoval = file }
    }

    private func musicTrackRow(_ file: MusicLocalFile, duplicates: Set<UUID>, in collection: [MusicLocalFile]? = nil, collectionKey: String = "library") -> some View {
        HStack {
            Button(MusicLocalized.format("Reproducir %@", file.name)) {
                player.play(name: file.name, url: library.audioURL(for: file),
                    queue: (collection ?? visibleFiles).map { (name: $0.name, url: library.audioURL(for: $0)) },
                    albumKeysByURL: albumKeysByURL, collection: collectionKey)
            }
            .accessibilityLabel(detailedVoiceOver ?
                MusicLocalized.format("%@, artista %@, álbum %@, disponible sin conexión", file.name, file.artist ?? MusicLocalized.format("No indicado"), file.album ?? MusicLocalized.format("No indicado")) :
                file.name)
            .accessibilityHint(duplicates.contains(file.id) ? MusicLocalized.message("Posible canción duplicada") : "")
            .accessibilityActions { musicTrackActions(file) }
            if duplicates.contains(file.id) {
                Text("Posible canción duplicada").font(.caption).accessibilityHidden(true)
            }
            Spacer()
            Menu(MusicLocalized.format("Acciones de %@", file.name)) { musicTrackActions(file) }
                .accessibilityHidden(voiceOverEnabled)
        }
        .buttonStyle(.borderless)
    }

    @ViewBuilder private func musicResumeButton(_ collection: String, files: [MusicLocalFile]) -> some View {
        let allowed = Set(files.map(\.fileName))
        if let title = player.savedCollectionTitle(collection, allowed: allowed) {
            Button(MusicLocalized.message("Continuar escuchando") + ": " + title) {
                player.resumeCollection(collection, allowed: allowed)
            }
        }
    }

    private var musicLibrarySection: some View {
        Section("Mi biblioteca") {
            let duplicates = possibleDuplicateSongs
            Button("Buscar en mi biblioteca") {
                librarySearchDraft = searchText
                showLibrarySearch = true
            }
            .accessibilityIdentifier("tiflo.music.library.search")
            if !searchText.isEmpty {
                Button("Limpiar búsqueda") { searchText = ""; librarySearchDraft = "" }
            }
            musicOrderControl
            musicResumeButton("library", files: visibleFiles)
            if library.files.isEmpty {
                Text("Todavía no hay canciones. Usa Organizar mi música para importarlas.")
            } else {
                if !visibleFiles.isEmpty {
                    Button { bulkRequest = MusicBulkSelectionRequest(files: visibleFiles, folderID: nil) }
                    label: { Text(nativeMusicBulkLabel(0)) }
                }
                if visibleFiles.isEmpty && !searchText.isEmpty { Text("No hay canciones que coincidan.") }
                ForEach(visibleFiles) { file in
                    musicTrackRow(file, duplicates: duplicates)
                }
            }
        }
    }

    private var musicAlbumsSection: some View {
        Section("Álbumes") {
            ForEach(musicAlbums) { album in
                let songs = orderedMusicFiles(library.files.filter { $0.albumKey == album.id })
                DisclosureGroup(album.name) {
                ForEach(songs) { file in
                    musicTrackRow(file, duplicates: possibleDuplicateSongs, in: songs, collectionKey: "album:" + album.id)
                }
                musicResumeButton("album:" + album.id, files: songs)
                Button(MusicLocalized.format("Guardar ecualización para álbum %@", album.name)) {
                    player.saveForAlbum(album.id)
                }
                Button(MusicLocalized.format("Quitar ecualización de álbum %@", album.name)) {
                    player.removeAlbumOverride(album.id)
                }
                .disabled(!player.hasAlbumOverride(album.id))
                }
            }
        }
    }

    private var musicFoldersSection: some View {
        Section("Mis carpetas") {
            musicOrderControl
            ForEach(library.folders) { folder in
                let songs = orderedMusicFiles(library.files.filter { folder.trackIds.contains($0.id) })
                DisclosureGroup {
                    musicResumeButton("folder:" + folder.id.uuidString, files: songs)
                    if !songs.isEmpty {
                        Button { bulkRequest = MusicBulkSelectionRequest(files: songs, folderID: folder.id) }
                        label: { Text(nativeMusicBulkLabel(0)) }
                    }
                    ForEach(songs) { file in
                        musicTrackRow(file, duplicates: possibleDuplicateSongs, in: songs, collectionKey: "folder:" + folder.id.uuidString)
                    }
                    Button(MusicLocalized.format("Eliminar carpeta %@", folder.name)) {
                        pendingCollectionRemoval = (folder.id, folder.name, "folder")
                    }
                        .accessibilityHint("Solo elimina esta carpeta virtual; las canciones se conservan.")
                } label: {
                    Text(MusicLocalized.format("%@, %d canciones", folder.name, songs.count))
                        .accessibilityLabel(detailedVoiceOver ?
                            MusicLocalized.format("%@, carpeta, %d canciones, guardadas en el iPhone", folder.name, songs.count) :
                            MusicLocalized.format("%@, %d canciones", folder.name, songs.count))
                }
            }
        }
    }

    @ViewBuilder private var musicQueueSection: some View {
        if mixedQueue.entries.indices.contains(mixedQueue.currentIndex) {
            Section("Reproducción de lista") {
                Text(MusicLocalized.format("Canción %d de %d: %@", mixedQueue.currentIndex + 1,
                    mixedQueue.entries.count, mixedQueue.entries[mixedQueue.currentIndex].title))
                Text(nativeMusicQueueProgress(mixedQueue.currentIndex + 1, mixedQueue.entries.count))
                Button("Canción anterior de la lista") { mixedQueue.previous() }
                    .disabled(mixedQueue.currentIndex == 0)
                Button("Siguiente canción de la lista") { mixedQueue.next() }
                    .disabled(mixedQueue.currentIndex + 1 >= mixedQueue.entries.count)
                Button("Detener reproducción de lista") { mixedQueue.stop() }
                if let problem = mixedQueue.error { Text(problem) }
            }
        } else if let problem = mixedQueue.error {
            Section("Reproducción de lista") {
                Text(problem)
                Button("Cerrar") { mixedQueue.error = nil }
            }
        }
    }

    private var musicPlaylistsSection: some View {
        Section("Listas de reproducción") {
            ForEach(library.playlists) { playlist in
                DisclosureGroup(MusicLocalized.format("%@, %d canciones", playlist.name, library.playlistEntries(playlist).count)) {
                Button(MusicLocalized.format("Reproducir lista %@", playlist.name)) {
                    mixedQueue.play(entries: library.playlistEntries(playlist), playlistID: playlist.id, localURLs: Dictionary(
                        uniqueKeysWithValues: library.files.map { ($0.id, library.audioURL(for: $0)) }),
                        albumKeysByURL: albumKeysByURL)
                }
                .disabled(library.playlistEntries(playlist).isEmpty)
                if !library.playlistEntries(playlist).isEmpty {
                    Button { playlistBulkRequest = MusicPlaylistBulkRequest(id: playlist.id, entries: library.playlistEntries(playlist)) }
                    label: { Text(nativeMusicBulkLabel(0)) }
                }
                if let title = mixedQueue.savedTitle(playlistID: playlist.id, entries: library.playlistEntries(playlist)) {
                    Button(MusicLocalized.message("Continuar escuchando") + ": " + title) {
                        mixedQueue.resume(entries: library.playlistEntries(playlist), playlistID: playlist.id,
                            localURLs: Dictionary(uniqueKeysWithValues: library.files.map { ($0.id, library.audioURL(for: $0)) }),
                            albumKeysByURL: albumKeysByURL)
                    }
                }
                Button(MusicLocalized.format("Guardar ecualización para lista %@", playlist.name)) {
                    player.saveForPlaylist(playlist.id)
                }
                Button(MusicLocalized.format("Quitar ecualización de lista %@", playlist.name)) {
                    player.removePlaylistOverride(playlist.id)
                }
                .disabled(!player.hasPlaylistOverride(playlist.id))
                ForEach(library.playlistEntries(playlist)) { entry in
                    switch entry.provider {
                    case .appleMusic:
                        Button(MusicLocalized.format("Escuchar %@, %@, Apple Music", entry.title, entry.artist ?? "")) {
                            playOnline {
                                Task {
                                    await NativeAppleMusicPlayer.shared.playSaved(
                                        id: entry.appleMusicSongId ?? "", title: entry.title)
                                }
                            }
                        }
                        .accessibilityLabel(MusicLocalized.format("%@, %@, Apple Music", entry.title, entry.artist ?? ""))
                    case .audius:
                        Button(MusicLocalized.format("Escuchar %@, %@, Audius", entry.title, entry.artist ?? "")) {
                            playOnline { NativeAudiusPlayer.shared.play(id: entry.appleMusicSongId ?? "", title: entry.title) }
                        }
                        .accessibilityLabel(MusicLocalized.format("%@, %@, Audius", entry.title, entry.artist ?? ""))
                    case .jamendo:
                        Button(MusicLocalized.format("Escuchar %@, %@, Jamendo", entry.title, entry.artist ?? "")) {
                            playOnline { Task { await NativeJamendoPlayer.shared.playSaved(id: entry.appleMusicSongId ?? "") } }
                        }
                        .accessibilityLabel(MusicLocalized.format("%@, %@, Jamendo", entry.title, entry.artist ?? ""))
                    case .local:
                        if let file = library.files.first(where: { $0.id == entry.localId }) {
                            Button(file.name) {
                                let entries = library.playlistEntries(playlist)
                                if let index = entries.firstIndex(where: { $0.id == entry.id }) {
                                    mixedQueue.play(entries: entries, playlistID: playlist.id,
                                        localURLs: Dictionary(uniqueKeysWithValues: library.files.map { ($0.id, library.audioURL(for: $0)) }),
                                        albumKeysByURL: albumKeysByURL, startIndex: index)
                                }
                            }
                        } else {
                            Text(MusicLocalized.format("%@, archivo no disponible", entry.title))
                        }
                    }
                    HStack {
                        Button(MusicLocalized.format("Subir %@ en la lista", entry.title)) {
                            library.movePlaylistEntry(playlistID: playlist.id, entryID: entry.id, by: -1)
                        }
                        .disabled(library.playlistEntries(playlist).first?.id == entry.id)
                        Button(MusicLocalized.format("Bajar %@ en la lista", entry.title)) {
                            library.movePlaylistEntry(playlistID: playlist.id, entryID: entry.id, by: 1)
                        }
                        .disabled(library.playlistEntries(playlist).last?.id == entry.id)
                    }
                }
                Button(MusicLocalized.format("Eliminar lista %@", playlist.name)) {
                    pendingCollectionRemoval = (playlist.id, playlist.name, "playlist")
                }
                }
            }
        }
    }

    private var musicSmartFoldersSection: some View {
        Section("Carpetas inteligentes") {
            ForEach(library.smartFolders) { folder in
                let matches = orderedMusicFiles(library.matchingTracks(for: folder))
                DisclosureGroup(MusicLocalized.format("%@, criterio: %@ %@, %d canciones", folder.name, MusicLocalized.message(folder.ruleKind.label), folder.titleContains, matches.count)) {
                musicResumeButton("smart:" + folder.id.uuidString, files: matches)
                ForEach(matches) { file in
                    musicTrackRow(file, duplicates: possibleDuplicateSongs, in: matches, collectionKey: "smart:" + folder.id.uuidString)
                }
                Button(MusicLocalized.format("Reproducir carpeta inteligente %@", folder.name)) {
                    let items = matches.map { (name: $0.name, url: library.audioURL(for: $0)) }
                    if let first = items.first { player.play(name: first.name, url: first.url, queue: items,
                        albumKeysByURL: albumKeysByURL, collection: "smart:" + folder.id.uuidString) }
                }
                .disabled(matches.isEmpty)
                Button(MusicLocalized.format("Eliminar carpeta inteligente %@", folder.name)) {
                    pendingCollectionRemoval = (folder.id, folder.name, "smartFolder")
                }
                }
            }
        }
    }

    private var musicClouds: some View {
        List {
            NavigationLink("Google Drive") {
                NativeCloudGooglePickerScreen(onImport: { file in
                    library.importFiles([file])
                }, allowCellularDownloads: allowCellularDownloads)
            }
            NavigationLink("Dropbox") {
                NativeCloudFolderBrowserScreen(provider: .dropbox, onImport: { file in
                    library.importFiles([file])
                }, allowCellularDownloads: allowCellularDownloads)
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Nubes")
    }

    private var musicPlatformsSection: some View {
        Section {
            NavigationLink("Plataformas musicales") {
                NativeMusicPlatformsScreen(playlists: library.playlists.map {
                    MusicPlaylistDestination(id: $0.id, name: $0.name)
                }, addToPlaylist: { provider, songID, title, artist, playlistID in
                    guard let source = MusicPlaylistEntry.Provider(rawValue: provider) else { return }
                    library.addRemoteToPlaylist(provider: source, songID: songID,
                        title: title, artist: artist, playlistID: playlistID)
                })
            }
        }
    }

    private var musicOrganizeSection: some View {
        Section {
            NavigationLink("Nubes") { musicClouds }
            Button("Importar canciones") { isImporting = true }
            Button("Importar carpeta desde Archivos o nube") { isImportingFolder = true }
            Button("Identificar canciones visibles") { requestIdentification(visibleFiles.map(\.id)) }
                .disabled(recognitionTask != nil || visibleFiles.isEmpty)
            Button("Crear carpeta") { showingFolderEditor = true }
            Button("Crear lista de reproducción") { showingPlaylistEditor = true }
            Button("Crear carpeta inteligente") { showingSmartFolderEditor = true }
            Button("Álbumes") { musicPage = .albums }
            Button("Mis carpetas") { musicPage = .folders }
            Button("Listas de reproducción") { musicPage = .playlists }
            Button("Carpetas inteligentes") { musicPage = .smartFolders }
        }
    }

    var body: some View {
        let list = List {
            if recognitionTask != nil {
                ProgressView(value: Double(recognitionCompleted), total: Double(max(1, recognitionTotal))) {
                    Text(MusicLocalized.format("Procesadas: %d de %d.", recognitionCompleted, recognitionTotal))
                }
                Button("Cancelar identificación") { recognitionTask?.cancel() }
            }
            if musicPage == .library {
                musicPlayerSection
                musicQueueSection
                musicPlatformsSection
                Section {
                    Button("Organizar mi música") { musicPage = .organize }
                    NavigationLink("Ajustes") { musicSettings }
                }
                musicLibrarySection
            } else {
                Section {
                    if musicPage == .organize {
                        Button("Volver a Mi Música") { musicPage = .library }
                    } else {
                        Button("Organizar mi música") { musicPage = .organize }
                    }
                }
                switch musicPage {
                case .library: EmptyView()
                case .organize: musicOrganizeSection
                case .albums: musicAlbumsSection
                case .folders: musicFoldersSection
                case .playlists: musicPlaylistsSection
                case .smartFolders: musicSmartFoldersSection
                }
            }
        }

        let baseList = list
            .tifloScreenSurface()
            .navigationTitle(LocalizedStringKey(musicPage.rawValue))
            .sheet(item: $bulkRequest) { request in
                NavigationStack { NativeMusicBulkSelectionScreen(request: request, library: library) }
            }
            .sheet(item: $playlistBulkRequest) { request in
                NavigationStack { NativeMusicPlaylistBulkScreen(request: request, library: library) }
            }
            .onReceive(network.$path) { _ in stopOnlineIfConnectionIsRestricted() }
            .onChange(of: allowCellularPlayback) { _, _ in stopOnlineIfConnectionIsRestricted() }
            .alert("Conexión", isPresented: Binding(
                get: { connectionWarning != nil }, set: { if !$0 { connectionWarning = nil } }
            )) { Button("Aceptar") { connectionWarning = nil } } message: { Text(connectionWarning ?? "") }

        let folderAlerts = baseList
            .alert("Buscar en mi biblioteca", isPresented: $showLibrarySearch) {
                TextField("Buscar canciones", text: $librarySearchDraft)
                    .accessibilityIdentifier("tiflo.music.library.search.query")
                Button("Buscar") { searchText = librarySearchDraft.trimmingCharacters(in: .whitespacesAndNewlines) }
                Button("Cancelar", role: .cancel) {}
            }
            .alert("Crear carpeta", isPresented: $showingFolderEditor) {
                TextField("Nombre de la carpeta", text: $newFolderName)
                Button("Crear") { library.addFolder(newFolderName); newFolderName = "" }
                Button("Cancelar", role: .cancel) { newFolderName = "" }
            } message: {
                Text("La carpeta será virtual y no modificará tus archivos originales.")
            }
            .alert("Crear lista de reproducción", isPresented: $showingPlaylistEditor) {
                TextField("Nombre de la lista", text: $newPlaylistName)
                Button("Crear") { library.addPlaylist(newPlaylistName); newPlaylistName = "" }
                Button("Cancelar", role: .cancel) { newPlaylistName = "" }
            } message: { Text("Puedes añadir canciones desde el menú Acciones de cada canción.") }

        let smartFolderSheet = folderAlerts
            .sheet(isPresented: $showingSmartFolderEditor) {
                NavigationStack {
                    Form {
                        TextField("Nombre de la carpeta", text: $newSmartFolderName)
                        NativeChoiceMenu(title: "Criterio de carpeta inteligente",
                            choices: MusicSmartRuleKind.allCases.map(\.label),
                            selectedIndex: Binding(
                                get: { MusicSmartRuleKind.allCases.firstIndex(of: selectedSmartRule) ?? 0 },
                                set: { index in
                                    guard MusicSmartRuleKind.allCases.indices.contains(index) else { return }
                                    selectedSmartRule = MusicSmartRuleKind.allCases[index]
                                }))
                        TextField("Valor del criterio", text: $newSmartFolderKeyword)
                        Text("Para fecha, escribe AAAA-MM-DD. Para reproducciones, escribe el número mínimo.")
                        Text("Su contenido se actualiza automáticamente al añadir o retirar canciones.")
                    }
                    .tifloScreenSurface()
                    .navigationTitle("Crear carpeta inteligente")
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("Cancelar") { showingSmartFolderEditor = false }
                        }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Crear") {
                                library.addSmartFolder(newSmartFolderName, titleContains: newSmartFolderKeyword, rule: selectedSmartRule)
                                newSmartFolderName = ""
                                newSmartFolderKeyword = ""
                                selectedSmartRule = .title
                                showingSmartFolderEditor = false
                            }
                            .disabled(newSmartFolderName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                                newSmartFolderKeyword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        }
                    }
                }
            }

        let destinationActions = smartFolderSheet
            .sheet(item: $trackDestination) { destination in
                NavigationStack {
                    List {
                        if destination.isPlaylist {
                            ForEach(library.playlists) { playlist in
                                Button(playlist.name) {
                                    if library.files.contains(where: { $0.id == destination.trackID }) {
                                        library.addToPlaylist(destination.trackID, playlistId: playlist.id)
                                    }
                                    trackDestination = nil
                                }
                            }
                        } else {
                            ForEach(library.folders) { folder in
                                Button(folder.name) {
                                    if library.files.contains(where: { $0.id == destination.trackID }) {
                                        library.assign(destination.trackID, to: folder.id)
                                    }
                                    trackDestination = nil
                                }
                            }
                        }
                    }
                    .tifloScreenSurface()
                    .navigationTitle(destination.isPlaylist ? LocalizedStringKey("Añadir a lista de reproducción") : LocalizedStringKey("Añadir a carpeta"))
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("Cancelar") { trackDestination = nil }
                        }
                    }
                }
            }

        let libraryActions = destinationActions
            .confirmationDialog("Identificar con Shazam", isPresented: Binding(
                get: { recognitionSelection != nil }, set: { if !$0 { recognitionSelection = nil } }
            ), titleVisibility: .visible) {
                Button("Identificar con Shazam") {
                    if let ids = recognitionSelection {
                        recognitionConsent = true
                        identify(ids)
                    }
                    recognitionSelection = nil
                }
                Button("Cancelar", role: .cancel) { recognitionSelection = nil }
            } message: {
                Text("Shazam consulta su catálogo mediante una firma acústica. No se modifica el archivo.")
            }
            .sheet(isPresented: Binding(
                get: { recognitionResult != nil }, set: { if !$0 { recognitionResult = nil; recognitionMatches = [] } }
            )) {
                NavigationStack {
                    List {
                        Text(recognitionResult ?? "")
                        ForEach(recognitionMatches) { result in
                            Section {
                                Text(result.fileName)
                                Text(result.match.title ?? "")
                                Text(result.match.artist ?? "")
                                if let url = result.match.appleMusicURL {
                                    Link("Apple Music", destination: url)
                                }
                            }
                        }
                    }
                    .navigationTitle("Identificación musical")
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("Cerrar") { recognitionResult = nil; recognitionMatches = [] }
                        }
                    }
                }
            }
            .alert("Editar información de la canción", isPresented: Binding(
                get: { editingTrackInformation != nil },
                set: { if !$0 { editingTrackInformation = nil } }
            )) {
                TextField("Título de la canción", text: $editedTrackTitle)
                TextField("Intérprete", text: $editedTrackArtist)
                Button("Guardar") {
                    if let file = editingTrackInformation {
                        do { try library.updateTrackInformation(file.id, title: editedTrackTitle, artist: editedTrackArtist) }
                        catch { library.error = error.localizedDescription }
                    }
                    editingTrackInformation = nil
                }
                .disabled(editedTrackTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                Button("Cancelar", role: .cancel) { editingTrackInformation = nil }
            }
            .alert("Editar género", isPresented: Binding(
                get: { editingGenreFile != nil },
                set: { if !$0 { editingGenreFile = nil } }
            )) {
                TextField("Género musical", text: $editingGenreValue)
                Button("Guardar") {
                    if let file = editingGenreFile { library.updateGenre(file.id, genre: editingGenreValue) }
                    editingGenreFile = nil
                }
                Button("Cancelar", role: .cancel) { editingGenreFile = nil }
            } message: {
                Text("Este género solo se guardará en tu biblioteca y no modificará el archivo original.")
            }
            .confirmationDialog(
                MusicLocalized.format("¿Eliminar «%@»?", pendingRemoval?.name ?? ""),
                isPresented: Binding(
                    get: { pendingRemoval != nil },
                    set: { if !$0 { pendingRemoval = nil } }),
                titleVisibility: .visible
            ) {
                Button("Eliminar de la biblioteca", role: .destructive) {
                    if let file = pendingRemoval { library.removeFromLibrary(file.id) }
                    pendingRemoval = nil
                }
                Button("Cancelar", role: .cancel) { pendingRemoval = nil }
            } message: {
                Text("La canción dejará de aparecer en Mi Música, pero no se borrará el archivo original.")
            }
            .confirmationDialog(
                MusicLocalized.format("¿Eliminar «%@»?", pendingCollectionRemoval?.name ?? ""),
                isPresented: Binding(
                    get: { pendingCollectionRemoval != nil },
                    set: { if !$0 { pendingCollectionRemoval = nil } }),
                titleVisibility: .visible
            ) {
                Button("Eliminar", role: .destructive) {
                    if let target = pendingCollectionRemoval {
                        switch target.kind {
                        case "folder": library.removeFolder(target.id)
                        case "playlist": library.removePlaylist(target.id)
                        case "smartFolder": library.removeSmartFolder(target.id)
                        default: break
                        }
                    }
                    pendingCollectionRemoval = nil
                }
                Button("Cancelar", role: .cancel) { pendingCollectionRemoval = nil }
            } message: {
                Text(MusicLocalized.message(
                    pendingCollectionRemoval?.kind == "folder"
                        ? "Solo se eliminará la carpeta virtual. Las canciones se conservarán."
                        : pendingCollectionRemoval?.kind == "smartFolder"
                            ? "Se eliminará la carpeta inteligente, pero no las canciones."
                            : "Se eliminará la lista de reproducción, pero no las canciones."))
            }

        let musicImports = libraryActions
            .fileImporter(isPresented: $isImporting, allowedContentTypes: [.audio], allowsMultipleSelection: true) { result in
                switch result {
                case .success(let urls): library.importFiles(urls)
                case .failure(let error): library.error = error.localizedDescription
                }
            }
            .fileImporter(isPresented: $isImportingFolder, allowedContentTypes: [.folder]) { result in
                switch result {
                case .success(let url): library.importFolder(url)
                case .failure(let failure): library.error = failure.localizedDescription
                }
            }

        let backupActions = musicImports
            .fileImporter(isPresented: $selectingBackupDestination, allowedContentTypes: [.folder]) { result in
                switch result {
                case .success(let url): library.chooseAutomaticBackupDestination(url)
                case .failure(let failure): library.error = failure.localizedDescription
                }
            }
            .fileExporter(isPresented: $exportingBackup, document: backupDocument, contentType: .json, defaultFilename: "MiMusica-respaldo") { result in
                if case .failure(let failure) = result { library.error = failure.localizedDescription }
            }
            .fileImporter(isPresented: $importingBackup, allowedContentTypes: [.json]) { result in
                switch result {
                case .success(let url): library.restoreIndex(url)
                case .failure(let failure): library.error = failure.localizedDescription
                }
            }

        let archiveActions = backupActions
            .sheet(item: Binding(
                get: { completeArchiveURL.map { MusicArchiveSelection(url: $0) } },
                set: { if $0 == nil { completeArchiveURL = nil } }
            )) { selection in MusicArchiveShareSheet(archiveURL: selection.url) }
            .fileImporter(isPresented: $importingCompleteBackup, allowedContentTypes: [.zip]) { result in
                switch result {
                case .success(let url): library.restoreCompleteArchive(url)
                case .failure(let failure): library.error = failure.localizedDescription
                }
            }

        return archiveActions
            .alert("Importación de música", isPresented: Binding(
                get: { library.error != nil },
                set: { if !$0 { library.error = nil } }
            )) {
                Button("Aceptar") { library.error = nil }
            } message: {
                Text(library.error ?? "")
            }
            .alert("Reproducción de música", isPresented: Binding(
                get: { player.error != nil },
                set: { if !$0 { player.error = nil } }
            )) {
                Button("Aceptar") { player.error = nil }
            } message: {
                Text(player.error ?? "")
            }
    }
}

// Punto de entrada para los audios recibidos desde la extensión Compartir.
// Importación idempotente: el UUID del manifiesto es también el ID musical.
/// The global backup service uses the same live music library as the screen.
@MainActor
enum NativeMusicBackupAdapter {
    static var readyForRestore: Bool { NativeMusicLibrary.shared.readyForGlobalRestore }
    static func prepareRestore(staging: URL, recovery: NativeBackupRecoveryBuilder? = nil) throws
        -> (NativeBackupRestoreTransaction.Step<NativeBackupManifest.Section>, [String]) {
        try NativeMusicLibrary.shared.prepareGlobalBackupRestore(staging: staging, recovery: recovery)
    }


    static func createArchive() async throws -> URL {
        try await NativeMusicLibrary.shared.createGlobalBackupArchive()
    }
}

@MainActor
enum NativeMusicSharedAudio {
    static func importFile(_ url: URL, sharingID: UUID) throws {
        try NativeMusicLibrary.shared.importSharedFile(url, sharingID: sharingID)
    }
}

/// Uses the same private portable models as the music exporter. This is a
/// read-only validation step; the legacy importer creates new UUIDs and must
/// not be called by the global restore transaction.
/// Queue position only; skipped or repeated songs are not counted as listened.
private func nativeMusicQueueProgress(_ index: Int, _ total: Int) -> String {
    let remaining = max(0, total - index)
    switch NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)) {
    case "en": return "Song \(index) of \(total). \(remaining) remaining after this song."
    case "fr": return "Morceau \(index) sur \(total). \(remaining) après ce morceau."
    case "de": return "Titel \(index) von \(total). \(remaining) weitere Titel danach."
    case "it": return "Brano \(index) di \(total). \(remaining) dopo questo brano."
    case "pt": return "Faixa \(index) de \(total). Restam \(remaining) depois desta faixa."
    default: return "Canción \(index) de \(total). Quedan \(remaining) después de esta canción."
    }
}


private struct MusicBulkSelectionRequest: Identifiable {
    let id = UUID()
    let files: [MusicLocalFile]
    let folderID: UUID?
}

@MainActor
private struct NativeMusicBulkSelectionScreen: View {
    let request: MusicBulkSelectionRequest
    @ObservedObject var library: NativeMusicLibrary
    @ObservedObject private var player = NativeMusicPlayer.shared
    @ObservedObject private var mixedQueue = NativeMixedMusicQueue.shared
    @Environment(\.dismiss) private var dismiss
    @State private var ids: Set<UUID> = []
    @State private var pending: Set<UUID> = []
    @State private var folderOnly = false
    @State private var deleteCopies = false
    @State private var confirm = false
    @State private var result: String?
    private var canRemoveLibrary: Bool {
        player.currentName.isEmpty && mixedQueue.entries.isEmpty
    }

    var body: some View {
        List {
            Section {
                Text(nativeMusicBulkLabel(2) + ": \(ids.count)")
                Button { ids = Set(request.files.map(\.id)) } label: { Text(nativeMusicBulkLabel(3)) }
                Button { ids = [] } label: { Text(nativeMusicBulkLabel(4)) }
                if request.folderID != nil {
                    Button { pending = ids; folderOnly = true; deleteCopies = false; confirm = true }
                    label: { Text(nativeMusicBulkLabel(5)) }
                    .disabled(ids.isEmpty)
                }
                Button(role: .destructive) { pending = ids; folderOnly = false; deleteCopies = false; confirm = true }
                label: { Text(nativeMusicBulkLabel(6)) }
                .disabled(ids.isEmpty || !canRemoveLibrary)
                Button(role: .destructive) { pending = ids; folderOnly = false; deleteCopies = true; confirm = true }
                label: { Text(nativeMusicBulkLabel(12)) }
                .disabled(ids.isEmpty || !canRemoveLibrary)
                if !canRemoveLibrary { Text(nativeMusicBulkLabel(9)) }
            }
            ForEach(request.files.filter { file in library.files.contains { $0.id == file.id } }) { file in
                Toggle(isOn: Binding(get: { ids.contains(file.id) }, set: { checked in
                    if checked { ids.insert(file.id) } else { ids.remove(file.id) }
                })) { Text(file.name) }
            }
        }
        .navigationTitle(nativeMusicBulkLabel(0))
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button { dismiss() } label: { Text(nativeMusicBulkLabel(1)) }
            }
        }
        .confirmationDialog(nativeMusicBulkLabel(deleteCopies ? 12 : (folderOnly ? 5 : 6)) + ": \(pending.count)",
                            isPresented: $confirm, titleVisibility: .visible) {
            Button(role: .destructive) {
                do {
                    if deleteCopies {
                        let value = try library.removePrivateCopies(pending)
                        result = nativeMusicBulkLabel(10) + ": \(value.removed). " + nativeMusicBulkLabel(14) + ": \(value.bytes). " + nativeMusicBulkLabel(15) + ": \(value.skipped). " + nativeMusicBulkLabel(16) + ": \(value.failed)"
                    } else {
                        let count = try library.removeSelected(pending, folderID: folderOnly ? request.folderID : nil)
                        result = nativeMusicBulkLabel(10) + ": \(count) / \(pending.count)"
                    }
                    ids = []
                } catch { result = error.localizedDescription }
                pending = []
            } label: { Text(nativeMusicBulkLabel(deleteCopies ? 12 : (folderOnly ? 5 : 6))) }
            Button("Cancelar", role: .cancel) { pending = [] }
        } message: { Text(nativeMusicBulkLabel(deleteCopies ? 13 : (folderOnly ? 8 : 7))) }
        .alert("Resultado", isPresented: Binding(get: { result != nil }, set: { if !$0 { result = nil } })) {
            Button("Aceptar") { result = nil; dismiss() }
        } message: { Text(result ?? "") }
    }
}

private func nativeMusicBulkLabel(_ key: Int) -> String {
    let code = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
    let index = ["es","en","fr","de","it","pt"].firstIndex(of: code) ?? 0
    return [
        ["Seleccionar varias canciones","Select multiple songs","Sélectionner plusieurs morceaux","Mehrere Titel auswählen","Seleziona più brani","Selecionar várias faixas"],
        ["Terminar selección","Finish selection","Terminer la sélection","Auswahl beenden","Termina selezione","Terminar seleção"],
        ["Seleccionadas","Selected","Sélectionnés","Ausgewählt","Selezionati","Selecionadas"],
        ["Seleccionar todas las visibles","Select all visible","Tout sélectionner","Alle sichtbaren auswählen","Seleziona tutti i visibili","Selecionar todas as visíveis"],
        ["Deseleccionar todas","Deselect all","Tout désélectionner","Auswahl aufheben","Deseleziona tutti","Desmarcar todas"],
        ["Quitar de esta carpeta","Remove from this folder","Retirer de ce dossier","Aus diesem Ordner entfernen","Rimuovi da questa cartella","Remover desta pasta"],
        ["Eliminar de la biblioteca","Remove from library","Retirer de la bibliothèque","Aus Bibliothek entfernen","Rimuovi dalla libreria","Remover da biblioteca"],
        ["Se quitarán los registros seleccionados de la biblioteca y sus listas y carpetas. No se borrarán los archivos.","Selected library records and their list and folder references will be removed. Files will not be deleted.","Les entrées sélectionnées et leurs références seront retirées. Les fichiers seront conservés.","Die ausgewählten Bibliothekseinträge und Verweise werden entfernt. Dateien bleiben erhalten.","Saranno rimosse le voci selezionate e i riferimenti. I file non saranno eliminati.","Os registos selecionados e as referências serão removidos. Os ficheiros serão mantidos."],
        ["Solo se quitarán de esta carpeta virtual.","Only this virtual folder membership will be removed.","Seuls les liens de ce dossier virtuel seront retirés.","Nur die Zuordnung zu diesem virtuellen Ordner wird entfernt.","Saranno rimossi solo da questa cartella virtuale.","Serão removidas apenas desta pasta virtual."],
        ["Detén la reproducción para eliminar de la biblioteca.","Stop playback to remove from the library.","Arrêtez la lecture pour retirer de la bibliothèque.","Beende die Wiedergabe zum Entfernen aus der Bibliothek.","Interrompi la riproduzione per rimuovere dalla libreria.","Pare a reprodução para remover da biblioteca."],
        ["Eliminadas","Removed","Retirés","Entfernt","Rimossi","Removidas"],
        ["Solo se quitarán las posiciones seleccionadas de esta lista. Se conservan las canciones y sus archivos.","Only the selected playlist occurrences are removed. Songs and files are kept.","Seules les occurrences sélectionnées de cette liste seront retirées. Les fichiers sont conservés.","Nur ausgewählte Einträge dieser Liste werden entfernt. Titel und Dateien bleiben erhalten.","Saranno rimosse solo le occorrenze selezionate dalla lista. I brani e i file saranno conservati.","Serão removidas apenas as ocorrências selecionadas desta lista. As faixas e ficheiros serão mantidos."],
        ["Eliminar copias privadas","Delete private copies","Supprimer les copies privées","Private Kopien löschen","Elimina copie private","Eliminar cópias privadas"],
        ["Se borrarán definitivamente las copias privadas seleccionadas y sus registros. Se conservarán los originales externos. Las copias compartidas se omitirán.","Selected private copies and their records will be permanently deleted. External originals and shared copies are kept.","Les copies privées et leurs entrées seront supprimées définitivement. Les originaux externes et les copies partagées sont conservés.","Ausgewählte private Kopien und Einträge werden endgültig gelöscht. Externe Originale und geteilte Kopien bleiben erhalten.","Le copie private e i relativi record saranno eliminati definitivamente. Originali esterni e copie condivise restano.","As cópias privadas e os registos serão eliminados definitivamente. Originais externos e cópias partilhadas serão mantidos."],
        ["Bytes de archivos eliminados","Deleted file bytes","Octets supprimés","Gelöschte Dateibytes","Byte dei file eliminati","Bytes dos ficheiros eliminados"],
        ["Omitidas","Skipped","Ignorées","Übersprungen","Saltate","Ignoradas"],
        ["Errores","Errors","Erreurs","Fehler","Errori","Erros"],
        ["Quitar de la lista","Remove from playlist","Retirer de la liste","Aus Wiedergabeliste entfernen","Rimuovi dalla playlist","Remover da lista"]
    ][key][index]
}


private func nativeMusicAddedOrderLabel() -> String {
    switch NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)) {
    case "en": return "Order added"
    case "fr": return "Ordre d’ajout"
    case "de": return "Reihenfolge des Hinzufügens"
    case "it": return "Ordine di aggiunta"
    case "pt": return "Ordem de adição"
    default: return "Orden de incorporación"
    }
}

private func nativeMusicOrderLabel() -> String {
    switch NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)) {
    case "en": return "Playback order"
    case "fr": return "Ordre de lecture"
    case "de": return "Wiedergabereihenfolge"
    case "it": return "Ordine di riproduzione"
    case "pt": return "Ordem de reprodução"
    default: return "Orden de reproducción"
    }
}


private struct MusicPlaylistBulkRequest: Identifiable {
    let id: UUID
    let entries: [MusicPlaylistEntry]
}

@MainActor
private struct NativeMusicPlaylistBulkScreen: View {
    let request: MusicPlaylistBulkRequest
    @ObservedObject var library: NativeMusicLibrary
    @ObservedObject private var player = NativeMusicPlayer.shared
    @ObservedObject private var queue = NativeMixedMusicQueue.shared
    @Environment(\.dismiss) private var dismiss
    @State private var ids: Set<UUID> = []
    @State private var confirmed: Set<UUID> = []
    @State private var confirm = false
    @State private var result: String?
    var body: some View {
        List {
            Text(nativeMusicBulkLabel(2) + ": \(ids.count)")
            Button { ids = Set(request.entries.map(\.id)) } label: { Text(nativeMusicBulkLabel(3)) }
            Button { ids = [] } label: { Text(nativeMusicBulkLabel(4)) }
            Button(role: .destructive) { confirmed = ids; confirm = true }
            label: { Text(nativeMusicBulkLabel(17)) }
            .disabled(ids.isEmpty || !player.currentName.isEmpty || !queue.entries.isEmpty)
            ForEach(Array(request.entries.enumerated()), id: \.element.id) { index, entry in
                Toggle(isOn: Binding(get: { ids.contains(entry.id) }, set: { checked in
                    if checked { ids.insert(entry.id) } else { ids.remove(entry.id) }
                })) { Text("\(index + 1). \(entry.title)") }
            }
        }
        .navigationTitle(nativeMusicBulkLabel(0))
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button { dismiss() } label: { Text(nativeMusicBulkLabel(1)) } } }
        .confirmationDialog(nativeMusicBulkLabel(17) + ": \(confirmed.count)", isPresented: $confirm, titleVisibility: .visible) {
            Button(role: .destructive) {
                do {
                    let count = try library.removePlaylistEntries(playlistID: request.id, entryIDs: confirmed)
                    result = nativeMusicBulkLabel(10) + ": \(count)"
                } catch { result = error.localizedDescription }
            } label: { Text(nativeMusicBulkLabel(17)) }
            Button("Cancelar", role: .cancel) {}
        } message: { Text(nativeMusicBulkLabel(11)) }
        .alert("Resultado", isPresented: Binding(get: { result != nil }, set: { if !$0 { result = nil } })) {
            Button("Aceptar") { result = nil; dismiss() }
        } message: { Text(result ?? "") }
    }
}

enum NativeMusicBackupValidation {
    static func validate(data: Data, mediaPaths: Set<String>) throws {
        let backup = try JSONDecoder().decode(MusicIndexBackup.self, from: data)
        let tracks = backup.catalog.tracks
        let trackIDs = Set(tracks.keys)
        let allowed = Set(["mp3", "m4a", "m4b", "aac", "wav", "aif", "aiff", "caf", "flac", "ogg"])
        func validIDs(_ ids: [String]) -> Bool {
            let parsed = ids.compactMap { UUID(uuidString: $0) }
            return parsed.count == ids.count && Set(parsed).count == ids.count
        }
        guard backup.format == "tifloacosta-mi-musica", backup.version == 1,
              backup.catalog.version == 1, backup.includesAudioFiles,
              validIDs(Array(trackIDs)), validIDs(backup.folders.map(\.id)),
              validIDs(backup.playlists.map(\.id)), validIDs(backup.smartFolders.map(\.id))
        else { throw CocoaError(.fileReadCorruptFile) }
        var expected = Set<String>()
        for (id, track) in tracks {
            try Task.checkCancellation()
            guard id == track.id, track.locations.count == 1,
                  let location = track.locations.first, location.provider == "archive",
                  (track.playCount ?? 0) >= 0 else { throw CocoaError(.fileReadCorruptFile) }
            let ext = (location.remoteId as NSString).pathExtension
            guard allowed.contains(ext), location.remoteId == "audio/" + id + "." + ext,
                  expected.insert(location.remoteId).inserted else {
                throw CocoaError(.fileReadCorruptFile)
            }
        }
        guard expected == mediaPaths else { throw CocoaError(.fileReadCorruptFile) }
        for folder in backup.folders {
            guard Set(folder.trackIds).isSubset(of: trackIDs) else { throw CocoaError(.fileReadCorruptFile) }
        }
        for playlist in backup.playlists {
            guard Set(playlist.trackIds).isSubset(of: trackIDs) else { throw CocoaError(.fileReadCorruptFile) }
            if let entries = playlist.orderedEntries {
                guard Set(entries.map(\.id)).count == entries.count else { throw CocoaError(.fileReadCorruptFile) }
                for entry in entries {
                    if entry.provider == .local {
                        guard let local = entry.localId, trackIDs.contains(local.uuidString) else {
                            throw CocoaError(.fileReadCorruptFile)
                        }
                    } else {
                        guard let remote = entry.appleMusicSongId,
                              NativeBackupReferencePolicy.eligibleID(remote) else {
                            throw CocoaError(.fileReadCorruptFile)
                        }
                    }
                }
            }
        }
        // Audio profile payloads and smart-folder rules are decoded and
        // range-checked by their eventual apply adapters before persistence.
    }
}
