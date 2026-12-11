import SwiftUI
import UIKit

/// A client of the global cloud accounts. Other TifloAcosta sections may
/// reuse the account and selection APIs with their own file import handlers.
struct NativeCloudGooglePickerScreen: View {
    let onImport: (URL) -> Void
    var allowCellularDownloads = true
    // Optional validated importer: report a real failure rather than
    // announcing success when the destination rejects this file.
    var onImportValidated: ((URL) throws -> Void)? = nil
    // Explicit personal cinema import, using the existing authenticated selection.
    var onCinemaImport: ((URL) async throws -> Void)? = nil

    @StateObject private var accounts = NativeCloudAccountStore.shared
    @ObservedObject private var network = NativeMusicConnectionPolicy.shared
    @State private var selection: [NativeCloudItem] = []
    @State private var selectionRevision: UUID?
    @State private var loading = false
    @State private var importingID: String?
    @State private var alertMessage: String?
    @State private var pendingDownload: NativeCloudItem?
    @State private var allowsCellularPlayback = false
    @ObservedObject private var cinemaPlayer = NativeCinemaAudioPlayer.shared

    var body: some View {
        List {
            if onCinemaImport != nil {
                Toggle(nativeCinemaOwnedText(28), isOn: $allowsCellularPlayback)
                if cinemaPlayer.currentCloudReference?.hasPrefix("private-cloud:") == true {
                    Text(cinemaPlayer.currentTitle)
                    if let error = cinemaPlayer.playbackError { Text(error) }
                    if cinemaPlayer.currentCloudIsVideo, let video = cinemaPlayer.videoPlayer {
                        NativeCinemaVideoSurface(player: video).frame(height: 210).accessibilityHidden(true)
                        NativeVideoCaptionControls(player: video)
                    }
                    NativeCinemaTransportControls(player: cinemaPlayer, library: .shared)
                }
            }
            Section("Cuenta") {
                if accounts.isAvailable(.googleDrive) {
                    Button(MusicLocalized.message(loading ? "Abriendo Google Drive…" : "Elegir archivos de Google Drive")) {
                        Task { await selectFiles() }
                    }
                    .disabled(loading || importingID != nil)
                    .accessibilityLabel("Elegir archivos de Google Drive")
                    if accounts.connected.contains(.googleDrive) {
                        Button("Desconectar Google Drive", role: .destructive) {
                            accounts.disconnect(provider: .googleDrive)
                            selection = []
                            selectionRevision = nil
                            pendingDownload = nil
                        }
                    }
                } else {
                    Text("Google Drive todavía no está configurado en esta compilación.")
                }
            }
            if !selection.isEmpty {
                Section("Archivos seleccionados") {
                    ForEach(selection) { item in
                        if item.isFolder {
                            Text(MusicLocalized.format("Carpeta: %@", item.name))
                        } else {
                            Button(importingID == item.id ? MusicLocalized.format("Importando %@…", item.name) : MusicLocalized.format("Importar %@", item.name)) {
                                requestImport(item)
                            }
                            .disabled(loading || importingID != nil)
                            .accessibilityLabel(MusicLocalized.format("Importar %@ desde Google Drive", item.name))
                            if onCinemaImport != nil {
                                Button(nativeCinemaOwnedText(27) + ": " + item.name) { playCinema(item) }.disabled(importingID != nil)
                            }
                        }
                    }
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Google Drive")
        .alert("Google Drive", isPresented: Binding(
            get: { alertMessage != nil },
            set: { if !$0 { alertMessage = nil } }
        )) {
            Button("Aceptar") { alertMessage = nil }
        } message: {
            Text(alertMessage ?? "")
        }
        .alert("Descarga con datos móviles", isPresented: Binding(
            get: { pendingDownload != nil },
            set: { if !$0 { pendingDownload = nil } }
        )) {
            Button("Usar datos una vez") {
                if let item = pendingDownload { Task { await importItem(item, allowCellular: true) } }
                pendingDownload = nil
            }
            Button("Cancelar", role: .cancel) { pendingDownload = nil }
        } message: {
            Text("La descarga está limitada a Wi-Fi. Puedes autorizar solo este archivo con datos móviles.")
        }
    }

    private func selectFiles() async {
        guard !loading, importingID == nil else { return }
        loading = true
        selection = []
        selectionRevision = nil
        pendingDownload = nil
        defer { loading = false }
        do {
            let items = try await accounts.selectGoogleDriveFiles()
            try Task.checkCancellation()
            guard accounts.connected.contains(.googleDrive),
                  let revision = accounts.sessionRevision(for: .googleDrive) else { return }
            selectionRevision = revision
            selection = items
            UIAccessibility.post(notification: .announcement,
                                 argument: MusicLocalized.format("%d elementos seleccionados en Google Drive", selection.count))
        } catch is CancellationError {
            // Leaving the Google consent screen is not a failed import.
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    private func playCinema(_ item: NativeCloudItem) {
        guard let revision = selectionRevision, accounts.sessionRevision(for: .googleDrive) == revision else { return }
        do { try cinemaPlayer.openPrivateCloudItem(item, revision: revision, allowsCellular: allowsCellularPlayback) }
        catch { alertMessage = error.localizedDescription }
    }

    private func requestImport(_ item: NativeCloudItem) {
        if !network.canDownload(allowCellular: allowCellularDownloads) {
            pendingDownload = item
        } else {
            Task { await importItem(item, allowCellular: allowCellularDownloads) }
        }
    }

    private func importItem(_ item: NativeCloudItem, allowCellular: Bool) async {
        guard importingID == nil, !loading else { return }
        guard let revision = selectionRevision, accounts.connected.contains(.googleDrive),
              accounts.sessionRevision(for: .googleDrive) == revision else {
            selection = []
            selectionRevision = nil
            alertMessage = NativeCloudStorageError.unauthorized.localizedDescription
            return
        }
        importingID = item.id
        defer { importingID = nil }
        do {
            guard network.canDownload(allowCellular: allowCellular) else {
                alertMessage = MusicLocalized.message("No hay una conexión permitida para descargar este archivo.")
                return
            }
            let token = try await accounts.validAccessToken(for: .googleDrive)
            let cloud = try NativeCloudStorage(provider: .googleDrive, accessToken: token)
            let file: URL
            if onCinemaImport != nil { file = try await cloud.downloadCinema(item, allowsCellular: allowCellular) }
            else { file = try await cloud.download(item, allowsCellular: allowCellular) }
            defer { if onCinemaImport != nil { try? FileManager.default.removeItem(at: file.deletingLastPathComponent()) } }
            guard !Task.isCancelled, accounts.connected.contains(.googleDrive),
                  accounts.sessionRevision(for: .googleDrive) == revision else {
                try? FileManager.default.removeItem(at: file.deletingLastPathComponent())
                return
            }
            if let onCinemaImport {
                try await onCinemaImport(file)
            } else if let onImportValidated {
                try onImportValidated(file)
            } else {
                onImport(file)
            }
            UIAccessibility.post(notification: .announcement, argument: MusicLocalized.format("Importado %@", item.name))
        } catch {
            alertMessage = error.localizedDescription
        }
    }
}
