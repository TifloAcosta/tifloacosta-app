import SwiftUI
import CryptoKit

struct NativeAudiocinematecaBrowser: View {
    @State private var entries: [NativeAudiocinematecaCatalogueIndex.Entry] = []
    @State private var query = ""
    @State private var kind: AccessibleCinemaKind = .all
    @State private var language: AccessibleCinemaLanguage = .all
    @State private var loading = false
    @State private var loaded = false
    @State private var errorMessage = ""
    @State private var limit = 100
    @State private var hasAccount = false
    @State private var accountScreen = false
    @State private var genre = ""
    @ObservedObject private var recents = NativeCinemaRecentStore.shared
    @State private var selectedPlayback: NativeCinemaPlaybackRequest?
    @State private var returnEntryID: String?
    @AccessibilityFocusState(for: .voiceOver) private var focusedEntryID: String?
    init(query: String = "", kind: AccessibleCinemaKind = .all, language: AccessibleCinemaLanguage = .all) {
        _query = State(initialValue: query)
        _kind = State(initialValue: kind)
        _language = State(initialValue: [.spain, .latino].contains(language) ? language : .all)
    }
    private var genres: [String] {
        Array(Set(entries.map(\.genre).filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }))
            .sorted { $0.localizedStandardCompare($1) == .orderedAscending }
    }

    private var filtered: [NativeAudiocinematecaCatalogueIndex.Entry] {
        let categories: [AccessibleCinemaKind: String] = [
            .film: "peliculas", .series: "series", .documentary: "documentales", .short: "cortometrajes"
        ]
        let needle = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return entries.filter { entry in
            (genre.isEmpty || entry.genre == genre) &&
            (kind == .all || entry.category == categories[kind]) &&
            (language == .all || (language == .spain && entry.languageCode == "1") ||
                (language == .latino && entry.languageCode == "2")) &&
            (needle.isEmpty || [entry.title, entry.year, entry.genre, entry.synopsis].contains {
                $0.range(of: needle, options: [.caseInsensitive, .diacriticInsensitive]) != nil
            })
        }
    }

    var body: some View {
        List {
            if !hasAccount {
                Button("Cuenta de Audiocinemateca") { accountScreen = true }
            } else {
                Button("Cuenta de Audiocinemateca") { accountScreen = true }
                Button("Actualizar catálogo") { Task { await refresh() } }
                    .disabled(loading)
                if loading { ProgressView("Actualizando catálogo") }
                if !errorMessage.isEmpty { Text(errorMessage) }
                if loaded {
                    Section("Obras disponibles") {
                        NativeValueChoiceMenu(title: "Tipo de contenido",
                            values: AccessibleCinemaKind.allCases,
                            labels: AccessibleCinemaKind.allCases.map(\.rawValue), selection: $kind)
                        let supportedLanguages: [AccessibleCinemaLanguage] = [.all, .spain, .latino]
                        NativeValueChoiceMenu(title: "Idioma", values: supportedLanguages,
                            labels: supportedLanguages.map(\.rawValue), selection: $language)
                        if !genres.isEmpty {
                            NativeValueChoiceMenu(title: "Género", values: [""] + genres,
                                labels: ["Todos los contenidos"] + genres, selection: $genre)
                        }
                        let results = filtered
                        Text(MusicLocalized.format("Resultados: %d", results.count))
                        ForEach(results.prefix(limit)) { entry in
                            let selection = NativeCinemaPlaybackSelection.audio(entry)
                            Button {
                                returnEntryID = entry.id
                                selectedPlayback = NativeCinemaPlaybackRequest(selection: selection)
                            } label: {
                                VStack(alignment: .leading) {
                                    Text(entry.title)
                                    if !entry.year.isEmpty { Text(entry.year).font(.subheadline) }
                                }
                                .accessibilityElement(children: .combine)
                            }
                            .accessibilityFocused($focusedEntryID, equals: entry.id)
                            .accessibilityAction(named: Text(MusicLocalized.message(recents.isFavorite(selection) ? "Quitar de favoritos" : "Añadir a favoritos"))) {
                                recents.toggleFavorite(selection)
                            }
                            .accessibilityAction(named: Text("Información de la obra")) {
                                returnEntryID = entry.id
                                selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, informationOnly: true)
                            }
                            .accessibilityActions {
                                if entry.parts.count == 1, let part = entry.parts.first,
                                   NativeCinemaLocalLibrary.shared.downloadedProviderItem(NativeAudiocinematecaPlaybackRow.reference(entry: entry, part: part)) == nil {
                                    Button(nativeCinemaOwnedText(21)) {
                                        returnEntryID = entry.id
                                        selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, offlineRequested: true)
                                    }
                                }
                            }
                        }
                        if results.count > limit {
                            Button("Cargar más resultados") { limit += 100 }
                        }
                    }
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Audiocinemateca")
        .sheet(item: $selectedPlayback, onDismiss: {
            guard let id = returnEntryID else { return }
            returnEntryID = nil
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(350))
                guard selectedPlayback == nil else { return }
                focusedEntryID = id
            }
        }) { request in
            NavigationStack { NativeCinemaDirectPlaybackScreen(request: request) }
        }
        .sheet(isPresented: $accountScreen, onDismiss: {
            entries = []
            loaded = false
            hasAccount = NativeAudiocinematecaCredentials.load() != nil
            if hasAccount { Task { await refresh() } }
        }) {
            NavigationStack {
                NativeAudiocinematecaAccountScreen()
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Cerrar") { accountScreen = false } } }
            }
        }
        .searchable(text: $query, prompt: Text("Buscar obras"))
        .onChange(of: query) { _, _ in limit = 100 }
        .onChange(of: kind) { _, _ in limit = 100 }
        .onChange(of: genre) { _, _ in limit = 100 }
        .onChange(of: language) { _, _ in limit = 100 }
        .task {
            hasAccount = NativeAudiocinematecaCredentials.load() != nil
            if hasAccount && !loaded { await refresh() }
        }
        .refreshable { if hasAccount { await refresh() } }
    }

    @MainActor private func refresh() async {
        guard !loading, let account = NativeAudiocinematecaCredentials.load() else {
            return
        }
        loading = true
        errorMessage = ""
        defer { loading = false }
        do {
            let result = try await NativeAudiocinematecaCache.shared.refresh(account: account)
            try Task.checkCancellation()
            guard let current = NativeAudiocinematecaCredentials.load(),
                  current.username == account.username, current.password == account.password else {
                entries = []
                loaded = false
                return
            }
            entries = result.sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
            if !genres.contains(genre) { genre = "" }
            loaded = true
        } catch is CancellationError {
            return
        } catch NativeAudiocinematecaCatalogueError.denied {
            entries = []
            loaded = false
            errorMessage = MusicLocalized.message("Audiocinemateca ha rechazado el acceso. Revisa tu cuenta.")
        } catch {
            errorMessage = MusicLocalized.message("No se ha podido actualizar el catálogo.")
        }
    }
}

struct NativeAudiocinematecaDetail: View {
    let entry: NativeAudiocinematecaCatalogueIndex.Entry
    var body: some View {
        List {
            Section("Ficha de la obra") {
                Text(entry.title).accessibilityAddTraits(.isHeader)
                if !entry.year.isEmpty { Text(entry.year) }
                if !entry.genre.isEmpty { Text(entry.genre) }
                if entry.languageCode == "1" { Text("Español de España") }
                if entry.languageCode == "2" { Text("Español de Latinoamérica") }
                if !entry.synopsis.isEmpty { Text(entry.synopsis) }
            }
            if entry.category == "series" {
                let seasons = Set(entry.parts.compactMap(\.season)).sorted {
                    $0.localizedStandardCompare($1) == .orderedAscending
                }
                ForEach(seasons, id: \.self) { season in
                    NavigationLink(MusicLocalized.format("Temporada %@", season)) {
                        List {
                            ForEach(entry.parts.filter { $0.season == season }.sorted {
                                $0.number.localizedStandardCompare($1.number) == .orderedAscending
                            }) { part in
                                NativeAudiocinematecaPlaybackRow(entry: entry, part: part, label: MusicLocalized.format("Episodio %@: %@", part.number, part.title))
                            }
                        }
                        .tifloScreenSurface()
                        .navigationTitle(MusicLocalized.format("Temporada %@", season))
                    }
                }
            } else if !entry.parts.isEmpty {
                Section("Partes de la obra") {
                    ForEach(entry.parts) { part in
                        NativeAudiocinematecaPlaybackRow(entry: entry, part: part, label: entry.parts.count == 1 ? entry.title : MusicLocalized.format("Parte %@", part.number))
                    }
                }
            }
            Link("Abrir Audiocinemateca en la web", destination: URL(string: "https://audiocinemateca.com/catalogo")!)
        }
        .tifloScreenSurface()
        .navigationTitle(entry.title)
    }
}

struct NativeAudiocinematecaPlaybackRow: View {
    let entry: NativeAudiocinematecaCatalogueIndex.Entry
    let part: NativeAudiocinematecaCatalogueIndex.Part
    let label: String
    @ObservedObject private var player = NativeCinemaAudioPlayer.shared
    @ObservedObject private var library = NativeCinemaLocalLibrary.shared
    @State private var failed = false
    @State private var selectedPlayback: NativeCinemaPlaybackRequest?
    @AccessibilityFocusState(for: .voiceOver) private var rowFocused: Bool

    private var reference: String { Self.reference(entry: entry, part: part) }
    static func reference(entry: NativeAudiocinematecaCatalogueIndex.Entry, part: NativeAudiocinematecaCatalogueIndex.Part) -> String {
        let identity = entry.id + ":" + (part.season ?? "") + ":" + part.number + ":" + part.url.absoluteString
        return "audiocinemateca:" + SHA256.hash(data: Data(identity.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    var body: some View {
        VStack(alignment: .leading) {
            if player.currentCloudReference == reference {
                Text(label)
                if let error = player.playbackError {
                    Text(error)
                    Link("Abrir Audiocinemateca en la web", destination: URL(string: "https://audiocinemateca.com/catalogo")!)
                    Button("Volver a intentar") {
                        startPlayback()
                    }
                }
                NativeCinemaTransportControls(player: player, library: library)
            } else {
                Button(label) {
                    if let index = entry.parts.firstIndex(where: { $0.id == part.id }) {
                        selectedPlayback = NativeCinemaPlaybackRequest(selection: .audio(entry), partIndex: index)
                    }
                }
                .accessibilityFocused($rowFocused)
                .accessibilityAction(named: Text("Reproducir")) { startPlayback() }
                .accessibilityActions {
                    if library.downloadedProviderItem(reference) == nil {
                        Button(nativeCinemaOwnedText(21)) {
                            if let index = entry.parts.firstIndex(where: { $0.id == part.id }) {
                                selectedPlayback = NativeCinemaPlaybackRequest(selection: .audio(entry), partIndex: index, offlineRequested: true)
                            }
                        }
                    }
                }
            }
            NativeAudiocinematecaDownloadRow(entry: entry, part: part, label: label)
            if failed { Text("No se pudo reproducir este archivo. Comprueba que el formato es compatible.") }
        }
        .sheet(item: $selectedPlayback, onDismiss: {
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(350))
                rowFocused = true
            }
        }) { request in
            NavigationStack { NativeCinemaDirectPlaybackScreen(request: request) }
        }
    }

    @MainActor private func startPlayback() {
        failed = false
        do {
            let remaining = entry.category == "series" ? [] :
                Array(entry.parts.drop(while: { $0.id != part.id }).dropFirst())
            try player.openAudiocinematecaPart(entry: entry, part: part, followedBy: remaining, library: library)
        } catch {
            failed = true
        }
    }
}


@MainActor
struct NativeAudiocinematecaDownloadRow: View {
    let entry: NativeAudiocinematecaCatalogueIndex.Entry
    let part: NativeAudiocinematecaCatalogueIndex.Part
    let label: String
    var promptOnAppear = false
    @ObservedObject private var library = NativeCinemaLocalLibrary.shared
    @ObservedObject private var player = NativeCinemaAudioPlayer.shared
    @State private var confirm = false
    @State private var didPrompt = false
    @AccessibilityFocusState(for: .voiceOver) private var downloadFocused: Bool
    @State private var task: Task<Void,Never>?
    @State private var status = ""
    private var reference: String { NativeAudiocinematecaPlaybackRow.reference(entry: entry, part: part) }
    var body: some View {
        VStack(alignment: .leading) {
            if let item = library.downloadedProviderItem(reference) {
                Text(nativeCinemaOwnedText(26))
                Button(MusicLocalized.message("Reproducir") + " — " + nativeCinemaOwnedText(1)) {
                    do { try player.open(item, library: library) } catch { status = error.localizedDescription }
                }
            } else {
                Button(nativeCinemaOwnedText(21) + ": " + label) { confirm = true }
                    .accessibilityFocused($downloadFocused)
                    .disabled(library.providerDownloadKey != nil || task != nil)
            }
            if library.providerDownloadKey == reference, let progress = library.providerProgress {
                ProgressView(value: Double(progress), total: 100) {
                    Text(nativeCinemaOwnedText(21))
                } currentValueLabel: { Text("\(progress) %") }
                if task != nil { Button("Cancelar") { task?.cancel() } }
            }
            if !status.isEmpty { Text(status) }
        }
        .confirmationDialog(nativeCinemaOwnedText(21), isPresented: $confirm, titleVisibility: .visible) {
            Button(nativeCinemaOwnedText(23)) { download(false) }
            Button(nativeCinemaOwnedText(24)) { download(true) }
            Button("Cancelar", role: .cancel) {}
        } message: { Text(nativeCinemaOwnedText(22)) }
        .task {
            guard promptOnAppear, !didPrompt else { return }
            didPrompt = true
            try? await Task.sleep(for: .milliseconds(500))
            guard !Task.isCancelled, library.downloadedProviderItem(reference) == nil else { return }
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
                let added = try await library.downloadAudiocinemateca(entry: entry, part: part, key: reference, allowsCellular: cellular)
                status = nativeCinemaOwnedText(added ? 25 : 26)
            } catch is CancellationError { status = MusicLocalized.message("Cancelar") }
            catch { status = error.localizedDescription }
        }
    }
}
