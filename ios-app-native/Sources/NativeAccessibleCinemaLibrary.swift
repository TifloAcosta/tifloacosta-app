import Foundation
import SwiftUI
import AVFoundation
import MediaPlayer
import UniformTypeIdentifiers
import CryptoKit

/// Files added by the user for private playback. No third-party audiovisual
/// catalogue is copied or redistributed by the app.
struct NativeCinemaLocalItem: Codable, Hashable, Identifiable {
    let id: UUID
    let title: String
    let storedName: String
    let language: AccessibleCinemaLanguage
    let kind: AccessibleCinemaKind
    var lastSeconds: Double
    let importedAt: Date
    var contentDigest: String? = nil
    // Private provider download; never included in a portable personal backup.
    var providerKey: String? = nil

    /// Video and audio share playback progress but only video needs a layer.
    var isVideoFile: Bool {
        ["mp4", "m4v", "mov"].contains(
            URL(fileURLWithPath: storedName).pathExtension.lowercased())
    }
}

enum NativeCinemaLocalError: LocalizedError {
    case unsupported
    case oversized
    case missing
    case invalidFile

    var errorDescription: String? {
        switch self {
        case .unsupported: MusicLocalized.message("Elige un archivo de audio o vídeo compatible.")
        case .oversized: MusicLocalized.message("El archivo supera el tamaño máximo permitido de 2 GB.")
        case .missing: MusicLocalized.message("El archivo ya no está disponible en la biblioteca.")
        case .invalidFile: MusicLocalized.message("No se puede importar este archivo.")
        }
    }
}

struct NativeCinemaPersonalFolder: Codable, Identifiable {
    let id: UUID
    var name: String
    var itemIDs: [UUID]
}

/// Metadata is stored independently of TifloLector and Mi música.
/// Audio is copied only after a file is explicitly chosen through Files.
@MainActor
final class NativeCinemaLocalLibrary: ObservableObject {
    static let shared = NativeCinemaLocalLibrary()
    @Published private(set) var items: [NativeCinemaLocalItem] = []
    @Published private(set) var personalFolders: [NativeCinemaPersonalFolder] = []
    private var importingOwned = false
    @Published private(set) var providerProgress: Int? = nil
    @Published private(set) var providerDownloadKey: String? = nil
    private static let folderKey = "native-cinema-personal-folders-v1"

    private static var directory: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("TifloCinemaPersonal", isDirectory: true)
    }
    private static var providerDirectory: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("TifloCinemaAudiocinemateca", isDirectory: true)
    }
    private static var indexURL: URL {
        directory.appendingPathComponent("catalogo-personal.json")
    }
    private static let allowedExtensions: Set<String> = [
        "mp3", "m4a", "m4b", "aac", "wav", "aif", "aiff", "caf",
        "flac", "mp4", "m4v", "mov"
    ]
    private static let maximumFileSize: Int64 = 2_000_000_000

    init() {
        if let data = UserDefaults.standard.data(forKey: Self.folderKey),
           let saved = try? JSONDecoder().decode([NativeCinemaPersonalFolder].self, from: data) { personalFolders = saved }
        try? FileManager.default.createDirectory(
            at: Self.directory, withIntermediateDirectories: true)
        if let bytes = try? Data(contentsOf: Self.indexURL),
           let saved = try? JSONDecoder().decode([NativeCinemaLocalItem].self, from: bytes) {
            items = saved.filter {
                FileManager.default.fileExists(
                    atPath: ($0.providerKey == nil ? Self.directory : Self.providerDirectory).appendingPathComponent($0.storedName).path)
            }
        }
    }

    func fileURL(for item: NativeCinemaLocalItem) -> URL? {
        let ext = URL(fileURLWithPath: item.storedName).pathExtension.lowercased()
        guard Self.allowedExtensions.contains(ext), item.storedName == item.id.uuidString + "." + ext else { return nil }
        let root = item.providerKey == nil ? Self.directory : Self.providerDirectory
        let url = root.appendingPathComponent(item.storedName)
        guard url.resolvingSymlinksInPath() == root.resolvingSymlinksInPath().appendingPathComponent(item.storedName),
              let values = try? url.resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey]),
              values.isRegularFile == true, values.isSymbolicLink != true else { return nil }
        return url
    }

    @discardableResult
    func importAudio(from url: URL, language: AccessibleCinemaLanguage,
                     kind: AccessibleCinemaKind) throws -> NativeCinemaLocalItem {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let ext = url.pathExtension.lowercased()
        guard Self.allowedExtensions.contains(ext) else {
            throw NativeCinemaLocalError.unsupported
        }
        let properties = try url.resourceValues(
            forKeys: [.isRegularFileKey, .isSymbolicLinkKey, .fileSizeKey])
        guard properties.isRegularFile == true, properties.isSymbolicLink != true else {
            throw NativeCinemaLocalError.invalidFile
        }
        if Int64(properties.fileSize ?? 0) > Self.maximumFileSize {
            throw NativeCinemaLocalError.oversized
        }

        let id = UUID()
        let filename = id.uuidString + "." + ext
        let destination = Self.directory.appendingPathComponent(filename)
        try FileManager.default.copyItem(at: url, to: destination)

        let item = NativeCinemaLocalItem(
            id: id,
            title: url.deletingPathExtension().lastPathComponent,
            storedName: filename,
            language: language,
            kind: kind,
            lastSeconds: 0,
            importedAt: .now
        )
        do {
            try persist(items + [item])
            items.append(item)
            return item
        } catch {
            try? FileManager.default.removeItem(at: destination)
            throw error
        }
    }

    private func persistFolders(_ folders: [NativeCinemaPersonalFolder]) throws {
        let data = try JSONEncoder().encode(folders)
        UserDefaults.standard.set(data, forKey: Self.folderKey)
        personalFolders = folders
    }

    @discardableResult
    func createPersonalFolder(_ name: String) throws -> UUID {
        let clean = String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(150))
        guard !clean.isEmpty else { throw NativeCinemaLocalError.invalidFile }
        let folder = NativeCinemaPersonalFolder(id: UUID(), name: clean, itemIDs: [])
        try persistFolders(personalFolders + [folder])
        return folder.id
    }

    func renamePersonalFolder(_ id: UUID, name: String) throws {
        let clean = String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(150))
        guard !clean.isEmpty, let index = personalFolders.firstIndex(where: { $0.id == id }) else { throw NativeCinemaLocalError.invalidFile }
        var updated = personalFolders
        updated[index].name = clean
        try persistFolders(updated)
    }

    func removePersonalFolder(_ id: UUID) throws {
        // Virtual folder only; media and favorites stay intact.
        try persistFolders(personalFolders.filter { $0.id != id })
    }

    func movePersonalItem(_ id: UUID, folderID: UUID?) throws {
        guard items.contains(where: { $0.id == id }),
              folderID == nil || personalFolders.contains(where: { $0.id == folderID }) else { throw NativeCinemaLocalError.missing }
        var updated = personalFolders
        for index in updated.indices {
            updated[index].itemIDs.removeAll { $0 == id }
            if updated[index].id == folderID { updated[index].itemIDs.append(id) }
        }
        try persistFolders(updated)
    }

    /// Explicit user-selected media only. Copy and hash on a utility task;
    /// incomplete files never enter the catalogue.
    func importOwned(from url: URL, folderID: UUID?, language: AccessibleCinemaLanguage, kind: AccessibleCinemaKind) async throws -> Bool {
        guard !importingOwned else { throw NativeCinemaLocalError.invalidFile }
        importingOwned = true
        defer { importingOwned = false }
        let ext = url.pathExtension.lowercased()
        guard Self.allowedExtensions.contains(ext) else { throw NativeCinemaLocalError.unsupported }
        let id = UUID()
        let root = Self.directory
        let maximum = Self.maximumFileSize
        let filename = id.uuidString + "." + ext
        let destination = root.appendingPathComponent(filename)
        let temporary = root.appendingPathComponent(id.uuidString + ".part")
        NativeTemporaryCache.shared.claim(temporary)
        defer { NativeTemporaryCache.shared.release(temporary) }
        let worker = Task.detached(priority: .utility) { () throws -> String in
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            let values = try url.resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey, .fileSizeKey])
            guard values.isRegularFile == true, values.isSymbolicLink != true,
                  let expected = values.fileSize, expected > 0 else { throw NativeCinemaLocalError.invalidFile }
            guard Int64(expected) <= maximum else { throw NativeCinemaLocalError.oversized }
            let capacity = try? root.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]).volumeAvailableCapacityForImportantUsage
            guard capacity.map({ $0 >= Int64(expected) }) != false else { throw CocoaError(.fileWriteOutOfSpace) }
            let manager = FileManager.default
            guard manager.createFile(atPath: temporary.path, contents: nil) else { throw NativeCinemaLocalError.invalidFile }
            let input = try FileHandle(forReadingFrom: url)
            defer { try? input.close() }
            let output = try FileHandle(forWritingTo: temporary)
            defer { try? output.close() }
            var hash = SHA256()
            var size: Int64 = 0
            while true {
                try Task.checkCancellation()
                guard let chunk = try input.read(upToCount: 65536), !chunk.isEmpty else { break }
                size += Int64(chunk.count)
                guard size <= maximum else { throw NativeCinemaLocalError.oversized }
                try output.write(contentsOf: chunk)
                hash.update(data: chunk)
            }
            guard size == Int64(expected) else { throw NativeCinemaLocalError.invalidFile }
            try output.synchronize()
            return hash.finalize().map { String(format: "%02x", $0) }.joined()
        }
        defer { try? FileManager.default.removeItem(at: temporary) }
        let digest = try await withTaskCancellationHandler { try await worker.value } onCancel: { worker.cancel() }
        try Task.checkCancellation()
        if items.contains(where: { $0.providerKey == nil && $0.contentDigest == digest && fileURL(for: $0) != nil }) { return false }
        try FileManager.default.moveItem(at: temporary, to: destination)
        var item = NativeCinemaLocalItem(id: id, title: url.deletingPathExtension().lastPathComponent,
            storedName: filename, language: language, kind: kind, lastSeconds: 0, importedAt: .now)
        item.contentDigest = digest
        do {
            try persist(items + [item])
            items.append(item)
        } catch { try? FileManager.default.removeItem(at: destination); throw error }
        if let folderID { try movePersonalItem(id, folderID: folderID) }
        return true
    }

    static func audescCopyKey(_ hit: NativeCinemaDriveSearchHit) -> String {
        "audesc:" + hit.sourceID + ":" + NativeCinemaRecent.digest(hit.entry.id)
    }

    /// The publisher allows individual private copies. Preserve provider
    /// identity and exclude these files from portable backups, as with other
    /// downloaded provider media.
    func downloadAudesc(_ hit: NativeCinemaDriveSearchHit, allowsCellular: Bool) async throws -> Bool {
        guard ["audesc-es", "audesc-latino"].contains(hit.sourceID),
              providerDownloadKey == nil else { throw NativeCinemaLocalError.invalidFile }
        let key = Self.audescCopyKey(hit)
        if downloadedProviderItem(key) != nil { return false }
        guard NativeMusicConnectionPolicy.shared.canDownload(allowCellular: allowsCellular) else {
            throw URLError(.dataNotAllowed)
        }
        providerDownloadKey = key
        defer { providerDownloadKey = nil; providerProgress = nil }
        let file = try await NativeCinemaPublicDrive().downloadAuthorizedCopy(hit, allowsCellular: allowsCellular)
        defer { try? FileManager.default.removeItem(at: file.deletingLastPathComponent()) }
        let ext = file.pathExtension.lowercased()
        guard Self.allowedExtensions.contains(ext) else { throw NativeCinemaLocalError.unsupported }
        let duration = try await AVURLAsset(url: file).load(.duration).seconds
        guard duration.isFinite, duration > 0 else { throw NativeCinemaLocalError.invalidFile }
        let worker = Task.detached(priority: .utility) { () throws -> String in
            let input = try FileHandle(forReadingFrom: file)
            defer { try? input.close() }
            var hash = SHA256()
            while let chunk = try input.read(upToCount: 65536), !chunk.isEmpty {
                try Task.checkCancellation()
                hash.update(data: chunk)
            }
            return hash.finalize().map { String(format: "%02x", $0) }.joined()
        }
        let digest = try await withTaskCancellationHandler { try await worker.value } onCancel: { worker.cancel() }
        try Task.checkCancellation()
        var root = Self.providerDirectory
        let manager = FileManager.default
        try manager.createDirectory(at: root, withIntermediateDirectories: true)
        var exclusion = URLResourceValues()
        exclusion.isExcludedFromBackup = true
        try root.setResourceValues(exclusion)
        let id = UUID()
        let filename = id.uuidString + "." + ext
        let destination = root.appendingPathComponent(filename)
        var item = NativeCinemaLocalItem(id: id, title: hit.entry.name, storedName: filename,
            language: hit.sourceID == "audesc-es" ? .spain : .latino, kind: .film,
            lastSeconds: 0, importedAt: .now)
        item.providerKey = key
        item.contentDigest = digest
        try manager.moveItem(at: file, to: destination)
        do { try persist(items + [item]); items.append(item) }
        catch { try? manager.removeItem(at: destination); throw error }
        return true
    }

    func downloadedProviderItem(_ key: String) -> NativeCinemaLocalItem? {
        items.first { $0.providerKey == key && fileURL(for: $0) != nil }
    }

    /// One explicitly requested part, private device storage, no export.
    func downloadAudiocinemateca(entry: NativeAudiocinematecaCatalogueIndex.Entry,
                                part: NativeAudiocinematecaCatalogueIndex.Part,
                                key: String, allowsCellular: Bool) async throws -> Bool {
        guard providerDownloadKey == nil,
              entry.parts.contains(where: { $0.id == part.id && $0.url == part.url }),
              NativeAudiocinematecaCatalogueIndex.mediaURL(part.url.absoluteString) == part.url,
              let account = NativeAudiocinematecaCredentials.load(),
              !account.username.isEmpty, !account.username.contains(":"), !account.password.isEmpty else {
            throw NativeAudiocinematecaCatalogueError.invalidAccount
        }
        let identity = entry.id + ":" + (part.season ?? "") + ":" + part.number + ":" + part.url.absoluteString
        let expectedKey = "audiocinemateca:" + SHA256.hash(data: Data(identity.utf8)).map { String(format: "%02x", $0) }.joined()
        guard key == expectedKey else { throw NativeCinemaLocalError.invalidFile }
        let title = ([entry.title, part.season ?? "", entry.parts.count > 1 ? part.number : "", part.title])
            .filter { !$0.isEmpty }.joined(separator: " — ")
        return try await downloadProvider(url: part.url, key: key, title: title, fileExtension: "mp3",
            language: entry.languageCode == "2" ? .latino : .spain,
            kind: entry.category == "series" ? .series : (entry.category == "documentales" ? .documentary : .film),
            account: account, allowsCellular: allowsCellular)
    }

    func downloadTapeTerritory(film: NativeTapeTerritoryCatalogue.Film, allowsCellular: Bool) async throws -> Bool {
        let key = "tape-territory:" + NativeCinemaRecent.digest(film.slug)
        if downloadedProviderItem(key) != nil { return false }
        guard providerDownloadKey == nil, let url = try await film.describedDownload(allowsCellular: allowsCellular) else {
            throw NativeCinemaLocalError.invalidFile
        }
        return try await downloadProvider(url: url, key: key, title: film.title, fileExtension: "m4a",
            language: .english, kind: .film, account: nil, allowsCellular: allowsCellular)
    }

    private func downloadProvider(url: URL, key: String, title: String, fileExtension: String,
                                  language: AccessibleCinemaLanguage, kind: AccessibleCinemaKind,
                                  account: NativeAudiocinematecaCredentials.Account?, allowsCellular: Bool) async throws -> Bool {
        guard providerDownloadKey == nil, ["mp3","m4a"].contains(fileExtension) else { throw NativeCinemaLocalError.invalidFile }
        if downloadedProviderItem(key) != nil { return false }
        providerDownloadKey = key
        providerProgress = 0
        defer { providerDownloadKey = nil; providerProgress = nil }

        var root = Self.providerDirectory
        let manager = FileManager.default
        try manager.createDirectory(at: root, withIntermediateDirectories: true)
        var exclusion = URLResourceValues()
        exclusion.isExcludedFromBackup = true
        try root.setResourceValues(exclusion)
        let id = UUID()
        let filename = id.uuidString + "." + fileExtension
        let destination = root.appendingPathComponent(filename)
        let temporary = root.appendingPathComponent(id.uuidString + ".part." + fileExtension)
        NativeTemporaryCache.shared.claim(temporary)
        defer { NativeTemporaryCache.shared.release(temporary) }
        let configuration = URLSessionConfiguration.ephemeral
        configuration.httpShouldSetCookies = false
        configuration.urlCredentialStorage = nil
        configuration.urlCache = nil
        configuration.allowsCellularAccess = allowsCellular
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        let session = URLSession(configuration: configuration, delegate: NativeCinemaDownloadNoRedirect(), delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        guard manager.createFile(atPath: temporary.path, contents: nil) else { throw NativeCinemaLocalError.invalidFile }
        let handle = try FileHandle(forWritingTo: temporary)
        defer { try? handle.close() }
        var expected: Int64 = -1
        var size: Int64 = 0
        var validator: String?
        var retries = 0
        var hash = SHA256()
        while expected < 0 || size < expected {
            try Task.checkCancellation()
            if let account {
                guard let current = NativeAudiocinematecaCredentials.load(),
                      current.username == account.username, current.password == account.password else { throw NativeAudiocinematecaCatalogueError.invalidAccount }
            }
            var request = URLRequest(url: url)
            request.timeoutInterval = 30
            request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
            if let account { request.setValue("Basic " + Data((account.username + ":" + account.password).utf8).base64EncodedString(), forHTTPHeaderField: "Authorization") }
            let offset = size
            if offset > 0 {
                guard let validator, expected > offset else { throw NativeCinemaLocalError.invalidFile }
                request.setValue("bytes=\(offset)-", forHTTPHeaderField: "Range")
                request.setValue(validator, forHTTPHeaderField: "If-Range")
            }
            do {
                let (bytes,response) = try await session.bytes(for: request)
                guard let http = response as? HTTPURLResponse, http.url == url,
                      let mime = http.mimeType?.lowercased(), mime.hasPrefix("audio/") || mime == "application/octet-stream" else {
                    throw NativeAudiocinematecaCatalogueError.invalidResponse
                }
                if offset == 0 {
                    guard http.statusCode == 200, http.expectedContentLength > 0,
                          http.expectedContentLength <= Self.maximumFileSize else {
                        throw NativeAudiocinematecaCatalogueError.invalidResponse
                    }
                    expected = http.expectedContentLength
                    if let tag = http.value(forHTTPHeaderField: "ETag"),
                       tag.hasPrefix("\""), tag.hasSuffix("\""), tag.count <= 512 { validator = tag }
                    if let capacity = try? root.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]).volumeAvailableCapacityForImportantUsage,
                       capacity < expected { throw CocoaError(.fileWriteOutOfSpace) }
                } else {
                    guard http.statusCode == 206,
                          http.value(forHTTPHeaderField: "ETag") == validator,
                          http.value(forHTTPHeaderField: "Content-Range") == "bytes \(offset)-\(expected - 1)/\(expected)",
                          http.expectedContentLength == expected - offset,
                          try handle.offset() == UInt64(offset) else {
                        throw NativeAudiocinematecaCatalogueError.invalidResponse
                    }
                }
                var buffer = Data()
                buffer.reserveCapacity(65536)
                for try await byte in bytes {
                    guard size + Int64(buffer.count) < expected else { throw NativeCinemaLocalError.invalidFile }
                    buffer.append(byte)
                    if buffer.count == 65536 {
                        try Task.checkCancellation()
                        try handle.write(contentsOf: buffer)
                        hash.update(data: buffer)
                        size += Int64(buffer.count)
                        buffer.removeAll(keepingCapacity: true)
                        let percent = Int(size * 100 / expected)
                        if providerProgress != percent { providerProgress = percent }
                    }
                }
                try Task.checkCancellation()
                try handle.write(contentsOf: buffer)
                hash.update(data: buffer)
                size += Int64(buffer.count)
                if size != expected { throw URLError(.networkConnectionLost) }
            } catch let error as URLError {
                try Task.checkCancellation()
                // Resume from the last committed byte, not the unflushed buffer.
                guard [.networkConnectionLost,.timedOut,.notConnectedToInternet].contains(error.code),
                      retries < 2, validator != nil, size > 0, size < expected,
                      try handle.offset() == UInt64(size) else { throw error }
                retries += 1
                try await Task.sleep(for: .milliseconds(750 * retries))
            }
        }
        try Task.checkCancellation()
        guard size == expected else { throw NativeCinemaLocalError.invalidFile }
        try handle.synchronize()
        let duration = try await AVURLAsset(url: temporary).load(.duration).seconds
        guard duration.isFinite, duration > 0 else { throw NativeCinemaLocalError.invalidFile }
        if let account {
            guard let current = NativeAudiocinematecaCredentials.load(), current.username == account.username, current.password == account.password else { throw NativeCinemaLocalError.invalidFile }
        }
        try Task.checkCancellation()
        var item = NativeCinemaLocalItem(id: id, title: title, storedName: filename,
            language: language, kind: kind,
            lastSeconds: 0, importedAt: .now)
        item.providerKey = key
        item.contentDigest = hash.finalize().map { String(format: "%02x", $0) }.joined()
        try manager.moveItem(at: temporary, to: destination)
        do { try persist(items + [item]); items.append(item) }
        catch { try? manager.removeItem(at: destination); throw error }
        providerProgress = 100
        return true
    }

    func personalSize(_ item: NativeCinemaLocalItem) -> Int64 {
        guard let url = fileURL(for: item) else { return 0 }
        return Int64((try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
    }

    func removeOwnedCopies(_ ids: Set<UUID>) -> (removed: Int, bytes: Int64, failed: Int) {
        var count = 0
        var bytes: Int64 = 0
        var failed = 0
        guard !importingOwned else { return (0,0,ids.count) }
        for id in ids {
            guard NativeCinemaAudioPlayer.shared.currentID != id,
                  let item = items.first(where: { $0.id == id }), fileURL(for: item) != nil else { failed += 1; continue }
            let size = personalSize(item)
            do {
                try remove(item)
                NativeCinemaRecentStore.shared.removeDeletedPersonal(id.uuidString)
                count += 1; bytes += size
            } catch { failed += 1 }
        }
        return (count,bytes,failed)
    }

    func savePosition(_ seconds: Double, for id: UUID) {
        guard seconds.isFinite, seconds >= 0,
              let index = items.firstIndex(where: { $0.id == id }),
              items[index].lastSeconds != seconds else { return }
        // The caller already batches periodic saves. Forced pause/close saves
        // must retain fractional seconds rather than losing up to 0.99 s.
        var updated = items
        updated[index].lastSeconds = seconds
        guard (try? persist(updated)) != nil else { return }
        items = updated
    }

    func remove(_ item: NativeCinemaLocalItem) throws {
        guard items.contains(where: { $0.id == item.id }),
              let url = fileURL(for: item) else { throw NativeCinemaLocalError.missing }
        let previous = items
        let updated = items.filter { $0.id != item.id }
        try persist(updated)
        items = updated
        do { try FileManager.default.removeItem(at: url) }
        catch {
            if (try? persist(previous)) != nil { items = previous }
            throw error
        }
        var folders = personalFolders
        for index in folders.indices { folders[index].itemIDs.removeAll { $0 == item.id } }
        try? persistFolders(folders)
    }

    /// Back up only user-imported works, never provider downloads or credentials.

    /// Merge personal files and history, keeping all existing identities.
    func prepareGlobalBackupRestore(staging: URL, recovery: NativeBackupRecoveryBuilder? = nil) throws
        -> (NativeBackupRestoreTransaction.Step<NativeBackupManifest.Section>, Int) {
        let decoder = JSONDecoder()
        let incoming = try decoder.decode([NativeCinemaLocalItem].self,
            from: Data(contentsOf: staging.appendingPathComponent("catalogo-personal.json")))
        guard incoming.allSatisfy({ $0.providerKey == nil }) else { throw NativeCinemaLocalError.invalidFile }
        let history = try decoder.decode([NativeCinemaRecent].self,
            from: Data(contentsOf: staging.appendingPathComponent("historial.json")))
        let old = items
        let ids = Set(items.map(\.id))
        recovery?.recordPreserved(section: "cinema", kind: "personal-item",
            identifiers: incoming.filter { ids.contains($0.id) }.map { $0.id.uuidString })
        let additions = incoming.filter { !ids.contains($0.id) }
        let combined = items + additions
        let moves: [NativeBackupFileRestore.Move] = additions.map {
            .init(source: staging.appendingPathComponent("media").appendingPathComponent($0.storedName),
                  target: Self.directory.appendingPathComponent($0.storedName))
        }
        let favoritesURL = staging.appendingPathComponent("favoritos.json")
        let favorites = FileManager.default.fileExists(atPath: favoritesURL.path)
            ? try decoder.decode([NativeCinemaRecent].self, from: Data(contentsOf: favoritesURL)) : []
        let historyPlan = try NativeCinemaRecentStore.shared.prepareBackupHistory(history, favorites: favorites, recovery: recovery)
        let disk = try NativeBackupFileRestore(moves: moves, indexes: [
            (Self.indexURL, try JSONEncoder().encode(combined))
        ], recovery: recovery)
        return (.init(section: .cinema, apply: {
            try disk.apply()
            self.items = combined
            try historyPlan.apply()
        }, rollback: {
            var historyError: Error?
            do { try historyPlan.rollback() } catch { historyError = error }
            try disk.rollback()
            self.items = old
            if let historyError { throw historyError }
        }), historyPlan.omitted)
    }

    func createGlobalBackupArchive() async throws -> URL {
        let snapshot = items.filter { $0.providerKey == nil }
        let privateIDs = Set(items.filter { $0.providerKey != nil }.map { $0.id.uuidString })
        let recent = NativeCinemaRecentStore.shared.entries.filter { !privateIDs.contains($0.id) }
        let favorites = NativeCinemaRecentStore.shared.favorites.filter { !privateIDs.contains($0.id) }
        let root = Self.directory
        let allowed = Self.allowedExtensions
        let maximumFileSize = Self.maximumFileSize
        let worker = Task.detached(priority: .utility) {
            var files: [NativeBackupSectionArchive.File] = []
            guard Set(snapshot.map(\.id)).count == snapshot.count else {
                throw NativeBackupSectionArchive.Failure.duplicatePath
            }
            for item in snapshot {
                try Task.checkCancellation()
                let ext = URL(fileURLWithPath: item.storedName).pathExtension.lowercased()
                guard allowed.contains(ext),
                      item.storedName == item.id.uuidString + "." + ext,
                      item.lastSeconds.isFinite, item.lastSeconds >= 0 else {
                    throw NativeBackupSectionArchive.Failure.invalidPath
                }
                let source = root.appendingPathComponent(item.storedName)
                let attributes = try source.resourceValues(forKeys: [.fileSizeKey])
                guard let size = attributes.fileSize, size > 0, Int64(size) <= maximumFileSize else {
                    throw NativeBackupSectionArchive.Failure.exceedsRestoreLimit
                }
                files.append(.init(path: "media/" + item.storedName,
                                   source: source, trustedRoot: root))
            }
            // History contains stable identifiers, titles and progress, not
            // stream URLs, provider account records or login credentials.
            let encoder = JSONEncoder()
            return try NativeBackupSectionArchive.create(
                metadata: ["catalogo-personal.json": encoder.encode(snapshot),
                           "historial.json": encoder.encode(recent),
                           "favoritos.json": encoder.encode(favorites)],
                files: files, maxBytes: 4_000_000_000, maxEntries: 10_000)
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

    private func persist(_ values: [NativeCinemaLocalItem]) throws {
        let bytes = try JSONEncoder().encode(values)
        try bytes.write(to: Self.indexURL, options: .atomic)
    }
}

private final class NativeCinemaDownloadNoRedirect: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
}

/// One private player for Multicines. It never changes VoiceOver speech rate,
/// hardware volume, Mi música or TifloLector reading position.
@MainActor
final class NativeCinemaAudioPlayer: ObservableObject {
    static let shared = NativeCinemaAudioPlayer()
    @Published private(set) var currentID: UUID?
    /// Distinguish a temporary Drive preview from a permanently imported item.
    @Published private(set) var currentCloudReference: String?
    @Published private(set) var currentCloudIsVideo = false
    @Published private(set) var playing = false
    @Published private(set) var seconds: Double = 0
    @Published private(set) var duration: Double = 0
    @Published private(set) var playbackError: String?

    private var player: AVPlayer?
    private var temporaryPlaybackFile: URL?
    private var publicDriveLoader: NativeCinemaDriveResourceLoader?
    private var privateCloudLoader: NativeCinemaPrivateCloudLoader?
    private var audiocinematecaLoader: NativeAudiocinematecaResourceLoader?
    /// Expose the same AVPlayer to the native video surface without creating
    /// a second, competing playback engine or duplicate transport controls.
    var videoPlayer: AVPlayer? { player }
    private var lastSavedSecond: Double = -10
    private weak var activeLibrary: NativeCinemaLocalLibrary?
    @Published private(set) var currentTitle = ""
    @Published private(set) var buffering = false
    private var pendingRestore: Double?
    private var seekToken: UUID?
    private var endObserver: NSObjectProtocol?
    private var failureObserver: NSObjectProtocol?
    private var historyTitle = ""
    private var completed = false
    private var movieQueue: [NativePodcastEpisode] = []
    private var movieWorkTitle = ""
    private var audioQueue: [NativeAudiocinematecaCatalogueIndex.Part] = []
    private var audioWork: NativeAudiocinematecaCatalogueIndex.Entry?
    private var audioAccountStamp: String?
    private var remoteCommandTokens: [Any] = []
    private var progressTimer: Timer?
    private var lifecycleObservers: [NSObjectProtocol] = []
    private weak var interruptedPlayer: AVPlayer?

    private init() {
        for name in [UIApplication.willResignActiveNotification, UIApplication.didEnterBackgroundNotification,
                     UIApplication.willTerminateNotification] {
            lifecycleObservers.append(NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) {
                [weak self] _ in
                MainActor.assumeIsolated {
                    NativeCinemaRecentStore.shared.retryPendingStorage(force: true)
                    guard let self, let library = self.activeLibrary else { return }
                    self.refresh(library: library)
                    self.save(library: library, force: true)
                }
            })
        }
        lifecycleObservers.append(NotificationCenter.default.addObserver(
            forName: AVAudioSession.interruptionNotification, object: AVAudioSession.sharedInstance(), queue: .main
        ) { [weak self] notification in
            let raw = notification.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            let options = notification.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
            MainActor.assumeIsolated {
                guard let self, let raw, let kind = AVAudioSession.InterruptionType(rawValue: raw) else { return }
                switch kind {
                case .began:
                    guard NativeRemotePlaybackOwner.current == .cinema, self.playing else { return }
                    self.pauseForOtherAudio()
                    if self.playbackError == nil { self.interruptedPlayer = self.player }
                case .ended:
                    let interrupted = self.interruptedPlayer
                    self.interruptedPlayer = nil
                    guard AVAudioSession.InterruptionOptions(rawValue: options).contains(.shouldResume),
                          let interrupted, self.player === interrupted, !self.playing,
                          self.playbackError == nil, !self.completed,
                          NativeRemotePlaybackOwner.current == .cinema,
                          let library = self.activeLibrary else { return }
                    self.toggle(library: library)
                @unknown default:
                    break
                }
            }
        })
    }

    func magicToggle(library: NativeCinemaLocalLibrary) {
        guard currentID != nil, playbackError == nil,
              NativeRemotePlaybackOwner.current == .cinema || NativeRemotePlaybackOwner.current == nil else { return }
        toggle(library: library)
    }

    func open(_ item: NativeCinemaLocalItem, library: NativeCinemaLocalLibrary, fromBeginning: Bool = false) throws {
        guard let url = library.fileURL(for: item) else {
            throw NativeCinemaLocalError.missing
        }
        pauseAndSave(library: library)
        currentCloudReference = nil
        currentCloudIsVideo = false
        playbackError = nil
        // If session activation fails, do not leave a half-open item with
        // playback state advertised as ready.
        try AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try AVAudioSession.sharedInstance().setActive(true)
        player = AVPlayer(url: url)
        activeLibrary = library
        currentTitle = item.title
        currentID = item.id
        currentCloudIsVideo = item.isVideoFile
        historyTitle = item.title
        let restored = fromBeginning ? 0 : max(0, library.items.first(where: { $0.id == item.id })?.lastSeconds ?? item.lastSeconds)
        seconds = restored
        duration = 0
        lastSavedSecond = restored
        pendingRestore = restored > 0 ? restored : nil
        NativeRemotePlaybackOwner.onInterrupted(.cinema) { [weak self] in
            self?.pauseForOtherAudio()
        }
        NativeRemotePlaybackOwner.claim(.cinema)
        registerRemoteCommands()
        playing = true
        buffering = true
        if pendingRestore == nil { player?.play() }
        beginProgressTracking(library: library)
        NativeCinemaRecentStore.shared.allow(key: historyKey)
        save(library: library, force: true)
        updateNowPlaying()
    }

    /// Plays one deliberately selected cloud file after a temporary download.
    /// This does NOT add it to the user's personal collection or promise
    /// streaming before the download finishes. Existing remote controls,
    /// background audio, seek and pause are reused.
    func openTemporaryFile(
        _ file: URL,
        title: String,
        reference: String,
        library: NativeCinemaLocalLibrary,
        fromBeginning: Bool = false
    ) throws {
        let temporaryRoot = FileManager.default.temporaryDirectory.standardizedFileURL
        let parent = file.standardizedFileURL.deletingLastPathComponent()
        guard file.isFileURL, !reference.isEmpty,
              parent.deletingLastPathComponent().standardizedFileURL == temporaryRoot,
              FileManager.default.fileExists(atPath: file.path) else {
            throw NativeCinemaLocalError.invalidFile
        }
        pauseAndSave(library: library)
        try AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try AVAudioSession.sharedInstance().setActive(true)
        player = AVPlayer(url: file)
        temporaryPlaybackFile = file
        activeLibrary = library
        playbackError = nil
        currentTitle = title
        currentID = UUID()
        currentCloudReference = reference
        historyTitle = title
        currentCloudIsVideo = ["mp4", "m4v", "mov"].contains(file.pathExtension.lowercased())
        let restored = fromBeginning ? 0 : savedCloudPosition(reference)
        seconds = restored
        duration = 0
        lastSavedSecond = restored
        pendingRestore = restored > 0 ? restored : nil
        NativeRemotePlaybackOwner.onInterrupted(.cinema) { [weak self] in
            self?.pauseForOtherAudio()
        }
        NativeRemotePlaybackOwner.claim(.cinema)
        registerRemoteCommands()
        playing = true
        buffering = true
        if pendingRestore == nil { player?.play() }
        beginProgressTracking(library: library)
        NativeCinemaRecentStore.shared.allow(key: historyKey)
        save(library: library, force: true)
        updateNowPlaying()
    }

    /// Streams an explicitly selected public Drive work with AVFoundation's
    /// supported custom-scheme resource loader. It can send the required iOS
    /// bundle and resource-key HTTP headers, unlike an unconfigured AVPlayer URL.
    func openPublicStream(
        asset: AVURLAsset,
        loader: NativeCinemaDriveResourceLoader,
        title: String,
        reference: String,
        isVideo: Bool,
        library: NativeCinemaLocalLibrary,
        fromBeginning: Bool = false
    ) throws {
        guard !reference.isEmpty, NativeCinemaPublicDrive.configuredKey != nil else {
            throw NativeCinemaPublicDriveError.denied
        }
        pauseAndSave(library: library)
        try AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try AVAudioSession.sharedInstance().setActive(true)
        publicDriveLoader = loader
        player = makeStreamingPlayer(asset: asset)
        activeLibrary = library
        playbackError = nil
        currentTitle = title
        currentID = UUID()
        currentCloudReference = reference
        historyTitle = title
        currentCloudIsVideo = isVideo
        let restored = fromBeginning ? 0 : savedCloudPosition(reference)
        seconds = restored
        duration = 0
        lastSavedSecond = restored
        pendingRestore = restored > 0 ? restored : nil
        NativeRemotePlaybackOwner.onInterrupted(.cinema) { [weak self] in
            self?.pauseForOtherAudio()
        }
        NativeRemotePlaybackOwner.claim(.cinema)
        registerRemoteCommands()
        playing = true
        buffering = true
        if pendingRestore == nil { player?.play() }
        beginProgressTracking(library: library)
        NativeCinemaRecentStore.shared.allow(key: historyKey)
        save(library: library, force: true)
        updateNowPlaying()
    }

    func openPrivateCloudItem(_ item: NativeCloudItem, revision: UUID, allowsCellular: Bool) throws {
        guard let loader = NativeCinemaPrivateCloudLoader(item: item, revision: revision, allowsCellular: allowsCellular) else { throw NativeCloudStorageError.unauthorized }
        try openPrivateCloudStream(asset: loader.makeAsset(), loader: loader, title: item.name, reference: loader.reference, isVideo: loader.isVideo, library: .shared)
    }

    func openPrivateCloudStream(
        asset: AVURLAsset,
        loader: NativeCinemaPrivateCloudLoader,
        title: String,
        reference: String,
        isVideo: Bool,
        library: NativeCinemaLocalLibrary,
        fromBeginning: Bool = false
    ) throws {
        guard reference.hasPrefix("private-cloud:") else {
            throw NativeCloudStorageError.unauthorized
        }
        pauseAndSave(library: library)
        try AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try AVAudioSession.sharedInstance().setActive(true)
        privateCloudLoader = loader
        player = makeStreamingPlayer(asset: asset)
        activeLibrary = library
        playbackError = nil
        currentTitle = title
        currentID = UUID()
        currentCloudReference = reference
        historyTitle = title
        currentCloudIsVideo = isVideo
        let restored = fromBeginning ? 0 : savedCloudPosition(reference)
        seconds = restored
        duration = 0
        lastSavedSecond = restored
        pendingRestore = restored > 0 ? restored : nil
        NativeRemotePlaybackOwner.onInterrupted(.cinema) { [weak self] in
            self?.pauseForOtherAudio()
        }
        NativeRemotePlaybackOwner.claim(.cinema)
        registerRemoteCommands()
        playing = true
        buffering = true
        if pendingRestore == nil { player?.play() }
        beginProgressTracking(library: library)
        NativeCinemaRecentStore.shared.allow(key: historyKey)
        save(library: library, force: true)
        updateNowPlaying()
    }

    func openAudiocinematecaStream(
        asset: AVURLAsset,
        loader: NativeAudiocinematecaResourceLoader,
        title: String,
        reference: String,
        isVideo: Bool,
        library: NativeCinemaLocalLibrary,
        fromBeginning: Bool = false
    ) throws {
        guard reference.hasPrefix("audiocinemateca:") else {
            throw NativeAudiocinematecaCatalogueError.denied
        }
        try openAuthorizedCinemaStream(asset: asset, loader: loader, title: title, reference: reference,
                                       isVideo: isVideo, library: library, fromBeginning: fromBeginning)
    }

    func openTapeTerritory(_ url: URL, title: String, slug: String, library: NativeCinemaLocalLibrary, fromBeginning: Bool = false) throws {
        try openAuthorizedCinemaStream(asset: AVURLAsset(url: url), loader: nil, title: title,
                                       reference: "tape-territory:" + slug, isVideo: true, library: library, fromBeginning: fromBeginning)
    }

    private func openAuthorizedCinemaStream(asset: AVURLAsset, loader: NativeAudiocinematecaResourceLoader?,
                                            title: String, reference: String, isVideo: Bool,
                                            library: NativeCinemaLocalLibrary, fromBeginning: Bool = false) throws {
        // A failed session activation must not discard the preceding part or its context.
        try AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try AVAudioSession.sharedInstance().setActive(true)
        pauseAndSave(library: library)
        audiocinematecaLoader = loader
        player = makeStreamingPlayer(asset: asset)
        activeLibrary = library
        playbackError = nil
        currentTitle = title
        currentID = UUID()
        currentCloudReference = reference
        historyTitle = title
        currentCloudIsVideo = isVideo
        let restored = fromBeginning ? 0 : savedCloudPosition(reference)
        seconds = restored
        duration = 0
        lastSavedSecond = restored
        pendingRestore = restored > 0 ? restored : nil
        NativeRemotePlaybackOwner.onInterrupted(.cinema) { [weak self] in
            self?.pauseForOtherAudio()
        }
        NativeRemotePlaybackOwner.claim(.cinema)
        registerRemoteCommands()
        playing = true
        buffering = true
        if pendingRestore == nil { player?.play() }
        beginProgressTracking(library: library)
        NativeCinemaRecentStore.shared.allow(key: historyKey)
        save(library: library, force: true)
        updateNowPlaying()
    }

    func setRecoveryTitle(_ title: String, library: NativeCinemaLocalLibrary) {
        historyTitle = title
        save(library: library, force: true)
    }

    func openMoviePart(_ part: NativePodcastEpisode, workTitle: String,
                       followedBy remaining: [NativePodcastEpisode], library: NativeCinemaLocalLibrary,
                       previousPosition: Double = 0, fromBeginning: Bool = false) throws {
        guard part.audioURL.scheme == "https", part.audioURL.host != nil,
              part.audioURL.user == nil, part.audioURL.password == nil else { throw NativeCinemaLocalError.invalidFile }
        let reference = "movies-for-the-blind:" + NativeCinemaRecent.digest(part.id)
        if !fromBeginning, UserDefaults.standard.object(forKey: "cinema.cloud.position." + reference) == nil,
           !NativeCinemaRecentStore.shared.entries.contains(where: { $0.id == NativeCinemaRecent.digest(reference) }),
           previousPosition.isFinite && previousPosition > 0 {
            UserDefaults.standard.set(previousPosition, forKey: "cinema.cloud.position." + reference)
        }
        try openAuthorizedCinemaStream(asset: AVURLAsset(url: part.audioURL), loader: nil,
            title: part.title, reference: reference, isVideo: false, library: library, fromBeginning: fromBeginning)
        movieQueue = remaining
        movieWorkTitle = workTitle
        setRecoveryTitle(workTitle, library: library)
    }

    /// Restore progress from the shared history as well as local preferences (including restored backups).
    private func savedCloudPosition(_ reference: String) -> Double {
        // A restored history entry may be newer than an orphaned local preference.
        if let recent = NativeCinemaRecentStore.shared.entries.first(where: { $0.id == NativeCinemaRecent.digest(reference) }),
           recent.seconds.isFinite {
            return recent.finished ? 0 : max(0, recent.seconds)
        }
        let key = "cinema.cloud.position." + reference
        if let value = UserDefaults.standard.object(forKey: key) as? Double, value.isFinite {
            return max(0, value)
        }
        return 0
    }

    func openAudiocinematecaPart(entry: NativeAudiocinematecaCatalogueIndex.Entry,
                                part: NativeAudiocinematecaCatalogueIndex.Part,
                                followedBy remaining: [NativeAudiocinematecaCatalogueIndex.Part] = [],
                                library: NativeCinemaLocalLibrary,
                                fromBeginning: Bool = false) throws {
        guard let account = NativeAudiocinematecaCredentials.load(),
              let loader = NativeAudiocinematecaResourceLoader(url: part.url, account: account, allowsCellular: true) else {
            throw NativeAudiocinematecaCatalogueError.denied
        }
        do {
            try openAudiocinematecaStream(asset: loader.makeAsset(), loader: loader,
                title: entry.title + (part.title.isEmpty ? "" : " — " + part.title),
                reference: NativeAudiocinematecaPlaybackRow.reference(entry: entry, part: part),
                isVideo: false, library: library, fromBeginning: fromBeginning)
            audioQueue = remaining
            audioWork = entry
            audioAccountStamp = NativeCinemaRecent.digest(account.username + "\u{0}" + account.password)
            setRecoveryTitle(entry.title, library: library)
        } catch {
            loader.cancel()
            throw error
        }
    }

    private func cleanUpTemporaryPlayback() {
        guard let file = temporaryPlaybackFile else { return }
        temporaryPlaybackFile = nil
        // Storage always writes into a UUID directory directly below tmp.
        // Never delete a different folder supplied through an arbitrary URL.
        let folder = file.standardizedFileURL.deletingLastPathComponent()
        if folder.deletingLastPathComponent() == FileManager.default.temporaryDirectory.standardizedFileURL {
            try? FileManager.default.removeItem(at: folder)
        }
    }

    private func beginProgressTracking(library: NativeCinemaLocalLibrary) {
        progressTimer?.invalidate()
        if let endObserver { NotificationCenter.default.removeObserver(endObserver); self.endObserver = nil }
        if let failureObserver { NotificationCenter.default.removeObserver(failureObserver); self.failureObserver = nil }
        if let item = player?.currentItem {
            endObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime,
                object: item, queue: .main) { [weak self, weak library] _ in
                Task { @MainActor [weak self, weak library] in
                    guard let self, let library, self.player?.currentItem === item,
                          self.playing, self.playbackError == nil, !self.completed,
                          NativeRemotePlaybackOwner.current == .cinema else { return }
                    self.finished(library: library)
                }
            }
            failureObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemFailedToPlayToEndTime,
                object: item, queue: .main) { [weak self, weak library] notification in
                let error = notification.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? NSError
                Task { @MainActor [weak self, weak library] in
                    guard let self, let library, self.player?.currentItem === item,
                          !self.completed, self.playbackError == nil else { return }
                    self.failPlayback(library: library, message: self.failureMessage(error))
                }
            }
        }
        progressTimer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) {
            [weak self, weak library] _ in
            Task { @MainActor [weak self, weak library] in
                guard let self, let library, self.currentID != nil else { return }
                // Keep the saved position current even after leaving Multicines.
                self.refresh(library: library)
            }
        }
    }

    func toggle(library: NativeCinemaLocalLibrary) {
        interruptedPlayer = nil
        guard let player else { return }
        if playing {
            refresh(library: library)
            player.pause()
            playing = false
            buffering = false
            save(library: library, force: true)
        } else {
            guard playbackError == nil else { return }
            do { try AVAudioSession.sharedInstance().setActive(true) }
            catch {
                failPlayback(library: library, message: MusicLocalized.format("No se pudo reproducir: %@", currentTitle), samplePosition: false)
                return
            }
            NativeRemotePlaybackOwner.claim(.cinema)
            registerRemoteCommands()
            completed = false
            playing = true
            buffering = true
            if pendingRestore == nil && seekToken == nil { player.play() }
        }
        updateNowPlaying()
    }

    func seek(by delta: Double, library: NativeCinemaLocalLibrary) {
        guard let player, playbackError == nil, player.currentItem?.status == .readyToPlay,
              pendingRestore == nil, seekToken == nil else { return }
        guard let next = NativeCinemaRules.seekTarget(position: seconds, delta: delta, duration: duration) else { return }
        completed = false
        performSeek(next, library: library)
    }

    private func performSeek(_ target: Double, library: NativeCinemaLocalLibrary) {
        guard let player else { return }
        let token = UUID()
        seekToken = token
        player.seek(to: CMTime(seconds: target, preferredTimescale: 600),
                    toleranceBefore: .zero, toleranceAfter: .zero) { [weak self, weak library] success in
            Task { @MainActor [weak self, weak library] in
                guard let self, let library, self.seekToken == token, self.player === player else { return }
                self.seekToken = nil
                if success {
                    let actual = player.currentTime().seconds
                    if self.completed { self.seconds = 0 }
                    else if actual.isFinite && actual >= 0 { self.seconds = actual }
                    self.save(library: library, force: true)
                    if self.playing && NativeRemotePlaybackOwner.current == .cinema { player.play() }
                } else {
                    self.failPlayback(library: library, message: MusicLocalized.message("No se pudo recuperar la posición de reproducción."), samplePosition: false)
                }
                self.updateNowPlaying()
            }
        }
    }

    private func failureMessage(_ error: NSError?) -> String {
        var cause = error
        for _ in 0..<4 {
            guard let current = cause else { break }
            if current.domain == NSURLErrorDomain {
                return MusicLocalized.message("No se pudo conectar con el servicio. Comprueba tu conexión.")
            }
            cause = current.userInfo[NSUnderlyingErrorKey] as? NSError
        }
        // Avoid exposing authenticated URLs or blaming the format without evidence.
        return MusicLocalized.format("No se pudo reproducir: %@", currentTitle)
    }

    private func failPlayback(library: NativeCinemaLocalLibrary, message: String, samplePosition: Bool = true) {
        guard playbackError == nil else { return }
        if samplePosition, !completed, pendingRestore == nil, seekToken == nil,
           player?.currentItem?.status == .readyToPlay, let elapsed = player?.currentTime().seconds,
           elapsed.isFinite && elapsed >= 0 {
            seconds = elapsed
        }
        player?.pause()
        playing = false
        buffering = false
        pendingRestore = nil
        seekToken = nil
        playbackError = message
        save(library: library, force: true)
        unregisterRemoteCommands()
        NativeRemotePlaybackOwner.release(.cinema)
    }

    private static let streamingBufferSeconds: TimeInterval = 30

    private func makeStreamingPlayer(asset: AVURLAsset) -> AVPlayer {
        let item = AVPlayerItem(asset: asset)
        item.preferredForwardBufferDuration = Self.streamingBufferSeconds
        let stream = AVPlayer(playerItem: item)
        stream.automaticallyWaitsToMinimizeStalling = true
        return stream
    }

    func refresh(library: NativeCinemaLocalLibrary) {
        NativeCinemaRecentStore.shared.retryPendingStorage()
        guard let player, playbackError == nil else { return }
        if player.currentItem?.status == .failed || player.error != nil {
            failPlayback(library: library, message: failureMessage((player.currentItem?.error ?? player.error).map { $0 as NSError }))
            return
        }
        let length = player.currentItem?.duration.seconds ?? 0
        if length.isFinite && length > 0 { duration = length }
        if let restored = pendingRestore, player.currentItem?.status == .readyToPlay {
            pendingRestore = nil
            performSeek(duration > 0 ? min(restored, duration) : restored, library: library)
        }
        let isStreaming = publicDriveLoader != nil || audiocinematecaLoader != nil || !movieWorkTitle.isEmpty
        if isStreaming, playing, !completed, pendingRestore == nil, seekToken == nil,
           NativeRemotePlaybackOwner.current == .cinema,
           player.timeControlStatus == .paused,
           player.currentItem?.isPlaybackLikelyToKeepUp == true {
            player.play()
        }
        buffering = playing && (pendingRestore != nil || seekToken != nil ||
            player.timeControlStatus == .waitingToPlayAtSpecifiedRate || player.currentItem?.status != .readyToPlay ||
            (isStreaming && player.timeControlStatus == .paused))
        if !completed && pendingRestore == nil && seekToken == nil && player.currentItem?.status == .readyToPlay {
            let elapsed = player.currentTime().seconds
            if elapsed.isFinite && elapsed >= 0 { seconds = elapsed }
            save(library: library, force: false)
        }
        updateNowPlaying()
    }

    private func finished(library: NativeCinemaLocalLibrary) {
        guard let player, !completed, playbackError == nil else { return }
        let remaining = movieQueue
        let work = movieWorkTitle
        let remainingAudio = audioQueue
        let entry = audioWork
        let stamp = audioAccountStamp
        player.pause()
        playing = false
        buffering = false
        seekToken = nil
        pendingRestore = nil
        seconds = 0
        completed = true
        save(library: library, force: true)
        let previousKey = historyKey
        NativeCinemaRecentStore.shared.markFinished(key: previousKey)
        if let next = remaining.first {
            do {
                try openMoviePart(next, workTitle: work, followedBy: Array(remaining.dropFirst()), library: library, fromBeginning: true)
            } catch {
                rememberFailedContinuation(reference: "movies-for-the-blind:" + NativeCinemaRecent.digest(next.id),
                    title: work, previousKey: previousKey)
                failPlayback(library: library, message: MusicLocalized.format("No se pudo reproducir: %@", next.title), samplePosition: false)
            }
        } else if let next = remainingAudio.first, let entry {
            do {
                guard let account = NativeAudiocinematecaCredentials.load(),
                      NativeCinemaRecent.digest(account.username + "\u{0}" + account.password) == stamp else {
                    throw NativeAudiocinematecaCatalogueError.denied
                }
                try openAudiocinematecaPart(entry: entry, part: next, followedBy: Array(remainingAudio.dropFirst()),
                    library: library, fromBeginning: true)
            } catch {
                rememberFailedContinuation(reference: NativeAudiocinematecaPlaybackRow.reference(entry: entry, part: next),
                    title: entry.title, previousKey: previousKey)
                failPlayback(library: library, message: MusicLocalized.format("No se pudo reproducir: %@", entry.title), samplePosition: false)
            }
        } else {
            performSeek(0, library: library)
        }
        updateNowPlaying()
    }

    private func rememberFailedContinuation(reference: String, title: String, previousKey: String) {
        let recents = NativeCinemaRecentStore.shared
        // Do not resurrect history explicitly removed by the user.
        guard recents.entries.contains(where: { $0.id == previousKey }) else { return }
        let key = NativeCinemaRecent.digest(reference)
        let old = recents.entries.first(where: { $0.id == key })
        recents.remember(key: key, source: NativeCinemaRecent.source(reference), title: title,
            seconds: savedCloudPosition(reference), duration: old?.duration ?? 0)
    }

    func pauseForOtherAudio() {
        interruptedPlayer = nil
        guard playing else { return }
        if let activeLibrary { refresh(library: activeLibrary) }
        player?.pause()
        playing = false
        buffering = false
        if let activeLibrary { save(library: activeLibrary, force: true) }
        updateNowPlaying()
    }

    private func updateNowPlaying() {
        guard NativeRemotePlaybackOwner.current == .cinema, !currentTitle.isEmpty else { return }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = [
            MPMediaItemPropertyTitle: currentTitle,
            MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: seconds,
            MPNowPlayingInfoPropertyPlaybackRate: playing && !buffering ? 1.0 : 0.0
        ]
    }

    private func registerRemoteCommands() {
        guard remoteCommandTokens.isEmpty else { return }
        UIApplication.shared.beginReceivingRemoteControlEvents()
        let commands = MPRemoteCommandCenter.shared()
        let play = commands.playCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                guard NativeRemotePlaybackOwner.current == .cinema,
                      let self, !self.playing, let library = self.activeLibrary else { return }
                self.toggle(library: library)
            }
            return .success
        }
        let pause = commands.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                guard NativeRemotePlaybackOwner.current == .cinema,
                      let self, self.playing, let library = self.activeLibrary else { return }
                self.toggle(library: library)
            }
            return .success
        }
        let toggle = commands.togglePlayPauseCommand.addTarget { [weak self] _ in
            Task { @MainActor [weak self] in
                guard NativeRemotePlaybackOwner.current == .cinema,
                      let self, let library = self.activeLibrary else { return }
                self.toggle(library: library)
            }
            return .success
        }
        remoteCommandTokens = [play, pause, toggle]
    }

    private func unregisterRemoteCommands() {
        guard remoteCommandTokens.count == 3 else { return }
        let commands = MPRemoteCommandCenter.shared()
        commands.playCommand.removeTarget(remoteCommandTokens[0])
        commands.pauseCommand.removeTarget(remoteCommandTokens[1])
        commands.togglePlayPauseCommand.removeTarget(remoteCommandTokens[2])
        remoteCommandTokens = []
    }

    func pauseAndSave(library: NativeCinemaLocalLibrary) {
        interruptedPlayer = nil
        refresh(library: library)
        save(library: library, force: true)
        player?.pause()
        progressTimer?.invalidate()
        progressTimer = nil
        if let endObserver { NotificationCenter.default.removeObserver(endObserver); self.endObserver = nil }
        if let failureObserver { NotificationCenter.default.removeObserver(failureObserver); self.failureObserver = nil }
        seekToken = nil
        pendingRestore = nil
        buffering = false
        completed = false
        movieQueue = []
        movieWorkTitle = ""
        audioQueue = []
        audioWork = nil
        audioAccountStamp = nil
        player = nil
        publicDriveLoader?.cancel()
        publicDriveLoader = nil
        privateCloudLoader?.cancel()
        privateCloudLoader = nil
        audiocinematecaLoader?.cancel()
        audiocinematecaLoader = nil
        cleanUpTemporaryPlayback()
        playing = false
        currentID = nil
        currentCloudReference = nil
        currentCloudIsVideo = false
        seconds = 0
        duration = 0
        currentTitle = ""
        historyTitle = ""
        activeLibrary = nil
        playbackError = nil
        unregisterRemoteCommands()
        NativeRemotePlaybackOwner.release(.cinema)
    }

    private var historyKey: String { currentCloudReference.map(NativeCinemaRecent.digest) ?? currentID?.uuidString ?? "" }

    private func save(library: NativeCinemaLocalLibrary, force: Bool) {
        guard let currentID else { return }
        if force || abs(seconds - lastSavedSecond) >= 5 {
            if let reference = currentCloudReference {
                UserDefaults.standard.set(seconds, forKey: "cinema.cloud.position." + reference)
            } else {
                library.savePosition(seconds, for: currentID)
            }
            lastSavedSecond = seconds
            if !historyTitle.isEmpty && !completed {
                let source = currentCloudReference.map(NativeCinemaRecent.source) ?? "personal"
                NativeCinemaRecentStore.shared.remember(key: historyKey, source: source, title: historyTitle, seconds: seconds, duration: duration)
            }
        }
    }
}
