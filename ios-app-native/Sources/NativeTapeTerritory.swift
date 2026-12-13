import SwiftUI
import Foundation

struct NativeTapeTerritoryCatalogue: Decodable {
    struct Film: Decodable, Identifiable {
        struct Version: Decodable {
            let id: String
            let url: URL
        }

        let slug: String
        let title: String
        let year: Int
        let synopsis: String?
        let versions: [Version]
        var id: String { slug }

        /// Read the publisher's actual downloadable audio link, not an inferred HLS URL.
        static func soundtrackURL(in html: String) -> URL? {
            guard let regex = try? NSRegularExpression(pattern: #"(?is)<a\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>\s*Download the soundtrack\s*</a>"#) else { return nil }
            let matches = regex.matches(in: html, range: NSRange(html.startIndex..., in: html))
            let urls = Set(matches.compactMap { match -> URL? in
                guard let range = Range(match.range(at: 1), in: html),
                      let url = URL(string: String(html[range]).replacingOccurrences(of: "&amp;", with: "&"),
                                    relativeTo: URL(string: "https://tapeterritory.com/"))?.absoluteURL,
                      url.scheme == "https", url.host == "tapeterritory.com", url.port == nil,
                      url.user == nil, url.password == nil, url.fragment == nil,
                      url.path.range(of: #"^/restored-audio/[A-Za-z0-9_.-]+[.]described[.]m4a$"#, options: .regularExpression) != nil else { return nil }
                return url
            })
            return urls.count == 1 ? urls.first : nil
        }

        func describedDownload(allowsCellular: Bool) async throws -> URL? {
            guard describedStream != nil, let page = URL(string: "https://tapeterritory.com/film/" + slug) else { return nil }
            let configuration = URLSessionConfiguration.ephemeral
            configuration.allowsCellularAccess = allowsCellular
            configuration.urlCredentialStorage = nil
            configuration.httpShouldSetCookies = false
            let session = URLSession(configuration: configuration, delegate: NativeTapeTerritoryNoRedirect(), delegateQueue: nil)
            defer { session.invalidateAndCancel() }
            let (bytes,response) = try await session.bytes(for: URLRequest(url: page))
            guard let http = response as? HTTPURLResponse, http.statusCode == 200,
                  http.url == page, http.mimeType == "text/html" else { return nil }
            var data = Data()
            for try await byte in bytes {
                guard data.count < 1_000_000 else { return nil }
                data.append(byte)
            }
            try Task.checkCancellation()
            return Self.soundtrackURL(in: String(decoding: data, as: UTF8.self))
        }

        var describedStream: URL? {
            guard slug.range(of: #"^[a-z0-9-]+$"#, options: .regularExpression) != nil else { return nil }
            return versions.first {
                $0.id == "described" && $0.url.scheme == "https" &&
                $0.url.host == "tapeterritory.com" && $0.url.port == nil && $0.url.user == nil && $0.url.password == nil && $0.url.fragment == nil &&
                $0.url.path == "/apple/\(slug)/described.m3u8"
            }?.url
        }
    }

    let films: [Film]
    static func fetchFilms() async throws -> [Film] {
        let endpoint = URL(string: "https://tapeterritory.com/api/apple/catalog")!
        let (data, response) = try await URLSession.shared.data(from: endpoint)
        guard (response as? HTTPURLResponse)?.statusCode == 200,
              response.url?.host == endpoint.host, data.count < 1_000_000 else {
            throw URLError(.badServerResponse)
        }
        let catalogue = try JSONDecoder().decode(NativeTapeTerritoryCatalogue.self, from: data)
        try Task.checkCancellation()
        var seen: Set<String> = []
        let described = catalogue.films.filter {
            $0.describedStream != nil && !$0.title.isEmpty && seen.insert($0.id).inserted
        }
        guard !described.isEmpty else { throw URLError(.cannotParseResponse) }
        return described
    }
}

@MainActor
struct NativeTapeTerritoryScreen: View {
    @ObservedObject private var player = NativeCinemaAudioPlayer.shared
    @ObservedObject private var library = NativeCinemaLocalLibrary.shared
    @State private var films: [NativeTapeTerritoryCatalogue.Film] = []
    @State private var query = ""
    @State private var failed = false
    @State private var playbackFailed = false
    @State private var loading = false
    @State private var selectedDownload: NativeTapeTerritoryCatalogue.Film?
    @State private var confirmDownload = false
    @State private var downloadTask: Task<Void,Never>?
    @State private var downloadStatus = ""
    @ObservedObject private var recents = NativeCinemaRecentStore.shared
    @State private var selectedPlayback: NativeCinemaPlaybackRequest?
    @State private var returnFilmID: String?
    @AccessibilityFocusState(for: .voiceOver) private var focusedFilmID: String?
    init(query: String = "", initialFilms: [NativeTapeTerritoryCatalogue.Film] = []) {
        _query = State(initialValue: query)
        _films = State(initialValue: initialFilms)
    }

    private var matches: [NativeTapeTerritoryCatalogue.Film] {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return films.filter {
            NativeCinemaRules.matches(term, fields: [$0.title, String($0.year)])
        }
    }

    var body: some View {
        List {
            Link("Audiodescripción de Tape Territory", destination: URL(string: "https://tapeterritory.com/audio-described")!)
            Link(destination: URL(string: "https://tapeterritory.com/audio-described")!) { Text(nativeCinemaOwnedText(29)) }
            if loading { ProgressView("Cargando catálogo de Tape Territory") }
            if let progress = library.providerProgress, library.providerDownloadKey?.hasPrefix("tape-territory:") == true {
                ProgressView(value: Double(progress), total: 100) { Text(nativeCinemaOwnedText(30)) } currentValueLabel: { Text(String(progress) + " %") }
            }
            if downloadTask != nil { Button("Cancelar") { downloadTask?.cancel() } }
            if !downloadStatus.isEmpty { Text(downloadStatus) }
            if playbackFailed { Text("No se pudo reproducir este archivo. Comprueba que el formato es compatible.") }
            if failed {
                Text("No se pudo abrir Tape Territory.").accessibilityAddTraits(.updatesFrequently)
                Button("Reintentar") { Task { await load() } }
            }
            if !loading && !failed && !films.isEmpty && matches.isEmpty { Text("No se encontraron obras en los catálogos consultados.") }
            ForEach(matches) { film in
                Section {
                    if let synopsis = film.synopsis, !synopsis.isEmpty { Text(synopsis) }
                    let selection = NativeCinemaPlaybackSelection.tape(film)
                    Button(film.title) {
                        returnFilmID = film.id
                        selectedPlayback = NativeCinemaPlaybackRequest(selection: selection)
                    }
                    .accessibilityFocused($focusedFilmID, equals: film.id)
                    .accessibilityAction(named: Text("Reproducir")) {
                        playbackFailed = false
                        Task {
                            do { try await selection.start(fromBeginning: false, library: library, player: player) }
                            catch { playbackFailed = true }
                        }
                    }
                    .accessibilityAction(named: Text(MusicLocalized.message(recents.isFavorite(selection) ? "Quitar de favoritos" : "Añadir a favoritos"))) {
                        recents.toggleFavorite(selection)
                    }
                    .accessibilityAction(named: Text("Información de la obra")) {
                        returnFilmID = film.id
                        selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, informationOnly: true)
                    }
                    .accessibilityActions {
                        if library.downloadedProviderItem("tape-territory:" + NativeCinemaRecent.digest(film.slug)) == nil {
                            Button(nativeCinemaOwnedText(30)) { selectedDownload = film; confirmDownload = true }
                                .disabled(downloadTask != nil || library.providerDownloadKey != nil)
                        }
                    }
                    if let item = library.downloadedProviderItem("tape-territory:" + NativeCinemaRecent.digest(film.slug)) {
                        Text(nativeCinemaOwnedText(26))
                        Button(nativeCinemaOwnedText(1)) {
                            returnFilmID = film.id
                            selectedPlayback = NativeCinemaPlaybackRequest(selection: .personal(item))
                        }
                    } else {
                        Button(nativeCinemaOwnedText(30) + ": " + film.title) { selectedDownload = film; confirmDownload = true }
                            .disabled(downloadTask != nil || library.providerDownloadKey != nil)
                    }
                    if player.currentCloudReference == "tape-territory:" + film.slug {
                        if let error = player.playbackError { Text(error).accessibilityAddTraits(.updatesFrequently) }
                        if let video = player.videoPlayer {
                            NativeCinemaVideoSurface(player: video).frame(height: 210).accessibilityHidden(true)
                        }
                        NativeCinemaTransportControls(player: player, library: library)
                    }
                } header: {
                    Text("\(film.title) (\(String(film.year)))").accessibilityAddTraits(.isHeader)
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle(Text(verbatim: "Tape Territory"))
        .searchable(text: $query, prompt: "Buscar plataformas y contenidos audiodescritos")
        .task { if films.isEmpty { await load() } }
        .refreshable { await load() }
        .sheet(item: $selectedPlayback, onDismiss: {
            guard let id = returnFilmID else { return }
            returnFilmID = nil
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(350))
                guard selectedPlayback == nil else { return }
                focusedFilmID = id
            }
        }) { request in
            NavigationStack { NativeCinemaDirectPlaybackScreen(request: request) }
        }
        .confirmationDialog(nativeCinemaOwnedText(30), isPresented: $confirmDownload, titleVisibility: .visible) {
            Button(nativeCinemaOwnedText(23)) { download(false) }
            Button(nativeCinemaOwnedText(24)) { download(true) }
            Button("Cancelar", role: .cancel) { selectedDownload = nil }
        } message: { Text(nativeCinemaOwnedText(31)) }
        .onDisappear { downloadTask?.cancel() }
    }

    private func download(_ cellular: Bool) {
        guard downloadTask == nil, let film = selectedDownload else { return }
        selectedDownload = nil
        downloadStatus = ""
        downloadTask = Task { @MainActor in
            defer { downloadTask = nil }
            do {
                let added = try await library.downloadTapeTerritory(film: film, allowsCellular: cellular)
                downloadStatus = nativeCinemaOwnedText(added ? 25 : 26)
            } catch is CancellationError { downloadStatus = MusicLocalized.message("Cancelar") }
            catch { downloadStatus = nativeCinemaOwnedText(32) }
        }
    }

    private func load() async {
        guard !loading else { return }
        loading = true
        defer { loading = false }
        do {
            films = try await NativeTapeTerritoryCatalogue.fetchFilms()
            failed = false
        } catch {
            if !Task.isCancelled { failed = true }
        }
    }
}

private final class NativeTapeTerritoryNoRedirect: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
}

@MainActor
struct NativeTapeTerritoryOfflineRow: View {
    let film: NativeTapeTerritoryCatalogue.Film
    var promptOnAppear = false
    @ObservedObject private var library = NativeCinemaLocalLibrary.shared
    @ObservedObject private var player = NativeCinemaAudioPlayer.shared
    @State private var confirm = false
    @State private var didPrompt = false
    @AccessibilityFocusState(for: .voiceOver) private var downloadFocused: Bool
    @State private var task: Task<Void, Never>?
    @State private var status = ""
    private var key: String { "tape-territory:" + NativeCinemaRecent.digest(film.slug) }

    var body: some View {
        VStack(alignment: .leading) {
            if let item = library.downloadedProviderItem(key) {
                Text(nativeCinemaOwnedText(26))
                Button(MusicLocalized.message("Reproducir") + " — " + nativeCinemaOwnedText(1)) {
                    do { try player.open(item, library: library) }
                    catch { status = error.localizedDescription }
                }
            } else {
                Button(nativeCinemaOwnedText(30)) { confirm = true }
                    .accessibilityFocused($downloadFocused)
                    .disabled(task != nil || library.providerDownloadKey != nil)
            }
            if library.providerDownloadKey == key, let progress = library.providerProgress {
                ProgressView(value: Double(progress), total: 100) {
                    Text(nativeCinemaOwnedText(30))
                } currentValueLabel: { Text(String(progress) + " %") }
            }
            if task != nil { Button("Cancelar") { task?.cancel() } }
            if !status.isEmpty { Text(status).accessibilityAddTraits(.updatesFrequently) }
        }
        .confirmationDialog(nativeCinemaOwnedText(30), isPresented: $confirm, titleVisibility: .visible) {
            Button(nativeCinemaOwnedText(23)) { download(false) }
            Button(nativeCinemaOwnedText(24)) { download(true) }
            Button("Cancelar", role: .cancel) {}
        } message: { Text(nativeCinemaOwnedText(31)) }
        .task {
            guard promptOnAppear, !didPrompt else { return }
            didPrompt = true
            try? await Task.sleep(for: .milliseconds(500))
            guard !Task.isCancelled, library.downloadedProviderItem(key) == nil else { return }
            downloadFocused = true
            if library.providerDownloadKey == nil { confirm = true }
        }
        .onDisappear { task?.cancel() }
    }

    private func download(_ cellular: Bool) {
        guard task == nil, library.providerDownloadKey == nil else { return }
        status = ""
        task = Task { @MainActor in
            defer { task = nil }
            do {
                let added = try await library.downloadTapeTerritory(film: film, allowsCellular: cellular)
                status = nativeCinemaOwnedText(added ? 25 : 26)
            } catch is CancellationError { status = MusicLocalized.message("Cancelar") }
            catch { status = nativeCinemaOwnedText(32) }
        }
    }
}
