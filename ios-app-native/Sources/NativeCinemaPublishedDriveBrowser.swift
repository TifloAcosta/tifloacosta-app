import SwiftUI
import AVFoundation
import UIKit

/// Catalogue driven by the publisher's current public Google Drive tree.
/// No user Google account required. Search results are resolved against
/// fresh provider listings before opening, regardless of cached metadata.
@MainActor
struct NativeCinemaPublishedDriveBrowser: View {
    let sourceID: String
    let sourceName: String
    private let initialHit: NativeCinemaDriveSearchHit?
    init(sourceID: String, sourceName: String, initialHit: NativeCinemaDriveSearchHit? = nil) {
        self.sourceID = sourceID
        self.sourceName = sourceName
        self.initialHit = initialHit
    }

    @ObservedObject private var player = NativeCinemaAudioPlayer.shared
    @ObservedObject private var network = NativeMusicConnectionPolicy.shared
    @StateObject private var library = NativeCinemaLocalLibrary.shared
    @AppStorage("cinema.cellularDownloads") private var allowCellularDownloads = false

    @State private var path: [NativeCinemaPublicDriveEntry] = []
    @State private var entries: [NativeCinemaPublicDriveEntry] = []
    @State private var cursor: String?
    @State private var visitedCursors: Set<String> = []
    @State private var incomplete = false
    @State private var folderError: String?
    @State private var restartRequired = false
    @State private var loading = false
    @State private var downloading = false
    @State private var query = ""
    @State private var message: String?
    @State private var alertMessage: String?
    @State private var lastSelected: NativeCinemaPublicDriveEntry?
    @ObservedObject private var recents = NativeCinemaRecentStore.shared
    @State private var selectedPlayback: NativeCinemaPlaybackRequest?
    @State private var returnEntryID: String?
    @AccessibilityFocusState(for: .voiceOver) private var focusedEntryID: String?

    private var currentFolder: NativeCinemaPublicDriveEntry? { path.last }
    private var activeSourcePrefix: String {
        "gdrive-public:" + sourceID + ":" + ":"
    }
    private var isThisSourcePlaying: Bool {
        player.currentCloudReference?.hasPrefix(activeSourcePrefix) == true
    }
    private var filtered: [NativeCinemaPublicDriveEntry] {
        let search = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return entries.filter {
            ($0.isFolder || $0.isSupportedMedia) &&
                (search.isEmpty || $0.name.localizedStandardContains(search))
        }.sorted {
            if $0.isFolder != $1.isFolder { return $0.isFolder }
            let order = $0.name.localizedStandardCompare($1.name)
            return order == .orderedSame ? $0.id < $1.id : order == .orderedAscending
        }
    }
    private var providerLink: URL? {
        guard let first = currentFolder else { return nil }
        var address = URLComponents(string: "https://drive.google.com/drive/folders/" + first.id)
        if let key = first.resourceKey {
            address?.queryItems = [URLQueryItem(name: "resourcekey", value: key)]
        }
        return address?.url
    }
    private var isCurrentPlaybackFailed: Bool {
        isThisSourcePlaying && player.playbackError != nil
    }

    var body: some View {
        List {
            if let folder = currentFolder {
                Section("Biblioteca de audiodescripción") {
                    Text(folder.name)
                        .font(.headline)
                        .accessibilityAddTraits(.isHeader)
                    if path.count > 1 {
                        Button("Volver a la carpeta anterior") {
                            path.removeLast()
                            query = ""
                            Task { await loadPage(reset: true) }
                        }
                        .disabled(loading || downloading)
                    }
                    Button("Actualizar esta carpeta") {
                        Task { await loadPage(reset: true) }
                    }
                    .disabled(loading || downloading)
                    if let providerLink {
                        Link("Abrir carpeta original en Google Drive", destination: providerLink)
                    }
                }

                Section("Obras disponibles") {
                    TextField("Buscar dentro de esta carpeta", text: $query)
                        .textInputAutocapitalization(.never)
                        .submitLabel(.search)
                    if loading {
                        ProgressView("Consultando la carpeta…")
                    } else if let folderError {
                        Text(folderError)
                        Button("Reintentar conexión") {
                            Task { await loadPage(reset: restartRequired) }
                        }
                    } else if incomplete {
                        Text("Google Drive no ha podido confirmar todos los archivos de esta carpeta.")
                    } else if filtered.isEmpty {
                        if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            Text("No hay obras compatibles en esta carpeta.")
                        } else {
                            Text("No se encontraron coincidencias en esta carpeta.")
                        }
                    }
                    ForEach(filtered) { entry in
                        if entry.isFolder {
                            Button(MusicLocalized.message("Abrir carpeta: ") + entry.name) {
                                path.append(entry)
                                query = ""
                                Task { await loadPage(reset: true) }
                            }
                            .disabled(loading || downloading)
                        } else {
                            let selection = NativeCinemaPlaybackSelection.drive(
                                NativeCinemaDriveSearchHit(sourceID: sourceID, entry: entry,
                                    path: path, pageCursor: nil))
                            Button(entry.name) {
                                returnEntryID = entry.id
                                selectedPlayback = NativeCinemaPlaybackRequest(selection: selection)
                            }
                            .disabled(downloading)
                            .accessibilityFocused($focusedEntryID, equals: entry.id)
                            .accessibilityAction(named: Text("Reproducir")) {
                                Task { await play(entry) }
                            }
                            .accessibilityAction(named: Text(MusicLocalized.message(recents.isFavorite(selection) ? "Quitar de favoritos" : "Añadir a favoritos"))) {
                                recents.toggleFavorite(selection)
                            }
                            .accessibilityAction(named: Text("Reproducir desde el principio")) {
                                returnEntryID = entry.id
                                selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, fromBeginning: true)
                            }
                            .accessibilityAction(named: Text(nativeCinemaOwnedText(33))) {
                                returnEntryID = entry.id
                                selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, offlineRequested: true)
                            }
                            .accessibilityAction(named: Text(nativeCinemaOwnedText(34))) {
                                returnEntryID = entry.id
                                selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, exportRequested: true)
                            }
                            .accessibilityAction(named: Text("Información de la obra")) {
                                returnEntryID = entry.id
                                selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, informationOnly: true)
                            }
                            .contextMenu {
                                Button("Reproducir") { Task { await play(entry) } }
                                Button(nativeCinemaOwnedText(33)) {
                                    returnEntryID = entry.id
                                    selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, offlineRequested: true)
                                }
                                Button(nativeCinemaOwnedText(34)) {
                                    returnEntryID = entry.id
                                    selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, exportRequested: true)
                                }
                                Button(MusicLocalized.message(recents.isFavorite(selection) ? "Quitar de favoritos" : "Añadir a favoritos")) {
                                    recents.toggleFavorite(selection)
                                }
                            }
                        }
                    }
                }
            } else if loading {
                ProgressView("Consultando la carpeta…")
            } else {
                Section("Biblioteca de audiodescripción") {
                    Text("No se ha podido abrir el catálogo público de esta fuente.")
                    Button("Reintentar conexión") {
                        Task { await openRoot() }
                    }
                }
            }

            if isThisSourcePlaying {
                Section("Reproducción desde Google Drive") {
                    if let failure = player.playbackError {
                        Text(failure)
                            .accessibilityAddTraits(.updatesFrequently)
                    }
                    if player.currentCloudIsVideo, let video = player.videoPlayer {
                        NativeCinemaVideoSurface(player: video)
                            .frame(maxWidth: .infinity)
                            .frame(height: 210)
                            .accessibilityHidden(true)
                    }
                    NativeCinemaTransportControls(player: player, library: library)
                    if isCurrentPlaybackFailed, let lastSelected {
                        Button("Descargar temporalmente y reproducir") {
                            Task { await downloadAndPlay(lastSelected) }
                        }
                        .disabled(downloading)
                    }
                }
            }

            Section("Conexión") {
                Toggle("Permitir descargas mediante datos móviles", isOn: $allowCellularDownloads)
                Text("Las carpetas y los títulos se consultan directamente al proveedor. Los estrenos pueden desaparecer cuando venza su disponibilidad.")
                    .font(.footnote)
                if let message {
                    Text(message)
                        .accessibilityAddTraits(.updatesFrequently)
                }
            }
        }
        .navigationTitle(sourceName)
        .tifloScreenSurface()
        .task { if path.isEmpty { await openRoot() } }
        .sheet(item: $selectedPlayback, onDismiss: {
            guard let entryID = returnEntryID else { return }
            returnEntryID = nil
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(350))
                guard selectedPlayback == nil else { return }
                focusedEntryID = entryID
            }
        }) { request in
            NavigationStack { NativeCinemaDirectPlaybackScreen(request: request) }
        }
        .alert("Google Drive", isPresented: Binding(
            get: { alertMessage != nil },
            set: { if !$0 { alertMessage = nil } }
        )) {
            Button("Aceptar") { alertMessage = nil }
        } message: {
            Text(alertMessage ?? "")
        }
    }

    private func openRoot() async {
        guard !loading else { return }
        loading = true
        defer { loading = false }
        do {
            guard NativeCinemaPublicDrive.configuredKey != nil else {
                throw NativeCinemaPublicDriveError.unconfigured
            }
            guard let root = NativeCinemaPublicDrive.publisherRoot(for: sourceID) else {
                throw NativeCinemaPublicDriveError.invalidFolder
            }
            if let hit = initialHit, hit.sourceID == sourceID, hit.path.first?.id == root.id {
                let resolved = try await NativeCinemaPublicDrive().resolveSearchHit(hit)
                path = resolved.path
                query = resolved.entry.name
                entries = [resolved.entry]
                loading = false
                await loadPage(reset: true, seed: resolved.entry)
            } else {
                path = [root]
                loading = false
                await loadPage(reset: true)
            }
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    private func loadPage(reset: Bool, seed: NativeCinemaPublicDriveEntry? = nil) async {
        guard !loading, let folder = currentFolder else { return }
        loading = true
        defer { loading = false }
        if reset {
            entries = seed.map { [$0] } ?? []
            cursor = nil
            visitedCursors = []
            incomplete = false
            restartRequired = false
        }
        folderError = nil
        let ancestors = Array(path.dropLast())
        var known = Set(entries.map(\.id))
        do {
            let service = try NativeCinemaPublicDrive()
            repeat {
                try Task.checkCancellation()
                let page = try await service.listFolder(folder, ancestors: ancestors, cursor: cursor)
                try Task.checkCancellation()
                entries.append(contentsOf: page.entries.filter { known.insert($0.id).inserted })
                incomplete = incomplete || page.incomplete
                if let next = page.nextCursor, !visitedCursors.insert(next).inserted {
                    restartRequired = true
                    throw NativeCinemaPublicDriveError.badResponse
                }
                cursor = page.nextCursor
            } while cursor != nil
        } catch {
            folderError = error.localizedDescription
        }
    }

    private func reference(for entry: NativeCinemaPublicDriveEntry) -> String {
        activeSourcePrefix + entry.id
    }

    private func play(_ entry: NativeCinemaPublicDriveEntry) async {
        guard !downloading else { return }
        guard network.canDownload(allowCellular: allowCellularDownloads) else {
            alertMessage = MusicLocalized.message(
                "La descarga está limitada a Wi-Fi. Activa los datos móviles si quieres permitirla.")
            return
        }
        lastSelected = entry
        do {
            guard let loader = NativeCinemaDriveResourceLoader(
                item: entry, ancestors: path,
                allowsCellular: allowCellularDownloads) else {
                throw NativeCinemaPublicDriveError.unsupported
            }
            let asset = loader.makeAsset()
            try player.openPublicStream(
                asset: asset, loader: loader,
                title: entry.name,
                reference: reference(for: entry),
                isVideo: entry.isVideo, library: library
            )
            message = MusicLocalized.message("Reproduciendo: ") + entry.name
            UIAccessibility.post(notification: .announcement, argument: message)
        } catch NativeCinemaPublicDriveError.denied {
            // Files protected by resource keys cannot use a bare AVPlayer
            // URL; a controlled temporary transfer preserves those headers.
            await downloadAndPlay(entry)
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    private func downloadAndPlay(_ entry: NativeCinemaPublicDriveEntry) async {
        guard !downloading, !loading else { return }
        guard network.canDownload(allowCellular: allowCellularDownloads) else {
            alertMessage = MusicLocalized.message(
                "La descarga está limitada a Wi-Fi. Activa los datos móviles si quieres permitirla.")
            return
        }
        downloading = true
        message = MusicLocalized.message("Descargando ") + entry.name +
            MusicLocalized.message(". La reproducción comenzará al terminar.")
        defer { downloading = false }
        var temporary: URL?
        do {
            let service = try NativeCinemaPublicDrive()
            let file = try await service.download(
                entry, ancestors: path,
                allowsCellular: allowCellularDownloads
            )
            temporary = file
            try player.openTemporaryFile(
                file, title: entry.name,
                reference: reference(for: entry), library: library
            )
            temporary = nil
            message = MusicLocalized.message("Reproduciendo: ") + entry.name
            UIAccessibility.post(notification: .announcement, argument: message)
        } catch {
            if let file = temporary {
                let folder = file.deletingLastPathComponent()
                if folder.deletingLastPathComponent().standardizedFileURL ==
                    FileManager.default.temporaryDirectory.standardizedFileURL {
                    try? FileManager.default.removeItem(at: folder)
                }
            }
            message = nil
            alertMessage = error.localizedDescription
        }
    }
}

@MainActor
struct NativeCinemaAudescDownloadRow: View {
    let hit: NativeCinemaDriveSearchHit
    var offlineRequested = false
    var exportRequested = false
    @ObservedObject private var library = NativeCinemaLocalLibrary.shared
    @State private var confirm = false
    @State private var exporting = false
    @State private var didPrompt = false
    @State private var task: Task<Void, Never>?
    @State private var status = ""
    @State private var exportFile: URL?
    @State private var showingExport = false
    @State private var offlinePlayback: NativeCinemaPlaybackRequest?
    private var key: String { NativeCinemaLocalLibrary.audescCopyKey(hit) }

    var body: some View {
        VStack(alignment: .leading) {
            if let item = library.downloadedProviderItem(key) {
                Text(nativeCinemaOwnedText(26))
                Button(nativeCinemaOwnedText(1)) {
                    offlinePlayback = NativeCinemaPlaybackRequest(selection: .personal(item))
                }
            } else {
                Button(nativeCinemaOwnedText(33)) { exporting = false; confirm = true }
                    .disabled(task != nil || library.providerDownloadKey != nil)
            }
            Button(nativeCinemaOwnedText(34)) { exporting = true; confirm = true }
                .disabled(task != nil || library.providerDownloadKey != nil)
            if task != nil {
                ProgressView()
                Button("Cancelar") { task?.cancel() }
            }
            if !status.isEmpty { Text(status).accessibilityAddTraits(.updatesFrequently) }
        }
        .confirmationDialog(nativeCinemaOwnedText(exporting ? 34 : 33), isPresented: $confirm, titleVisibility: .visible) {
            Button(nativeCinemaOwnedText(23)) { download(false) }
            Button(nativeCinemaOwnedText(24)) { download(true) }
            Button("Cancelar", role: .cancel) {}
        } message: { Text(nativeCinemaOwnedText(exporting ? 36 : 35)) }
        .task {
            guard !didPrompt, offlineRequested || exportRequested else { return }
            didPrompt = true
            try? await Task.sleep(for: .milliseconds(500))
            guard !Task.isCancelled, library.providerDownloadKey == nil else { return }
            exporting = exportRequested
            if exporting || library.downloadedProviderItem(key) == nil { confirm = true }
        }
        .sheet(item: $offlinePlayback) { request in
            NavigationStack { NativeCinemaDirectPlaybackScreen(request: request) }
        }
        .sheet(isPresented: $showingExport, onDismiss: cleanExport) {
            if let exportFile { NativeAudescFileExporter(url: exportFile) }
        }
        .onDisappear {
            task?.cancel()
            if !showingExport { cleanExport() }
        }
    }

    private func cleanExport() {
        if let file = exportFile { try? FileManager.default.removeItem(at: file.deletingLastPathComponent()) }
        exportFile = nil
    }

    private func download(_ cellular: Bool) {
        guard task == nil, library.providerDownloadKey == nil else { return }
        let export = exporting
        status = ""
        task = Task { @MainActor in
            defer { task = nil }
            do {
                if export {
                    guard NativeMusicConnectionPolicy.shared.canDownload(allowCellular: cellular) else { throw URLError(.dataNotAllowed) }
                    let file = try await NativeCinemaPublicDrive().downloadAuthorizedCopy(hit, allowsCellular: cellular)
                    if Task.isCancelled {
                        try? FileManager.default.removeItem(at: file.deletingLastPathComponent())
                        throw CancellationError()
                    }
                    exportFile = file
                    showingExport = true
                } else {
                    let added = try await library.downloadAudesc(hit, allowsCellular: cellular)
                    status = nativeCinemaOwnedText(added ? 25 : 26)
                }
            } catch is CancellationError { status = MusicLocalized.message("Cancelar") }
            catch { status = error.localizedDescription }
        }
    }
}

private struct NativeAudescFileExporter: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        UIDocumentPickerViewController(forExporting: [url], asCopy: true)
    }
    func updateUIViewController(_ controller: UIDocumentPickerViewController, context: Context) {}
}
