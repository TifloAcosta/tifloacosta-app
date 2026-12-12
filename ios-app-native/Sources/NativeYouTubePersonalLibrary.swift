import Foundation
import SwiftUI

/// Bookmarks and playback positions are local; no Google account is required.
/// Only public video metadata and an approximate playback position are stored.
struct NativeSavedYouTubeVideo: Codable, Identifiable {
    let id: String
    var title: String
    var channelTitle: String
    var description: String
    var publishedAt: String?
    var durationSeconds: Int
    var watchLater: Bool
    var resumeSeconds: Double
    var lastWatchedAt: Date?
    var metadataFetchedAt: Date? = nil
}

struct NativeSavedYouTubeChannel: Codable, Identifiable {
    let id: String
    var title: String
    var description: String
    var metadataFetchedAt: Date? = nil
}

@MainActor
final class NativeYouTubePersonalLibrary: ObservableObject {
    static let shared = NativeYouTubePersonalLibrary()
    @Published private(set) var videos: [NativeSavedYouTubeVideo] = []
    @Published private(set) var followedChannels: [NativeSavedYouTubeChannel] = []
    @Published private(set) var progressRecording = UserDefaults.standard.bool(forKey: "native-youtube-progress-opt-in-v1")
    private let recordingKey = "native-youtube-progress-opt-in-v1"
    private let retention: TimeInterval = 30 * 24 * 60 * 60
    private let key = "native-youtube-personal-library-v1"
    private let followedKey = "native-youtube-followed-channels-v1"
    @Published private(set) var metadataBusy = false
    @Published private(set) var metadataMessage = ""

    private init() {
        if let data = UserDefaults.standard.data(forKey: key),
           let stored = try? JSONDecoder().decode([NativeSavedYouTubeVideo].self, from: data) {
            videos = stored.filter { NativeYouTubeVideo.validID($0.id) }
        }
        if let data = UserDefaults.standard.data(forKey: followedKey),
           let stored = try? JSONDecoder().decode([NativeSavedYouTubeChannel].self, from: data) {
            followedChannels = stored.filter {
                $0.id.hasPrefix("UC") && $0.id.count == 24
            }.sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
        }
        pruneMetadata()
    }

    // Retain the user's explicit link choice, not indefinitely cached API labels.
    static func metadataCurrent(_ date: Date?, now: Date = Date()) -> Bool {
        guard let date else { return false }
        let age = now.timeIntervalSince(date)
        return age >= 0 && age < 30 * 24 * 60 * 60
    }
    static func strippedVideo(_ entry: NativeSavedYouTubeVideo) -> NativeSavedYouTubeVideo {
        var item = entry
        item.title = "https://youtu.be/" + item.id
        item.channelTitle = ""
        item.description = ""
        item.publishedAt = nil
        item.durationSeconds = 0
        item.metadataFetchedAt = nil
        return item
    }
    static func strippedChannel(_ entry: NativeSavedYouTubeChannel) -> NativeSavedYouTubeChannel {
        var item = entry
        item.title = "https://www.youtube.com/channel/" + item.id
        item.description = ""
        item.metadataFetchedAt = nil
        return item
    }
    func pruneMetadata() {
        videos = videos.map { Self.metadataCurrent($0.metadataFetchedAt) ? $0 : Self.strippedVideo($0) }
        followedChannels = followedChannels.map { Self.metadataCurrent($0.metadataFetchedAt) ? $0 : Self.strippedChannel($0) }
        save()
        saveChannels()
    }
    private func saveChannels() {
        if let data = try? JSONEncoder().encode(followedChannels) {
            UserDefaults.standard.set(data, forKey: followedKey)
        }
    }
    var backupChannels: [NativeSavedYouTubeChannel] {
        followedChannels.map(Self.strippedChannel)
    }
    private func metadata<T: Decodable>(path: String, key: String, id: String) async throws -> T {
        var url = URLComponents(string: "https://youtube-auth.tifloacosta.com/" + path)!
        url.queryItems = [.init(name: key, value: id)]
        var request = URLRequest(url: url.url!, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 20)
        request.setValue("https://tifloacosta.com", forHTTPHeaderField: "Origin")
        let (data, response) = try await URLSession.shared.data(for: request)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
        try Task.checkCancellation()
        return try JSONDecoder().decode(T.self, from: data)
    }
    func refreshVideo(_ id: String) async {
        guard !metadataBusy, videos.contains(where: { $0.id == id }) else { return }
        metadataBusy = true; metadataMessage = ""
        defer { metadataBusy = false }
        do {
            let item: NativeYouTubeSearchItem = try await metadata(path:"video-details", key:"videoId", id:id)
            guard item.id == id, let index = videos.firstIndex(where: { $0.id == id }) else { return }
            videos[index].title = item.title
            videos[index].channelTitle = item.channelTitle
            videos[index].description = item.description
            videos[index].publishedAt = item.publishedAt
            videos[index].durationSeconds = item.durationSeconds ?? 0
            videos[index].metadataFetchedAt = Date()
            save()
        } catch { if !Task.isCancelled { metadataMessage = MusicLocalized.message("No se pudo conectar con el servicio de YouTube. Comprueba la conexión.") } }
    }
    func refreshChannel(_ id: String) async {
        guard !metadataBusy, followedChannels.contains(where: { $0.id == id }) else { return }
        metadataBusy = true; metadataMessage = ""
        defer { metadataBusy = false }
        do {
            let item: NativeYouTubeChannel = try await metadata(path:"channel-details",key:"channelId",id:id)
            guard item.id == id, let index = followedChannels.firstIndex(where: { $0.id == id }) else { return }
            followedChannels[index].title = item.title
            followedChannels[index].description = item.description
            followedChannels[index].metadataFetchedAt = Date()
            saveChannels()
        } catch { if !Task.isCancelled { metadataMessage = MusicLocalized.message("No se pudo conectar con el servicio de YouTube. Comprueba la conexión.") } }
    }


    // Playback history is private to this installation. Backup snapshots carry
    // explicit Watch Later choices, never playback positions or viewing dates.
    static func bookmarkOnly(_ entries: [NativeSavedYouTubeVideo]) -> [NativeSavedYouTubeVideo] {
        entries.filter(\.watchLater).map { entry in
            var sanitized = strippedVideo(entry)
            sanitized.resumeSeconds = 0
            sanitized.lastWatchedAt = nil
            return sanitized
        }
    }

    var backupBookmarks: [NativeSavedYouTubeVideo] {
        Self.bookmarkOnly(videos)
    }

    /// Preserve existing local positions and explicit bookmarks for matching IDs.
    /// Import bookmarks from legacy backups, but never import viewing history.

    func prepareBackupLibrary(_ backup: NativeBackupPreferencesSnapshot, recovery: NativeBackupRecoveryBuilder? = nil) throws
        -> (apply: () throws -> Void, rollback: () throws -> Void) {
        let oldVideos = videos, oldChannels = followedChannels
        var videoIDs = Set(videos.map(\.id))
        var channelIDs = Set(followedChannels.map(\.id))
        recovery?.recordPreserved(section: "preferences", kind: "youtube-video",
            identifiers: backup.youtubeVideos.filter { videoIDs.contains($0.id) }.map(\.id))
        recovery?.recordPreserved(section: "preferences", kind: "youtube-channel",
            identifiers: backup.youtubeChannels.filter { channelIDs.contains($0.id) }.map(\.id))
        let nextVideos = videos + Self.bookmarkOnly(backup.youtubeVideos).filter { videoIDs.insert($0.id).inserted }
        let nextChannels = (followedChannels + backup.youtubeChannels.map(Self.strippedChannel).filter {
            channelIDs.insert($0.id).inserted
        }).sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
        let before = NativeBackupDefaultsBeforeState(defaults: .standard, keys: [key, followedKey], recovery: recovery)
        let encoder = JSONEncoder()
        let videoBytes = try encoder.encode(nextVideos)
        let channelBytes = try encoder.encode(nextChannels)
        return ({
            UserDefaults.standard.set(videoBytes, forKey: self.key)
            UserDefaults.standard.set(channelBytes, forKey: self.followedKey)
            self.videos = nextVideos
            self.followedChannels = nextChannels
        }, {
            before.restore()
            self.videos = oldVideos
            self.followedChannels = oldChannels
        })
    }

    var watchLater: [NativeSavedYouTubeVideo] {
        videos.filter(\.watchLater).sorted {
            ($0.lastWatchedAt ?? .distantPast) > ($1.lastWatchedAt ?? .distantPast)
        }
    }

    func setProgressRecording(_ enabled: Bool) {
        if !enabled { clearAllProgress() }
        progressRecording = enabled
        UserDefaults.standard.set(enabled, forKey: recordingKey)
        if enabled { pruneProgress() }
    }

    private func isCurrent(_ entry: NativeSavedYouTubeVideo) -> Bool {
        guard let date = entry.lastWatchedAt else { return false }
        let age = Date().timeIntervalSince(date)
        return age >= 0 && age <= retention && entry.resumeSeconds.isFinite && entry.resumeSeconds >= 5
    }

    func pruneProgress() {
        pruneMetadata()
        guard progressRecording else { return }
        var changed = false
        for index in videos.indices where videos[index].resumeSeconds != 0 && !isCurrent(videos[index]) {
            videos[index].resumeSeconds = 0
            videos[index].lastWatchedAt = nil
            changed = true
        }
        if changed {
            videos.removeAll { !$0.watchLater && $0.resumeSeconds == 0 }
            save()
        }
    }

    func clearAllProgress() {
        for index in videos.indices {
            videos[index].resumeSeconds = 0
            videos[index].lastWatchedAt = nil
        }
        videos.removeAll { !$0.watchLater }
        save()
    }

    func clearWatchLater() {
        for index in videos.indices { videos[index].watchLater = false }
        videos.removeAll { $0.resumeSeconds == 0 }
        save()
    }

    func clearFollowedChannels() {
        followedChannels = []
        if let data = try? JSONEncoder().encode(followedChannels) {
            UserDefaults.standard.set(data, forKey: followedKey)
        }
    }

    var continueWatching: [NativeSavedYouTubeVideo] {
        guard progressRecording else { return [] }
        return videos.filter { isCurrent($0) }
            .sorted { ($0.lastWatchedAt ?? .distantPast) > ($1.lastWatchedAt ?? .distantPast) }
    }

    func isWatchLater(_ id: String) -> Bool {
        videos.first(where: { $0.id == id })?.watchLater ?? false
    }

    func resumeSeconds(_ id: String) -> Double {
        guard progressRecording, let entry = videos.first(where: { $0.id == id }), isCurrent(entry) else { return 0 }
        return entry.resumeSeconds
    }

    private func record(_ video: NativeYouTubeVideo) -> NativeSavedYouTubeVideo {
        NativeSavedYouTubeVideo(
            id: video.id, title: video.title, channelTitle: video.channelTitle,
            description: video.description, publishedAt: video.publishedAt,
            durationSeconds: video.durationSeconds, watchLater: false,
            resumeSeconds: 0, lastWatchedAt: nil,
            metadataFetchedAt: video.metadataFetchedAt
        )
    }

    private func save() {
        guard let data = try? JSONEncoder().encode(videos) else { return }
        UserDefaults.standard.set(data, forKey: key)
    }

    func toggleWatchLater(_ video: NativeYouTubeVideo) {
        guard NativeYouTubeVideo.validID(video.id) else { return }
        if let index = videos.firstIndex(where: { $0.id == video.id }) {
            videos[index].watchLater.toggle()
            if !videos[index].watchLater && videos[index].resumeSeconds == 0 {
                videos.remove(at: index)
            }
        } else {
            var entry = record(video)
            if !Self.metadataCurrent(entry.metadataFetchedAt) { entry = Self.strippedVideo(entry) }
            entry.watchLater = true
            videos.append(entry)
        }
        save()
    }

    func rememberPlayback(_ video: NativeYouTubeVideo, seconds: Double, duration: Double) {
        guard progressRecording, NativeYouTubeVideo.validID(video.id),
              seconds.isFinite, duration.isFinite, duration > 0, seconds >= 0, seconds <= duration else { return }
        let value = seconds < 5 || seconds >= duration - 5 ? 0 : seconds
        pruneProgress()
        if let index = videos.firstIndex(where: { $0.id == video.id }) {
            videos[index].resumeSeconds = value
            videos[index].lastWatchedAt = Date()
            if value == 0 && !videos[index].watchLater { videos.remove(at: index) }
        } else if value >= 5 {
            var entry = record(video)
            if !Self.metadataCurrent(entry.metadataFetchedAt) { entry = Self.strippedVideo(entry) }
            entry.resumeSeconds = value
            entry.lastWatchedAt = Date()
            videos.append(entry)
        }
        save()
    }

    func isFollowing(_ id: String) -> Bool {
        followedChannels.contains(where: { $0.id == id })
    }

    func toggleFollowed(_ channel: NativeYouTubeChannel) {
        guard channel.id.hasPrefix("UC"), channel.id.count == 24 else { return }
        if isFollowing(channel.id) {
            followedChannels.removeAll { $0.id == channel.id }
        } else {
            let entry = NativeSavedYouTubeChannel(id: channel.id, title: channel.title, description: channel.description, metadataFetchedAt: channel.metadataFetchedAt)
            followedChannels.append(Self.metadataCurrent(entry.metadataFetchedAt) ? entry : Self.strippedChannel(entry))
            followedChannels.sort { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
        }
        if let data = try? JSONEncoder().encode(followedChannels) {
            UserDefaults.standard.set(data, forKey: followedKey)
        }
    }

    func clearProgress(_ id: String) {
        guard let index = videos.firstIndex(where: { $0.id == id }) else { return }
        videos[index].resumeSeconds = 0
        videos[index].lastWatchedAt = nil
        if !videos[index].watchLater { videos.remove(at: index) }
        save()
    }
}


enum NativeYouTubePrivacyCopy {
    static func text(_ key: Int, language: String) -> String {
        let index = ["es","en","fr","de","it","pt"].firstIndex(of: language) ?? 0
        return [
            ["Guardar posición de reproducción","Save playback position","Enregistrer la position de lecture","Wiedergabeposition speichern","Salva posizione di riproduzione","Guardar posição de reprodução"],
            ["Desactivar y borrar posiciones","Turn off and clear positions","Désactiver et effacer les positions","Deaktivieren und Positionen löschen","Disattiva e cancella posizioni","Desativar e limpar posições"],
            ["Opcional. Historial local independiente de YouTube. Las posiciones caducan a los 30 días y se eliminan al volver a usar la función.","Optional local history, separate from YouTube. Positions expire after 30 days and are removed on next use.","Historique local facultatif, indépendant de YouTube. Les positions expirent après 30 jours et sont supprimées à la prochaine utilisation.","Optionaler lokaler Verlauf, unabhängig von YouTube. Positionen verfallen nach 30 Tagen und werden bei erneuter Nutzung gelöscht.","Cronologia locale facoltativa, indipendente da YouTube. Le posizioni scadono dopo 30 giorni e vengono eliminate al prossimo utilizzo.","Histórico local opcional, independente do YouTube. As posições expiram após 30 dias e são eliminadas na próxima utilização."],
            ["Cierra la sesión de Google para usar este historial local independiente.","Sign out of Google to use this separate local history.","Déconnectez-vous de Google pour utiliser cet historique local indépendant.","Melde dich bei Google ab, um diesen unabhängigen lokalen Verlauf zu nutzen.","Esci da Google per usare questa cronologia locale separata.","Termine a sessão Google para usar este histórico local independente."],
            ["Borrar posiciones","Clear positions","Effacer les positions","Positionen löschen","Cancella posizioni","Limpar posições"],
            ["Eliminar posición","Remove position","Supprimer la position","Position löschen","Elimina posizione","Eliminar posição"],
            ["Borrar lista","Clear list","Effacer la liste","Liste löschen","Cancella elenco","Limpar lista"],
            ["¿Borrar todos los elementos de esta lista?","Clear all entries in this list?","Effacer tous les éléments de cette liste ?","Alle Einträge dieser Liste löschen?","Cancellare tutti gli elementi di questo elenco?","Limpar todos os elementos desta lista?"],
            ["Cancelar","Cancel","Annuler","Abbrechen","Annulla","Cancelar"],
            ["Lista local, independiente de la cuenta de YouTube.","Local list, separate from the YouTube account.","Liste locale, distincte du compte YouTube.","Lokale Liste, unabhängig vom YouTube-Konto.","Elenco locale, separato dall’account YouTube.","Lista local, independente da conta YouTube."],
            ["Las posiciones guardadas anteriormente se conservan hasta que decidas recuperarlas o borrarlas. No se registran nuevas posiciones mientras esté desactivado.","Previously saved positions are retained until you choose to recover or delete them. No new positions are recorded while disabled.","Les positions précédentes sont conservées jusqu’à leur récupération ou suppression. Aucune nouvelle position n’est enregistrée si la fonction est désactivée.","Frühere Positionen bleiben erhalten, bis du sie wiederherstellst oder löschst. Bei deaktivierter Funktion werden keine neuen Positionen gespeichert.","Le posizioni precedenti vengono conservate fino al recupero o alla cancellazione. Nessuna nuova posizione viene registrata quando la funzione è disattivata.","As posições anteriores são mantidas até serem recuperadas ou eliminadas. Nenhuma nova posição é guardada quando a função está desativada."]
        ][key][index]
    }
}
