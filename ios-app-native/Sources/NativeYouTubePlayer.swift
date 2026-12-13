import Foundation
import SwiftUI
import WebKit
import UIKit
import AVFoundation
import UniformTypeIdentifiers

/// Datos de YouTube: el buscador y toda la interfaz son SwiftUI nativos.
/// Solo el reproductor oficial necesita un WKWebView, según las condiciones de YouTube.
struct NativeYouTubeVideo: Identifiable {
    let id: String
    let title: String
    let channelTitle: String
    let description: String
    let publishedAt: String?
    let durationSeconds: Int
    let metadataFetchedAt: Date?

    var url: URL { URL(string: "https://www.youtube.com/watch?v=" + id)! }
    /// ID validado al crear el modelo; URL pública para la miniatura del vídeo.
    var thumbnailURL: URL { URL(string: "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg")! }

    static func validID(_ value: String) -> Bool {
        value.range(of: "^[A-Za-z0-9_-]{11}$", options: .regularExpression) != nil
    }

    init?(catalog item: NativeCatalogItem) {
        let candidate: String
        if Self.validID(item.id) {
            candidate = item.id
        } else if let url = item.videoURL {
            let host = (url.host ?? "").lowercased()
            if host == "youtu.be" || host == "www.youtu.be" {
                candidate = url.pathComponents.last ?? ""
            } else if host == "youtube.com" || host == "www.youtube.com" || host == "m.youtube.com" {
                let segments = url.pathComponents
                if segments.contains("shorts") || segments.contains("embed") {
                    candidate = segments.last ?? ""
                } else {
                    candidate = URLComponents(url: url, resolvingAgainstBaseURL: false)?
                        .queryItems?.first(where: { $0.name == "v" })?.value ?? ""
                }
            } else {
                return nil
            }
        } else {
            return nil
        }
        guard Self.validID(candidate) else { return nil }
        id = candidate
        title = item.title
        channelTitle = "TifloAcosta"
        description = item.description ?? item.excerpt ?? ""
        publishedAt = item.publishedAt
        durationSeconds = 0
        metadataFetchedAt = Date()
    }

    /// Media catalog entries keep YouTube's official URL; never extract a
    /// direct stream or bypass the embedded YouTube player.
    init?(media item: NativeMediaItem) {
        guard item.type == "video", let url = item.originalURL else { return nil }
        let host = (url.host ?? "").lowercased()
        let candidate: String
        if host == "youtu.be" || host == "www.youtu.be" {
            candidate = url.pathComponents.last ?? ""
        } else if ["youtube.com", "www.youtube.com", "m.youtube.com",
                   "music.youtube.com", "www.youtube-nocookie.com"].contains(host) {
            let segments = url.pathComponents.filter { $0 != "/" }
            if ["shorts", "embed", "live"].contains(segments.first ?? "") {
                candidate = segments.dropFirst().first ?? ""
            } else {
                candidate = URLComponents(url: url, resolvingAgainstBaseURL: false)?
                    .queryItems?.first(where: { $0.name == "v" })?.value ?? ""
            }
        } else {
            return nil
        }
        guard Self.validID(candidate) else { return nil }
        id = candidate
        title = item.title
        channelTitle = item.sourceName
        description = item.summary ?? ""
        publishedAt = item.publishedAt
        durationSeconds = 0
        metadataFetchedAt = Date()
    }

    init?(saved item: NativeSavedYouTubeVideo) {
        guard Self.validID(item.id) else { return nil }
        id = item.id
        title = item.title
        channelTitle = item.channelTitle
        description = item.description
        publishedAt = item.publishedAt
        durationSeconds = item.durationSeconds
        metadataFetchedAt = item.metadataFetchedAt
    }

    init?(result: NativeYouTubeSearchItem) {
        guard let id = result.id, Self.validID(id) else { return nil }
        self.id = id
        title = result.title
        channelTitle = result.channelTitle
        description = result.description
        publishedAt = result.publishedAt
        durationSeconds = result.durationSeconds ?? 0
        metadataFetchedAt = Date()
    }
}

struct NativeYouTubeSearchItem: Decodable {
    let id: String?
    let kind: String?
    let channelId: String?
    let playlistId: String?
    var playlistItemId: String? = nil
    let position: Int?
    let title: String
    let channelTitle: String
    let description: String
    let publishedAt: String?
    let durationSeconds: Int?
}

struct NativeYouTubeChannel: Identifiable, Decodable {
    let id: String
    let title: String
    let description: String
    var metadataFetchedAt: Date? = nil
    var url: URL { URL(string: "https://www.youtube.com/channel/" + id)! }

    init?(saved channel: NativeSavedYouTubeChannel) {
        guard channel.id.hasPrefix("UC"), channel.id.count == 24 else { return nil }
        id = channel.id
        title = channel.title
        description = channel.description
        metadataFetchedAt = channel.metadataFetchedAt
    }

    init?(search item: NativeYouTubeSearchItem) {
        guard let channelId = item.channelId, channelId.hasPrefix("UC"),
              channelId.count == 24 else { return nil }
        id = channelId
        title = item.title
        description = item.description
        metadataFetchedAt = Date()
    }
}

struct NativeYouTubePlaylist: Identifiable {
    let id: String
    let title: String
    let channelTitle: String
    let description: String

    var url: URL {
        var parts = URLComponents(string: "https://www.youtube.com/playlist")!
        parts.queryItems = [URLQueryItem(name: "list", value: id)]
        return parts.url!
    }

    init?(search item: NativeYouTubeSearchItem) {
        guard let playlistID = item.playlistId,
              playlistID.range(of: "^[A-Za-z0-9_-]{10,150}$",
                               options: .regularExpression) != nil else { return nil }
        id = playlistID
        title = item.title
        channelTitle = item.channelTitle
        description = item.description
    }
}

struct NativeYouTubeSubscriptionPage: Decodable {
    let items: [NativeYouTubeChannel]
    let nextPageToken: String
}
private struct NativeYouTubeSearchPage: Decodable {
    let items: [NativeYouTubeSearchItem]
    let nextPageToken: String
}
private struct NativeYouTubeSearchFailure: Decodable {
    let error: String?
}

@MainActor
final class NativeYouTubeSearchStore: ObservableObject {
    @Published private(set) var videos: [NativeYouTubeVideo] = []
    @Published private(set) var channels: [NativeYouTubeChannel] = []
    @Published private(set) var playlists: [NativeYouTubePlaylist] = []
    @Published private(set) var nextPageToken = ""
    @Published private(set) var isLoading = false
    @Published private(set) var message: String?
    @Published private(set) var hasSearched = false
    @Published private(set) var searchFailed = false

    private static var uploadCache: [String: (date: Date, page: NativeYouTubeSearchPage)] = [:]
    private static var blockedUntil = Date.distantPast
    private static var blockedMessage = ""
    private(set) var rateLimited = false

    private static func recordLimit(_ response: HTTPURLResponse?, message: String, quota: Bool) {
        let now = Date()
        var delay: TimeInterval = quota ? 300 : 60
        if let header = response?.value(forHTTPHeaderField: "Retry-After") {
            if let seconds = Double(header), seconds.isFinite, seconds >= 0 {
                delay = max(delay, seconds)
            } else {
                let parser = DateFormatter()
                parser.locale = Locale(identifier: "en_US_POSIX")
                parser.timeZone = TimeZone(secondsFromGMT: 0)
                parser.dateFormat = "EEE, dd MMM yyyy HH:mm:ss zzz"
                if let date = parser.date(from: header) { delay = max(delay, date.timeIntervalSince(now)) }
            }
        }
        let deadline = now.addingTimeInterval(delay)
        if deadline > blockedUntil {
            blockedUntil = deadline
            blockedMessage = message
        }
    }

    struct Category: Decodable, Identifiable { let id: String; let title: String }
    private struct CategoryPage: Decodable { let items: [Category] }
    @Published private(set) var categories: [Category] = []
    @Published private(set) var categoriesRegion = "US"
    @Published private(set) var categoriesLoading = false
    @Published private(set) var categoriesMessage: String?

    func loadCategories() async {
        guard !categoriesLoading, !isLoading else { return }
        if Date() < Self.blockedUntil { categoriesMessage = Self.blockedMessage; return }
        categoriesLoading = true
        categoriesMessage = nil
        defer { categoriesLoading = false }
        let proposed = Locale.current.region?.identifier.uppercased() ?? "US"
        let region = proposed.range(of: "^[A-Z]{2}$", options: .regularExpression) != nil ? proposed : "US"
        let lang = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
        var url = URLComponents(url: endpoint.deletingLastPathComponent().appendingPathComponent("video-categories"), resolvingAgainstBaseURL: false)!
        url.queryItems = [.init(name: "regionCode", value: region), .init(name: "hl", value: lang)]
        var request = URLRequest(url: url.url!, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 20)
        request.setValue("https://tifloacosta.com", forHTTPHeaderField: "Origin")
        do {
            let (data, response) = try await URLSession.shared.data(for: request)
            try Task.checkCancellation()
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else {
                if let http = response as? HTTPURLResponse, http.statusCode == 429 {
                    Self.recordLimit(http, message: MusicLocalized.message("YouTube ha alcanzado temporalmente su límite de solicitudes."), quota: false)
                }
                throw URLError(.badServerResponse)
            }
            let page = try JSONDecoder().decode(CategoryPage.self, from: data)
            var known = Set<String>()
            categories = page.items.filter { known.insert($0.id).inserted }
            categoriesRegion = region
            if categories.isEmpty { categoriesMessage = MusicLocalized.message("No se encontraron resultados.") }
        } catch {
            if !Task.isCancelled { categoriesMessage = MusicLocalized.message("No se pudo conectar con el servicio de YouTube. Comprueba la conexión.") }
        }
    }

    private var currentQuery = ""
    private var currentFilter = "video"
    private var currentChannelID: String?
    private var currentRecentUploads = false
    private var consumedPageTokens: Set<String> = []
    private let endpoint = URL(string: "https://youtube-auth.tifloacosta.com/search")!

    /// Retry once for transient transport/gateway failures, never for
    /// permission errors or exhausted search quota. This also avoids forcing
    /// a VoiceOver user to repeat the same search after a brief connection drop.
    private func fetchWithOneTransientRetry(
        _ request: URLRequest
    ) async throws -> (Data, URLResponse) {
        do {
            let first = try await URLSession.shared.data(for: request)
            if let response = first.1 as? HTTPURLResponse,
               [502, 503, 504].contains(response.statusCode) {
                try await Task.sleep(nanoseconds: 400_000_000)
                return try await URLSession.shared.data(for: request)
            }
            return first
        } catch let error as URLError
            where error.code == .timedOut ||
                  error.code == .networkConnectionLost ||
                  error.code == .cannotConnectToHost {
            try await Task.sleep(nanoseconds: 400_000_000)
            return try await URLSession.shared.data(for: request)
        }
    }

    func search(_ text: String, filter: String = "video", channelID: String? = nil,
                loadMore: Bool = false, recentUploads: Bool = false, forceRefresh: Bool = false) async {
        guard !isLoading else { return }
        rateLimited = false
        let cleanQuery = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let categoryBrowsing = filter.hasPrefix("category:") && cleanQuery.isEmpty
        if !loadMore && channelID == nil && cleanQuery.count < 2 && !categoryBrowsing {
            // Invalid new queries cannot leave an unrelated old result list.
            hasSearched = false
            searchFailed = false
            nextPageToken = ""
            videos = []
            channels = []
            playlists = []
            message = MusicLocalized.message(
                "Escribe al menos dos caracteres para buscar en YouTube.")
            return
        }
        if loadMore && nextPageToken.isEmpty { return }
        let requestedPageToken = loadMore ? nextPageToken : ""
        if !loadMore {
            consumedPageTokens.removeAll()
            searchFailed = false
            currentQuery = cleanQuery
            currentFilter = filter
            currentChannelID = channelID
            currentRecentUploads = recentUploads
            nextPageToken = ""
            videos = []
            channels = []
            playlists = []
            hasSearched = true
        }
        isLoading = true
        message = MusicLocalized.message("Buscando en YouTube.")
        defer { isLoading = false }
        do {
            let target = currentChannelID == nil
                ? endpoint : endpoint.deletingLastPathComponent().appendingPathComponent("channel-videos")
            var components = URLComponents(url: target, resolvingAgainstBaseURL: false)!
            components.queryItems = [URLQueryItem(name: "q", value: currentQuery)]
            if let channelID = currentChannelID {
                components.queryItems?.append(URLQueryItem(name: "channelId", value: channelID))
                if currentRecentUploads {
                    components.queryItems?.append(URLQueryItem(name: "uploads", value: "1"))
                }
            } else {
                components.queryItems?.append(URLQueryItem(name: "filter", value: currentFilter))
            }
            if loadMore {
                components.queryItems?.append(URLQueryItem(name: "pageToken", value: nextPageToken))
            }
            var request = URLRequest(url: components.url!)
            request.timeoutInterval = 20
            request.setValue("application/json", forHTTPHeaderField: "Accept")
            // El Worker solo acepta búsquedas del origen TifloAcosta.
            // URLSession no añade Origin automáticamente como un navegador.
            request.setValue("https://tifloacosta.com", forHTTPHeaderField: "Origin")
            let cacheKey = currentRecentUploads && currentQuery.isEmpty
                ? currentChannelID.map { $0 + ":" + requestedPageToken } : nil
            let page: NativeYouTubeSearchPage
            if !forceRefresh, let cacheKey, let cached = Self.uploadCache[cacheKey],
               Date().timeIntervalSince(cached.date) < 300 {
                page = cached.page
            } else {
                if Date() < Self.blockedUntil {
                    rateLimited = true
                    throw SearchError.message(MusicLocalized.message(Self.blockedMessage))
                }
            let (data, response) = try await fetchWithOneTransientRetry(request)
            let status = (response as? HTTPURLResponse)?.statusCode ?? 0
            guard (200...299).contains(status) else {
                let code = (try? JSONDecoder().decode(NativeYouTubeSearchFailure.self, from: data).error) ?? ""
                if code == "QUOTA_EXCEEDED" {
                    let key = "YouTube ha alcanzado temporalmente su límite de búsqueda."
                    Self.recordLimit(response as? HTTPURLResponse, message: key, quota: true)
                    rateLimited = true
                    throw SearchError.message(MusicLocalized.message(key))
                }
                if code == "SEARCH_UNAVAILABLE" || status == 503 {
                    throw SearchError.message(MusicLocalized.message(
                        "El servicio de búsqueda de YouTube no está disponible."))
                }
                if code == "RATE_LIMITED" || status == 429 {
                    let key = "Demasiadas búsquedas consecutivas. Inténtalo nuevamente más tarde."
                    Self.recordLimit(response as? HTTPURLResponse, message: key, quota: false)
                    rateLimited = true
                    throw SearchError.message(MusicLocalized.message(key))
                }
                if code == "ORIGIN_NOT_ALLOWED" || status == 403 {
                    throw SearchError.message(MusicLocalized.message(
                        "El servidor rechazó la solicitud de búsqueda de esta aplicación."))
                }
                throw SearchError.message(MusicLocalized.message(
                    "El servicio de YouTube devolvió un error al buscar."))
            }
            try Task.checkCancellation()
            page = try JSONDecoder().decode(NativeYouTubeSearchPage.self, from: data)
                if let cacheKey {
                    Self.uploadCache = Self.uploadCache.filter { Date().timeIntervalSince($0.value.date) < 300 }
                    if Self.uploadCache.count >= 128,
                       let oldest = Self.uploadCache.min(by: { $0.value.date < $1.value.date })?.key {
                        Self.uploadCache.removeValue(forKey: oldest)
                    }
                    Self.uploadCache[cacheKey] = (Date(), page)
                }
            }
            try Task.checkCancellation()
            // Deduplicate within the current page as well as across earlier
            // pages; one result must remain one VoiceOver focus stop.
            var videoIDs = Set(videos.map(\.id))
            for video in page.items.compactMap(NativeYouTubeVideo.init(result:)) {
                if videoIDs.insert(video.id).inserted { videos.append(video) }
            }
            var channelIDs = Set(channels.map(\.id))
            for channel in page.items.compactMap(NativeYouTubeChannel.init(search:)) {
                if channelIDs.insert(channel.id).inserted { channels.append(channel) }
            }
            var playlistIDs = Set(playlists.map(\.id))
            for playlist in page.items.compactMap(NativeYouTubePlaylist.init(search:)) {
                if playlistIDs.insert(playlist.id).inserted { playlists.append(playlist) }
            }
            // Avoid exposing a permanent "show more" action if the upstream
            // mistakenly sends the same pagination token twice.
            consumedPageTokens.insert(requestedPageToken)
            nextPageToken = page.nextPageToken == requestedPageToken ||
                consumedPageTokens.contains(page.nextPageToken) ? "" : page.nextPageToken
            searchFailed = false
            let count = videos.count + channels.count + playlists.count
            message = count == 0 ? MusicLocalized.message("No se encontraron resultados.")
                : MusicLocalized.format("%d resultados encontrados hasta el momento.", count)
        } catch {
            if error is CancellationError || (error as? URLError)?.code == .cancelled {
                message = nil
                return
            }
            searchFailed = true
            message = searchFailureMessage(error)
        }
    }

    /// Real network, TLS, service and decoding errors must not all be
    /// announced as "cannot connect". Do not record queries or API tokens.
    private func searchFailureMessage(_ error: Error) -> String {
        if let explicit = error as? SearchError { return explicit.localizedDescription }
        if error is DecodingError {
            return MusicLocalized.message(
                "El servicio de YouTube respondió, pero sus datos no pudieron interpretarse.")
        }
        if let network = error as? URLError {
            switch network.code {
            case .notConnectedToInternet, .dataNotAllowed, .networkConnectionLost:
                return MusicLocalized.message(
                    "El iPhone no tiene una conexión disponible para buscar en YouTube.")
            case .cannotFindHost, .dnsLookupFailed:
                return MusicLocalized.message(
                    "El iPhone no encuentra el servidor de búsqueda de YouTube.")
            case .timedOut, .cannotConnectToHost:
                return MusicLocalized.message(
                    "El servidor de búsqueda de YouTube no responde desde este dispositivo.")
            case .secureConnectionFailed, .serverCertificateUntrusted,
                 .serverCertificateHasBadDate, .serverCertificateHasUnknownRoot:
                return MusicLocalized.message(
                    "No se pudo establecer una conexión segura con el buscador de YouTube.")
            default:
                return MusicLocalized.message(
                    "Se produjo un error de comunicación con el buscador de YouTube.")
            }
        }
        return MusicLocalized.message(
            "No fue posible procesar la búsqueda de YouTube en este momento.")
    }

    private enum SearchError: LocalizedError {
        case message(String)
        var errorDescription: String? {
            if case .message(let value) = self { return value }
            return nil
        }
    }
}

/// Puente mínimo con la API IFrame oficial. Nunca representa pantallas HTML de la app.
@MainActor
final class NativeYouTubePlayerEngine: ObservableObject {
    @Published private(set) var ready = false
    @Published private(set) var muted: Bool? = nil
    @Published private(set) var webAudioMode: String? = nil
    var preparePlaybackAudio: (() -> Void)?
    static let webAudioModePreference = "native-youtube-web-audio-mode-v1"
    @Published private(set) var playing = false
    @Published private(set) var currentTime = 0.0
    @Published private(set) var duration = 0.0
    @Published private(set) var error: String?
    @Published private(set) var completedSequence = 0
    private var previousState = -1
    private var hasPlayed = false
    private var externallyPaused = false

    weak var webView: WKWebView?

    var percent: Int {
        guard duration > 0 else { return 0 }
        return min(100, max(0, Int((currentTime / duration * 100).rounded())))
    }

    func report(_ data: [String: Any]) {
        guard webView != nil else { return }
        if let isReady = data["ready"] as? Bool, ready != isReady { ready = isReady }
        if let value = data["muted"] as? Bool, muted != value { muted = value }
        if let value = data["audioMode"] as? String, webAudioMode != value { webAudioMode = value }
        if let state = data["state"] as? Int {
            if state == 1 {
                hasPlayed = true
                if externallyPaused {
                    // A delayed iframe status must not reclaim audio from a new player.
                    run("if(window.tifloPlayer){tifloPlayer.pauseVideo()}")
                } else {
                    claimAudioIfNeeded()
                }
            }
            if state == 0 && previousState != 0 && hasPlayed && error == nil && !externallyPaused {
                completedSequence += 1
                hasPlayed = false
            }
            previousState = state
            if playing != (state == 1 && !externallyPaused) {
                playing = state == 1 && !externallyPaused
            }
        }
        if let current = data["current"] as? Double, current.isFinite, currentTime != max(0, current) { currentTime = max(0, current) }
        if let total = data["duration"] as? Double, total.isFinite, duration != max(0, total) { duration = max(0, total) }
        if let errorCode = data["error"] as? Int {
            error = MusicLocalized.format("Este vídeo no puede reproducirse aquí (código %d). Puedes abrirlo en YouTube.", errorCode)
        }
    }

    private func claimAudioIfNeeded() {
        // Periodic iframe snapshots must not repeatedly cancel pending music or
        // rewrite the shared remote commands while the same video owns audio.
        guard NativeRemotePlaybackOwner.current != .youtube else { return }
        NativeRemotePlaybackOwner.onInterrupted(.youtube) { [weak self] in
            self?.pauseForOtherAudio()
        }
        NativeRemotePlaybackOwner.claim(.youtube)
        preparePlaybackAudio?()
    }

    private func run(_ script: String) {
        guard ready else { return }
        webView?.evaluateJavaScript(script, completionHandler: nil)
    }

    func toggle() {
        guard ready else { return }
        if externallyPaused || !playing { claimAudioIfNeeded() }
        if externallyPaused {
            externallyPaused = false
            run("if(window.tifloPlayer){tifloPlayer.playVideo()}")
        } else {
            run("if(window.tifloPlayer){if(tifloPlayer.getPlayerState()===1){tifloPlayer.pauseVideo()}else{tifloPlayer.playVideo()}}")
        }
    }

    func toggleMute() {
        guard let muted else { return }
        run(muted ? "if(window.tifloPlayer){tifloPlayer.unMute()}" : "if(window.tifloPlayer){tifloPlayer.mute()}")
    }

    func toggleWebAudioMode() {
        guard ready, !playing, let webAudioMode else { return }
        let next = webAudioMode == "playback" ? "ambient" : "playback"
        // This is a user-selected WebKit mode, not a change to system volume.
        // Read the actual mode back from the next iframe snapshot.
        UserDefaults.standard.set(next, forKey: Self.webAudioModePreference)
        run("try { if (navigator.audioSession) { navigator.audioSession.type = '\(next)'; } } catch(e) {}")
    }

    var webAudioModeActionTitle: String {
        let multimedia = webAudioMode != "playback"
        switch NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)) {
        case "en": return multimedia ? "Use media audio mode" : "Use ambient audio mode"
        case "pt": return multimedia ? "Usar modo de áudio multimédia" : "Usar modo de áudio ambiente"
        case "fr": return multimedia ? "Utiliser le mode audio multimédia" : "Utiliser le mode audio ambiant"
        case "it": return multimedia ? "Usa modalità audio multimediale" : "Usa modalità audio ambiente"
        case "de": return multimedia ? "Medien-Audiomodus verwenden" : "Umgebungs-Audiomodus verwenden"
        default: return multimedia ? "Usar modo de audio multimedia" : "Usar modo de audio ambiente"
        }
    }

    var webAudioModeExplanation: String {
        switch NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)) {
        case "en": return "Pause to change the audio mode. Media mode may help when the phone is silent, but may change mixing with VoiceOver. Ambient mode respects silent mode."
        case "pt": return "Pause para alterar o modo de áudio. O modo multimédia pode ajudar quando o telefone está em silêncio, mas pode alterar a mistura com o VoiceOver. O modo ambiente respeita o modo silencioso."
        case "fr": return "Mettez en pause pour changer le mode audio. Le mode multimédia peut aider en mode silencieux, mais modifier le mélange avec VoiceOver. Le mode ambiant respecte le mode silencieux."
        case "it": return "Metti in pausa per cambiare modalità audio. La modalità multimediale può aiutare in modalità silenziosa, ma modificare la riproduzione insieme a VoiceOver. La modalità ambiente rispetta il silenzioso."
        case "de": return "Pausiere, um den Audiomodus zu ändern. Der Medienmodus kann im Stummmodus helfen, aber die Mischung mit VoiceOver ändern. Der Umgebungsmodus respektiert den Stummmodus."
        default: return "Pausa el vídeo para cambiar el modo de audio. El modo multimedia puede ayudar si el iPhone está en silencio, pero puede cambiar la mezcla con VoiceOver. El modo ambiente respeta el modo silencio."
        }
    }

    var muteActionTitle: String {
        let activate = muted == true
        switch NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)) {
        case "en": return activate ? "Unmute video" : "Mute video"
        case "pt": return activate ? "Ativar som do vídeo" : "Silenciar vídeo"
        case "fr": return activate ? "Réactiver le son de la vidéo" : "Couper le son de la vidéo"
        case "it": return activate ? "Riattiva audio del video" : "Disattiva audio del video"
        case "de": return activate ? "Videoton einschalten" : "Videoton stummschalten"
        default: return activate ? "Activar sonido del vídeo" : "Silenciar vídeo"
        }
    }

    func handOffToExternalPlayer() {
        pauseForOtherAudio()
        NativeRemotePlaybackOwner.release(.youtube)
    }

    func pauseForOtherAudio() {
        externallyPaused = true
        run("if(window.tifloPlayer){tifloPlayer.pauseVideo()}")
        playing = false
    }
    func loadVideo(id: String) {
        guard NativeYouTubeVideo.validID(id) else { return }
        previousState = -1
        hasPlayed = false
        externallyPaused = false
        playing = false
        currentTime = 0
        duration = 0
        error = nil
        muted = nil
        run("if(window.tifloPlayer){tifloPlayer.loadVideoById('\(id)')}")
    }
    func seek(seconds: Int) {
        run("if(window.tifloPlayer){tifloPlayer.seekTo(Math.max(0,tifloPlayer.getCurrentTime()+(\(seconds))),true)}")
    }
    func seek(toSeconds seconds: Double) {
        guard seconds.isFinite else { return }
        let clamped = max(0, seconds)
        run("if(window.tifloPlayer){tifloPlayer.seekTo(\(clamped),true)}")
    }
    func seek(percent: Int) {
        let clamped = min(100, max(0, percent))
        run("if(window.tifloPlayer){tifloPlayer.seekTo(tifloPlayer.getDuration()*\(clamped)/100,true)}")
    }
    func stop() {
        externallyPaused = true
        playing = false
        NativeRemotePlaybackOwner.release(.youtube)
        hasPlayed = false // Closing a player must never advance the playlist.
        webView?.evaluateJavaScript("if(window.tifloPlayer){tifloPlayer.stopVideo()}", completionHandler: nil)
        webView = nil
        ready = false
    }
}

private struct NativeYouTubeOfficialPlayer: UIViewRepresentable {
    let videoID: String
    @ObservedObject var engine: NativeYouTubePlayerEngine

    func makeCoordinator() -> Coordinator { Coordinator(engine: engine) }

    func makeUIView(context: Context) -> WKWebView {
        let content = WKUserContentController()
        content.add(context.coordinator, name: "tifloPlayerEvents")
        let configuration = WKWebViewConfiguration()
        configuration.userContentController = content
        configuration.allowsInlineMediaPlayback = true
        // El toque se realiza en el botón nativo; evaluateJavaScript no es
        // un gesto de usuario dentro del iframe y no debe quedar bloqueado.
        configuration.mediaTypesRequiringUserActionForPlayback = []
        engine.preparePlaybackAudio = { [weak coordinator = context.coordinator] in
            coordinator?.configureMixableAudio()
        }
        let view = WKWebView(frame: .zero, configuration: configuration)
        view.scrollView.isScrollEnabled = false
        view.isOpaque = false
        view.backgroundColor = .black
        // El reproductor visual permanece visible; VoiceOver utiliza exclusivamente
        // los controles SwiftUI nativos para no quedarse atrapado en WebKit.
        view.isAccessibilityElement = false
        view.accessibilityElementsHidden = true
        engine.webView = view
        // En WKWebView el vídeo usa su propia sesión de audio, distinta de la
        // sesión nativa. Al activar VoiceOver, solicitar a WebKit audio mezclable
        // también dentro de la página que aloja el iframe oficial.
        // El modo ambiente respeta el interruptor de silencio de iOS.
        let preferredMode = UserDefaults.standard.string(forKey: NativeYouTubePlayerEngine.webAudioModePreference)
        let voiceOverAudioPolicy: String
        if preferredMode == "playback" {
            voiceOverAudioPolicy = "try { if (navigator.audioSession) { navigator.audioSession.type = 'playback'; } } catch(e) {}"
        } else if preferredMode == "ambient" || UIAccessibility.isVoiceOverRunning {
            voiceOverAudioPolicy = "try { if (navigator.audioSession) { navigator.audioSession.type = 'ambient'; } } catch(e) {}"
        } else {
            voiceOverAudioPolicy = ""
        }
        // No reproducir automáticamente. Mantener el iframe completo, controles,
        // marca y enlaces oficiales de YouTube, sin superposiciones visuales.
        let html = """
        <!doctype html><html lang="es"><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <script>\(voiceOverAudioPolicy)</script>
        <style>html,body,#player{margin:0;width:100%;height:100%;background:#000;overflow:hidden}</style></head>
        <body><div id="player"></div><script src="https://www.youtube.com/iframe_api"></script>
        <script>
        window.tifloPlayer=null;
        function sendState(){
          if(!window.tifloPlayer || !tifloPlayer.getPlayerState)return;
          try{window.webkit.messageHandlers.tifloPlayerEvents.postMessage({
            ready:true,state:tifloPlayer.getPlayerState(),
            current:tifloPlayer.getCurrentTime(),duration:tifloPlayer.getDuration(),
            muted:typeof tifloPlayer.isMuted==="function"?tifloPlayer.isMuted():null,
            audioMode:navigator.audioSession?navigator.audioSession.type:null
          });}catch(e){}
        }
        function onYouTubeIframeAPIReady(){
          window.tifloPlayer=new YT.Player('player',{
            videoId:'\(videoID)',
            width:'100%',height:'100%',
            playerVars:{playsinline:1,controls:1,enablejsapi:1,autoplay:0,origin:'https://tifloacosta.com'},
            events:{onReady:sendState,onStateChange:sendState,
              onError:function(event){
                window.webkit.messageHandlers.tifloPlayerEvents.postMessage({error:event.data});
              }}
          });
        }
        setInterval(sendState,1000);
        </script></body></html>
        """
        view.loadHTMLString(html, baseURL: URL(string: "https://tifloacosta.com/")!)
        return view
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.evaluateJavaScript("if(window.tifloPlayer){tifloPlayer.stopVideo()}", completionHandler: nil)
        uiView.stopLoading()
        uiView.loadHTMLString("", baseURL: nil)
        uiView.configuration.userContentController.removeScriptMessageHandler(forName: "tifloPlayerEvents")
        coordinator.restoreAudioConfiguration()
    }

    final class Coordinator: NSObject, WKScriptMessageHandler {
        let engine: NativeYouTubePlayerEngine
        private var previousAudio: (category: AVAudioSession.Category,
                                    mode: AVAudioSession.Mode,
                                    options: AVAudioSession.CategoryOptions)?
        private var ownerAtConfiguration: NativeRemotePlaybackOwner.Destination?

        init(engine: NativeYouTubePlayerEngine) { self.engine = engine }

        func configureMixableAudio() {
            guard NativeRemotePlaybackOwner.current == .youtube else { return }
            let session = AVAudioSession.sharedInstance()
            if previousAudio != nil && session.category == .playback && session.mode == .moviePlayback && session.categoryOptions == [.mixWithOthers] { return }
            let prior = (category: session.category, mode: session.mode,
                         options: session.categoryOptions)
            do {
                // Evitar una sesión exclusiva que silencie la voz del lector de pantalla.
                try session.setCategory(.playback, mode: .moviePlayback, options: [.mixWithOthers])
                try session.setActive(true)
                previousAudio = prior
                ownerAtConfiguration = NativeRemotePlaybackOwner.current
            } catch {
                try? session.setCategory(prior.category, mode: prior.mode, options: prior.options)
            }
        }

        func restoreAudioConfiguration() {
            guard let prior = previousAudio else { return }
            let owner = NativeRemotePlaybackOwner.current
            // A different player may acquire the shared session while this
            // iframe is closing. Preserve the new owner's audio mode.
            if let owner, owner != .youtube {
                previousAudio = nil
                ownerAtConfiguration = nil
                return
            }
            let session = AVAudioSession.sharedInstance()
            // Do not restore a snapshot over a session changed elsewhere.
            if session.category == .playback && session.mode == .moviePlayback && session.categoryOptions == [.mixWithOthers] {
                try? session.setCategory(prior.category, mode: prior.mode, options: prior.options)
            }
            previousAudio = nil
            ownerAtConfiguration = nil
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let data = message.body as? [String: Any] else { return }
            Task { @MainActor in engine.report(data) }
        }
    }
}

struct NativeYouTubePlayerScreen: View {
    @EnvironmentObject private var account: NativeYouTubeAccountStore
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var editingComment = false
    @State private var commentText = ""
    let video: NativeYouTubeVideo
    let playlist: [NativeYouTubeVideo]
    @State private var currentVideo: NativeYouTubeVideo
    @State private var currentPlaylistIndex: Int
    @Environment(\.openURL) private var openURL
    @Environment(\.dismiss) private var dismiss
    @StateObject private var engine = NativeYouTubePlayerEngine()
    @ObservedObject private var personalLibrary = NativeYouTubePersonalLibrary.shared
    @State private var resumeApplied = false
    @State private var observedLocalPlayback = false
    @State private var lastLocalCheckpoint = Date.distantPast
    @State private var lastLocalPosition: Double = 0
    @State private var lastLocalDuration: Double = 0
    private var mayRecordProgress: Bool { personalLibrary.progressRecording && !account.authenticated }

    @State private var detailsVideo: NativeYouTubeVideo?
    @State private var commentsVideo: NativeYouTubeVideo?
    @State private var choosingSubtitles = false
    @State private var announceSubtitles = false
    @State private var subtitles: [NativeVideoSubtitle] = []
    @State private var activeSubtitle = ""
    @State private var subtitleStatus: LocalizedStringKey?

    init(video: NativeYouTubeVideo, playlist: [NativeYouTubeVideo] = [],
         playlistStartIndex: Int? = nil) {
        self.video = video
        self.playlist = playlist
        _currentVideo = State(initialValue: video)
        let index = playlistStartIndex.flatMap { playlist.indices.contains($0) ? $0 : nil }
            ?? playlist.firstIndex(where: { $0.id == video.id })
            ?? -1
        _currentPlaylistIndex = State(initialValue: index)
    }

    private func saveLocalProgress() {
        guard mayRecordProgress, observedLocalPlayback else { return }
        personalLibrary.rememberPlayback(currentVideo, seconds: lastLocalPosition, duration: lastLocalDuration)
    }

    private func resetLocalProgressObservation() {
        observedLocalPlayback = false
        lastLocalPosition = 0
        lastLocalDuration = 0
        lastLocalCheckpoint = .distantPast
    }

    private func advancePlaylist() {
        guard playlist.indices.contains(currentPlaylistIndex) else { return }
        let next = currentPlaylistIndex + 1
        guard playlist.indices.contains(next) else { return }
        saveLocalProgress()
        resetLocalProgressObservation()
        currentPlaylistIndex = next
        currentVideo = playlist[next]
        resumeApplied = true // A playlist always starts the next video at its beginning.
        engine.loadVideo(id: currentVideo.id)
        speak(MusicLocalized.format("Siguiente vídeo de la lista: %@.", currentVideo.title))
    }

    private func speak(_ text: String) {
        UIAccessibility.post(notification: .announcement, argument: text)
    }

    private func changePosition(_ delta: Int) {
        let next = min(100, max(0, engine.percent + delta))
        engine.seek(percent: next)
        speak(MusicLocalized.format("Posición: %d por ciento.", next))
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: TifloVisual.sectionSpacing) {
                Text(currentVideo.title)
                    .font(.title3.bold())
                    .foregroundStyle(TifloVisual.primaryText)
                    .accessibilityAddTraits(.isHeader)

                NativeYouTubeOfficialPlayer(videoID: currentVideo.id, engine: engine)
                    .frame(height: 225)
                    // El reproductor oficial queda fuera del foco de VoiceOver.
                    .accessibilityHidden(true)
                    .onChange(of: engine.ready) { _, ready in
                        guard ready, !resumeApplied else { return }
                        resumeApplied = true
                        guard mayRecordProgress else { return }
                        let seconds = personalLibrary.resumeSeconds(currentVideo.id)
                        if seconds >= 5 {
                            engine.seek(toSeconds: seconds)
                            speak(MusicLocalized.format("Continuar viendo desde %@.", NativeYouTubeTime.spoken(seconds)))
                        }
                    }
                    .onChange(of: engine.completedSequence) { _, _ in
                        advancePlaylist()
                    }

                if let error = engine.error {
                    Text(error).foregroundStyle(TifloVisual.secondaryText)
                }

                // Los tres controles en una fila reducían la palabra «Reproducir»
                // a varias líneas en el iPhone. Los ajustes de accesibilidad
                // apilan los saltos de 30 segundos sin perder acciones de VoiceOver.
                VStack(spacing: 8) {
                    Button {
                        engine.toggle()
                    } label: {
                        Text(MusicLocalized.message(engine.playing ? "Pausar" : "Reproducir"))
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .disabled(!engine.ready)
                    if engine.ready, engine.muted != nil {
                        Button(engine.muteActionTitle) { engine.toggleMute() }
                            .buttonStyle(TifloSecondaryActionStyle())
                    }
                    if engine.ready, engine.webAudioMode != nil {
                        Button(engine.webAudioModeActionTitle) { engine.toggleWebAudioMode() }
                            .disabled(engine.playing)
                            .accessibilityHint(engine.webAudioModeExplanation)
                        Text(engine.webAudioModeExplanation)
                            .font(.footnote)
                    }

                    AnyLayout(
                        dynamicTypeSize.isAccessibilitySize
                            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
                            : AnyLayout(HStackLayout(spacing: 8))
                    ) {
                        Button {
                            engine.seek(seconds: -30)
                        } label: {
                            Text("Retroceder 30 s")
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .accessibilityLabel("Retroceder 30 segundos")
                        .disabled(!engine.ready)

                        Button {
                            engine.seek(seconds: 30)
                        } label: {
                            Text("Avanzar 30 s")
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .accessibilityLabel("Avanzar 30 segundos")
                        .disabled(!engine.ready)
                    }
                }
                .buttonStyle(TifloSecondaryActionStyle())

                Text(MusicLocalized.format("Posición: %d por ciento", engine.percent))
                    .font(.body.weight(.semibold))
                    .foregroundStyle(TifloVisual.primaryText)
                    .padding(.vertical, 12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .accessibilityLabel("Posición del vídeo")
                    .accessibilityValue(MusicLocalized.format("%d por ciento", engine.percent))
                    .accessibilityAdjustableAction { direction in
                        guard engine.ready && engine.duration > 0 else { return }
                        switch direction {
                        case .increment: changePosition(10)
                        case .decrement: changePosition(-10)
                        @unknown default: break
                        }
                    }

                if engine.duration > 0 {
                    NativeYouTubeTimeProgress(elapsed: engine.currentTime, duration: engine.duration)
                }

                Button("Abrir archivo de subtítulos") { choosingSubtitles = true }
                    .buttonStyle(TifloSecondaryActionStyle())
                if !subtitles.isEmpty {
                    Toggle("Leer subtítulos con VoiceOver", isOn: $announceSubtitles)
                    if !activeSubtitle.isEmpty { Text(activeSubtitle) }
                }
                if let subtitleStatus { Text(subtitleStatus) }

                Button("Detalles del vídeo") { detailsVideo = currentVideo }
                    .buttonStyle(TifloSecondaryActionStyle())
                Button(nativeCommentCopy(0)) { commentsVideo = currentVideo }
                    .buttonStyle(TifloSecondaryActionStyle())

                Button(personalLibrary.isWatchLater(currentVideo.id)
                    ? MusicLocalized.message("Quitar de Ver después") : MusicLocalized.message("Guardar para ver después")) {
                    personalLibrary.toggleWatchLater(currentVideo)
                }
                .buttonStyle(TifloSecondaryActionStyle())

                if mayRecordProgress && personalLibrary.resumeSeconds(currentVideo.id) > 0 {
                    Button("Empezar vídeo desde el principio") {
                        engine.seek(toSeconds: 0)
                        personalLibrary.clearProgress(currentVideo.id)
                    }
                    .buttonStyle(TifloSecondaryActionStyle())
                }

                Divider()
                Text("Interacción con YouTube")
                    .font(.headline)
                    .foregroundStyle(TifloVisual.primaryText)
                    .accessibilityAddTraits(.isHeader)
                if let message = account.message {
                    Text(message)
                        .foregroundStyle(TifloVisual.secondaryText)
                        .accessibilityAddTraits(.updatesFrequently)
                }
                if account.authenticated && (account.subscribed == nil || account.rating == nil) {
                    Button("Reintentar consulta de Me gusta y suscripciones") {
                        Task { await account.loadState(videoID: currentVideo.id) }
                    }
                    .disabled(account.busy)
                    .buttonStyle(TifloSecondaryActionStyle())
                }
                if !account.authenticated {
                    Text("Para indicar Me gusta, suscribirte o comentar, debes iniciar sesión en Google. Buscar y reproducir vídeos no requiere una cuenta.")
                        .foregroundStyle(TifloVisual.secondaryText)
                    Button(MusicLocalized.message(account.busy ? "Conectando con Google" : "Iniciar sesión con Google")) {
                        account.signIn(videoID: currentVideo.id)
                    }
                    .disabled(account.busy)
                    .buttonStyle(TifloSecondaryActionStyle())
                } else {
                    if let subscribed = account.subscribed {
                        Button(MusicLocalized.message(subscribed ? "Cancelar suscripción al canal" : "Suscribirse al canal")) {
                            Task { await account.setSubscribed(!subscribed, videoID: currentVideo.id) }
                        }
                        .disabled(account.busy)
                        .buttonStyle(TifloSecondaryActionStyle())
                    }
                    if let rating = account.rating {
                        Button(rating == "like" ? "Quitar Me gusta" : "Me gusta") {
                            Task { await account.setLiked(rating != "like", videoID: currentVideo.id) }
                        }
                        .disabled(account.busy)
                        .buttonStyle(TifloSecondaryActionStyle())
                    }
                    Button("Comentar") {
                        editingComment.toggle()
                    }
                    .disabled(account.busy)
                    .buttonStyle(TifloSecondaryActionStyle())
                    if editingComment {
                        Text(MusicLocalized.format("Comentario público en el vídeo: %@", currentVideo.title))
                            .foregroundStyle(TifloVisual.secondaryText)
                        TextEditor(text: $commentText)
                            .frame(minHeight: 120)
                            .overlay(RoundedRectangle(cornerRadius: 8).stroke(TifloVisual.border))
                            .accessibilityLabel("Escribir comentario en YouTube")
                        Button("Publicar comentario") {
                            Task {
                                if await account.publishComment(commentText, videoID: currentVideo.id) {
                                    commentText = ""
                                    editingComment = false
                                }
                            }
                        }
                        .disabled(commentText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || account.busy)
                        .buttonStyle(TifloSecondaryActionStyle())
                        Button("Cancelar comentario") {
                            editingComment = false
                        }
                        .buttonStyle(TifloSecondaryActionStyle())
                    }
                    Button("Cerrar sesión de YouTube") {
                        account.signOut()
                        editingComment = false
                        commentText = ""
                    }
                    .buttonStyle(TifloSecondaryActionStyle())
                }
                Button("Compartir vídeo") { NativeShare.present(url: currentVideo.url) }
                    .buttonStyle(TifloSecondaryActionStyle())
                Button("Abrir en YouTube") {
                    saveLocalProgress()
                    engine.handOffToExternalPlayer()
                    openURL(currentVideo.url)
                }
                    .buttonStyle(TifloSecondaryActionStyle())
            }
            .padding(16)
        }
        .tifloScreenSurface()
        .navigationTitle("Reproductor accesible")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button("Cerrar") { engine.stop(); dismiss() }
            }
        }
        .fileImporter(isPresented: $choosingSubtitles, allowedContentTypes: NativeVideoSubtitle.fileTypes) { result in
            do {
                subtitles = try NativeVideoSubtitle.read(from: result.get())
                activeSubtitle = ""
                subtitleStatus = nil
            } catch {
                subtitleStatus = "No se pudo leer el archivo de subtítulos."
            }
        }
        .onChange(of: currentVideo.id) { _, _ in
            subtitles = []
            activeSubtitle = ""
            subtitleStatus = nil
        }
        .onChange(of: account.sessionGeneration) { _, _ in resetLocalProgressObservation() }
        .onChange(of: personalLibrary.progressRecording) { _, _ in resetLocalProgressObservation() }
        .onChange(of: engine.playing) { _, playing in
            if playing && mayRecordProgress { observedLocalPlayback = true }
            else if !playing { saveLocalProgress() }
        }
        .onChange(of: engine.currentTime) { _, time in
            if mayRecordProgress && observedLocalPlayback && time.isFinite &&
                engine.duration.isFinite && engine.duration > 0 && time >= 0 && time <= engine.duration {
                lastLocalPosition = time
                lastLocalDuration = engine.duration
                if Date().timeIntervalSince(lastLocalCheckpoint) >= 15 {
                    saveLocalProgress()
                    lastLocalCheckpoint = Date()
                }
            }
            guard time.isFinite, !subtitles.isEmpty else { return }
            let caption = subtitles.filter { $0.start <= time && time < $0.end }
                .map(\.text).joined(separator: "\n")
            guard caption != activeSubtitle else { return }
            activeSubtitle = caption
            if announceSubtitles && engine.playing && UIAccessibility.isVoiceOverRunning && !caption.isEmpty {
                UIAccessibility.post(notification: .announcement, argument: caption)
            }
        }
        .sheet(item: $detailsVideo) { video in
            NavigationStack { NativeYouTubeVideoDetailsScreen(video: video) }
        }
        .sheet(item: $commentsVideo) { video in
            NavigationStack { NativeYouTubeCommentsScreen(video: video) }
                .environmentObject(account)
        }
        .task(id: currentVideo.id) {
            await account.verifySession()
            await account.loadState(videoID: currentVideo.id)
        }
        .onDisappear {
            saveLocalProgress()
            engine.stop()
        }
    }
}


// Public comments are held only in this screen; no persistent comment cache.
struct NativeYouTubeComment: Decodable, Identifiable {
    let id: String
    let author: String
    let text: String
    let publishedAt: String
    let replyCount: Int
}
struct NativeYouTubeCommentPage: Decodable {
    let items: [NativeYouTubeComment]
    let nextPageToken: String
}
struct NativeYouTubeCommentFailure: LocalizedError {
    let message: String
    var errorDescription: String? { message }
}

private func nativeCommentCopy(_ key: Int) -> String {
    let language = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
    let i = ["es","en","fr","de","it","pt"].firstIndex(of: language) ?? 0
    return [
        ["Comentarios","Comments","Commentaires","Kommentare","Commenti","Comentários"],
        ["Consultar comentarios","Load comments","Consulter les commentaires","Kommentare laden","Carica commenti","Consultar comentários"],
        ["Más resultados","More results","Plus de résultats","Weitere Ergebnisse","Altri risultati","Mais resultados"],
        ["No hay resultados.","No results.","Aucun résultat.","Keine Ergebnisse.","Nessun risultato.","Sem resultados."],
        ["Respuestas","Replies","Réponses","Antworten","Risposte","Respostas"],
        ["Consultar respuestas","Load replies","Consulter les réponses","Antworten laden","Carica risposte","Consultar respostas"],
        ["Escribir respuesta pública","Write a public reply","Écrire une réponse publique","Öffentliche Antwort schreiben","Scrivi una risposta pubblica","Escrever resposta pública"],
        ["Publicar respuesta","Publish reply","Publier la réponse","Antwort veröffentlichen","Pubblica risposta","Publicar resposta"],
        ["La respuesta será pública en YouTube.","Your reply will be public on YouTube.","Votre réponse sera publique sur YouTube.","Deine Antwort wird auf YouTube öffentlich sein.","La risposta sarà pubblica su YouTube.","A resposta será pública no YouTube."],
        ["Respuesta publicada.","Reply published.","Réponse publiée.","Antwort veröffentlicht.","Risposta pubblicata.","Resposta publicada."],
        ["Comprueba las respuestas antes de volver a publicar.","Check the replies before posting again.","Vérifiez les réponses avant de republier.","Prüfe die Antworten vor erneutem Veröffentlichen.","Controlla le risposte prima di pubblicare di nuovo.","Verifica as respostas antes de publicar novamente."],
        ["Inicia sesión con Google para responder.","Sign in with Google to reply.","Connectez-vous avec Google pour répondre.","Melde dich bei Google an, um zu antworten.","Accedi con Google per rispondere.","Inicia sessão com Google para responder."],
        ["Actualizando…","Loading…","Chargement…","Wird geladen…","Caricamento…","A carregar…"],
        ["Cerrar","Close","Fermer","Schließen","Chiudi","Fechar"]
    ][key][i]
}

@MainActor
private struct NativeYouTubeCommentsScreen: View {
    let video: NativeYouTubeVideo
    var parent: NativeYouTubeComment? = nil
    @EnvironmentObject private var account: NativeYouTubeAccountStore
    @Environment(\.dismiss) private var dismiss
    @State private var items: [NativeYouTubeComment] = []
    @State private var token = ""
    @State private var consumed = Set<String>()
    @State private var loaded = false
    @State private var loading = false
    @State private var sending = false
    @State private var refreshRequired = false
    @State private var status = ""
    @State private var draft = ""
    @State private var confirm = false

    private func load(more: Bool = false) {
        guard !loading, !sending, !more || (!token.isEmpty && !consumed.contains(token)) else { return }
        let requested = more ? token : ""
        loading = true
        status = ""
        Task {
            defer { loading = false }
            do {
                let page = try await account.commentPage(videoID: video.id, parentID: parent?.id, pageToken: requested)
                try Task.checkCancellation()
                if !more { items = []; consumed = [] }
                consumed.insert(requested)
                var known = Set(items.map(\.id))
                items += page.items.filter { known.insert($0.id).inserted }
                token = consumed.contains(page.nextPageToken) ? "" : page.nextPageToken
                loaded = true
                if !more { refreshRequired = false }
            } catch is CancellationError {} catch { status = error.localizedDescription }
        }
    }

    private func send() {
        guard let parent, account.authenticated, !account.busy, !sending, !refreshRequired else { return }
        let text = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, text.utf16.count <= 10000 else { return }
        sending = true
        refreshRequired = true
        Task {
            defer { sending = false }
            do {
                try await account.publishReply(text, videoID: video.id, parentID: parent.id)
                draft = ""
                status = nativeCommentCopy(9) + " " + nativeCommentCopy(10)
            } catch is CancellationError {
                status = nativeCommentCopy(10)
            } catch { status = error.localizedDescription + " " + nativeCommentCopy(10) }
        }
    }

    var body: some View {
        List {
            Text(video.title).accessibilityAddTraits(.isHeader)
            if let parent {
                Text(parent.author).accessibilityAddTraits(.isHeader)
                Text(parent.text)
            }
            Button(nativeCommentCopy(parent == nil ? 1 : 5)) { load() }.disabled(loading || sending)
            if loading || sending { ProgressView(nativeCommentCopy(12)) }
            if loaded && items.isEmpty { Text(nativeCommentCopy(3)) }
            ForEach(items) { item in
                VStack(alignment: .leading, spacing: 6) {
                    Text(item.author).font(.headline)
                    Text(item.text).textSelection(.enabled)
                    if !item.publishedAt.isEmpty { Text(item.publishedAt).font(.caption) }
                    if parent == nil {
                        NavigationLink(nativeCommentCopy(4) + ": \(item.replyCount)") {
                            NativeYouTubeCommentsScreen(video: video, parent: item)
                        }
                    }
                }
            }
            if !token.isEmpty {
                Button(nativeCommentCopy(2)) { load(more: true) }.disabled(loading || sending)
            }
            if parent != nil {
                if account.authenticated {
                    TextField(nativeCommentCopy(6), text: $draft, axis: .vertical)
                        .disabled(sending)
                    Button(nativeCommentCopy(7)) { confirm = true }
                        .disabled(draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
                                  draft.utf16.count > 10000 || sending || loading || account.busy || refreshRequired)
                } else {
                    Text(nativeCommentCopy(11))
                }
            }
            if !status.isEmpty { Text(status).accessibilityAddTraits(.updatesFrequently) }
        }
        .navigationTitle(nativeCommentCopy(parent == nil ? 0 : 4))
        .tifloScreenSurface()
        .toolbar { ToolbarItem(placement: .topBarTrailing) {
            Button(nativeCommentCopy(13)) { dismiss() }.disabled(sending)
        } }
        .interactiveDismissDisabled(sending)
        .onChange(of: account.sessionGeneration) { _, _ in draft = ""; confirm = false }
        .confirmationDialog(nativeCommentCopy(8), isPresented: $confirm, titleVisibility: .visible) {
            Button(nativeCommentCopy(7)) { send() }
        }
    }
}
