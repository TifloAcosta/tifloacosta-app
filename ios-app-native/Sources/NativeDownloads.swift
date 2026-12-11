import Foundation
import SwiftUI
import UniformTypeIdentifiers
import UIKit

struct NativeDownload: Identifiable {
    let id: URL
    let title: String
    var url: URL { id }
}

@MainActor
final class NativeDownloadStore: ObservableObject {
    @Published private(set) var downloads: [NativeDownload] = []
    @Published private(set) var analysis: NativeAnalyzedDownload?
    @Published private(set) var canDownload = false
    @Published var checking = false
    @Published var busy = false
    @Published var message: String?

    private var folder: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("TifloAcostaDescargas", isDirectory: true)
    }

    init() { refresh() }

    func refresh() {
        let entries = (try? FileManager.default.contentsOfDirectory(
            at: folder, includingPropertiesForKeys: [.isRegularFileKey, .isSymbolicLinkKey]
        )) ?? []
        downloads = entries
            .filter { url in
                guard let values = try? url.resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey]) else { return false }
                return values.isRegularFile == true && values.isSymbolicLink != true
            }
            .map { url in
                let name = url.lastPathComponent
                let label = name.split(separator: "-", maxSplits: 1)
                    .dropFirst().first.map(String.init) ?? name
                return NativeDownload(id: url, title: label)
            }
            .sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
    }

    func clearAnalysis() {
        analysis = nil
        canDownload = false
        message = nil
    }

    // Analyze is a separate, accessible action. A HEAD request checks the
    // server where possible without saving a page as a document.
    func analyze(_ raw: String) async {
        analysis = nil
        canDownload = false
        message = nil
        checking = true
        defer { checking = false }
        do {
            let item = try NativeAnalyzedDownload.inspect(raw)
            analysis = item
            var note = MusicLocalized.message("El servidor se comprobará al descargar.")
            var request = URLRequest(url: item.downloadURL)
            request.httpMethod = "HEAD"
            request.timeoutInterval = 15
            do {
                let (_, response) = try await URLSession.shared.data(for: request)
                if let http = response as? HTTPURLResponse, http.statusCode == 405 {
                    note = MusicLocalized.message("El servidor no admite análisis previo; se comprobará al descargar.")
                } else {
                    try NativeAnalyzedDownload.verifyResponse(response, for: item)
                    note = MusicLocalized.message("El servidor ha respondido correctamente.")
                }
            } catch let error as NativeDownloadLinkError {
                if item.isGoogleDrive {
                    switch error {
                    case .accessDenied, .webPageInsteadOfFile:
                        // Google Drive may refuse HEAD while allowing a normal
                        // download. Only the actual GET can confirm its access.
                        canDownload = true
                        message = MusicLocalized.message("Enlace de Google Drive reconocido, pero no se pudo verificar el acceso previamente. Prueba Descargar. Si falla, abre el enlace original y revisa sus permisos.")
                        return
                    default: break
                    }
                }
                message = error.localizedDescription
                return
            } catch {
                // Some file hosts block HEAD but accept GET. Do not report a
                // successful accessibility check when none was possible.
                note = MusicLocalized.message("No se pudo verificar el acceso previo. Se comprobará al descargar.")
            }
            canDownload = true
            message = MusicLocalized.format("%@ reconocido. %@", MusicLocalized.message(item.type), note)
        } catch {
            message = error.localizedDescription
        }
    }

    func download(_ item: NativeAnalyzedDownload) async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        message = MusicLocalized.message("Descargando archivo…")
        do {
            let (temporary, response) = try await NativeDriveTransfer.download(item)
            try NativeAnalyzedDownload.verifyResponse(response, for: item)
            let size = (try? temporary.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
            guard size > 0 else { throw NativeDownloadLinkError.emptyFile }
            guard size <= 100 * 1024 * 1024 else { throw NativeDownloadLinkError.tooLarge }

            let proposed = response.suggestedFilename ?? ""
            let generic = ["", "uc", "download", "export"]
            var name = generic.contains(proposed.lowercased()) ? item.fallbackFilename : proposed
            name = URL(fileURLWithPath: name).lastPathComponent
                .replacingOccurrences(of: "[\\\\/:*?\"<>|\\p{C}]", with: "-", options: .regularExpression)
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if name.isEmpty { name = "Archivo" }
            if URL(fileURLWithPath: name).pathExtension.isEmpty,
               let mimeType = response.mimeType,
               let suffix = UTType(mimeType: mimeType)?.preferredFilenameExtension {
                name += "." + suffix
            }
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let destination = folder.appendingPathComponent(UUID().uuidString + "-" + String(name.prefix(120)))
            try FileManager.default.copyItem(at: temporary, to: destination)
            refresh()
            message = MusicLocalized.format("Archivo descargado en TifloAcosta: %@. Está disponible en Mis descargas para importar a TifloLector o compartir.", name)
        } catch let error as NativeDownloadLinkError {
            message = error.localizedDescription
        } catch let error as URLError {
            switch error.code {
            case .timedOut:
                message = MusicLocalized.message("La descarga ha agotado el tiempo de espera. Comprueba la conexión.")
            case .notConnectedToInternet, .networkConnectionLost:
                message = MusicLocalized.message("No hay conexión a Internet disponible para descargar.")
            default:
                message = MusicLocalized.message("No fue posible descargar el archivo. Comprueba el enlace y vuelve a intentarlo.")
            }
        } catch {
            message = MusicLocalized.format("No se pudo guardar el archivo: %@", error.localizedDescription)
        }
    }

    private func removeOwnedFile(_ item: NativeDownload) throws {
        let url = item.url.standardizedFileURL
        guard !busy, url.deletingLastPathComponent() == folder.standardizedFileURL,
              downloads.contains(where: { $0.id == item.id }) else {
            throw CocoaError(.fileWriteNoPermission)
        }
        let values = try url.resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey])
        guard values.isRegularFile == true, values.isSymbolicLink != true else {
            throw CocoaError(.fileWriteNoPermission)
        }
        try FileManager.default.removeItem(at: url)
    }

    func delete(_ item: NativeDownload) throws {
        try removeOwnedFile(item)
        refresh()
    }

    func deleteSelected(_ selected: [NativeDownload]) -> (removed: Int, failed: Int) {
        guard !busy else { return (0, selected.count) }
        var removed = 0
        var failed = 0
        var seen = Set<URL>()
        for item in selected where seen.insert(item.id).inserted {
            do { try removeOwnedFile(item); removed += 1 }
            catch { failed += 1 }
        }
        refresh()
        return (removed, failed)
    }
}

struct NativeDownloadsScreen: View {
    @EnvironmentObject private var library: NativeReaderLibrary
    @StateObject private var store = NativeDownloadStore()
    @State private var address = ""
    @State private var alertText: String?
    @State private var pendingDeletion: NativeDownload?
    @State private var pendingBulkDeletion: [NativeDownload] = []
    @State private var confirmBulkDeletion = false
    @State private var importing = false

    private func announce() {
        if let message = store.message {
            UIAccessibility.post(notification: .announcement, argument: message)
        }
    }

    private func importFile(_ file: NativeDownload) {
        guard !importing, !store.busy else { return }
        importing = true
        Task {
            defer { importing = false }
            do {
                try await library.importFile(from: file.url)
                alertText = MusicLocalized.format("«%@» importado a TifloLector.", file.title)
            } catch {
                alertText = MusicLocalized.format("No se pudo importar «%@»: %@", file.title, error.localizedDescription)
            }
        }
    }

    var body: some View {
        List {
            Section("Descargar desde un enlace") {
                VStack(alignment: .leading, spacing: 10) {
                    Text("Esta sección permite descargar archivos mediante enlaces directos de Internet o de servicios en la nube, como Google Drive, siempre que permitan su descarga.")
                    Text("Copia el enlace, pulsa «Pegar enlace», después «Analizar enlace» y, si está disponible, «Descargar en TifloAcosta».")
                    Text("En «Mis descargas» podrás importar los archivos en TifloLector, compartirlos o eliminarlos.")
                    Text("El límite es de 100 MB por archivo. No admite carpetas completas ni vídeos de YouTube.")
                }
                .font(.subheadline)
                .foregroundStyle(TifloVisual.primaryText)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier("tiflo.download.instructions")

                TextField("Enlace HTTPS", text: $address)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .keyboardType(.URL)
                    .accessibilityLabel("Dirección del archivo")
                    .onChange(of: address) { _, _ in store.clearAnalysis() }

                Button("Pegar enlace") {
                    address = UIPasteboard.general.string ?? ""
                }

                Button(LocalizedStringKey(store.checking ? "Analizando enlace" : "Analizar enlace")) {
                    Task {
                        await store.analyze(address)
                        announce()
                    }
                }
                .disabled(store.checking || store.busy || address.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

                if let analysis = store.analysis {
                    Text(MusicLocalized.format("Contenido: %@", MusicLocalized.message(analysis.type)))
                        .font(.subheadline)
                        .foregroundStyle(TifloVisual.secondaryText)
                    Button(LocalizedStringKey(store.busy ? "Descargando en TifloAcosta" : "Descargar en TifloAcosta")) {
                        Task {
                            await store.download(analysis)
                            announce()
                        }
                    }
                    .disabled(store.busy || store.checking || !store.canDownload)
                    Link("Abrir enlace original", destination: analysis.sourceURL)
                        .accessibilityHint("Abre el enlace fuera de TifloAcosta para revisar permisos.")
                }
                if store.checking { ProgressView("Analizando enlace") }
                if store.busy { ProgressView("Descargando archivo") }
                if let message = store.message {
                    Text(message)
                        .foregroundStyle(TifloVisual.primaryText)
                        .accessibilityAddTraits(.updatesFrequently)
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Mis descargas") {
                if store.downloads.isEmpty {
                    Text("Todavía no hay archivos descargados.")
                }
                ForEach(store.downloads) { file in
                    Button {
                        importFile(file)
                    } label: {
                        Text(file.title)
                            .foregroundStyle(TifloVisual.primaryText)
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    }
                    .accessibilityLabel(file.title)
                    .accessibilityAction(named: Text("Importar en TifloLector")) { importFile(file) }
                    .accessibilityAction(named: Text("Compartir")) { NativeShare.present(url: file.url) }
                    .accessibilityAction(named: Text("Eliminar")) {
                        if !store.busy && !importing { pendingDeletion = file }
                    }
                    .disabled(importing)
                }
                if !store.downloads.isEmpty {
                    Button(role: .destructive) {
                        pendingBulkDeletion = store.downloads
                        confirmBulkDeletion = true
                    } label: { Text(nativeDownloadBulkText(0)) }
                    .disabled(store.busy || importing)
                }
                Text("Los archivos descargados se guardan en esta sección hasta que los elimines. Importarlos en TifloLector añade una copia a su biblioteca.")
                    .font(.footnote)
                    .foregroundStyle(TifloVisual.secondaryText)
            }
            .listRowBackground(TifloVisual.surfaceRaised)
        }
        .tifloScreenSurface()
        .navigationTitle("Descargas")
        .alert("Resultado", isPresented: Binding(
            get: { alertText != nil },
            set: { if !$0 { alertText = nil } }
        )) {
            Button("Aceptar", role: .cancel) { alertText = nil }
        } message: {
            Text(alertText ?? "")
        }
        .confirmationDialog(
            MusicLocalized.format("¿Eliminar «%@»?", pendingDeletion?.title ?? ""),
            isPresented: Binding(
                get: { pendingDeletion != nil },
                set: { if !$0 { pendingDeletion = nil } }
            ),
            titleVisibility: .visible
        ) {
            Button("Eliminar definitivamente", role: .destructive) {
                if let file = pendingDeletion, !store.busy && !importing {
                    do { try store.delete(file) }
                    catch { alertText = MusicLocalized.format("No se pudo eliminar la descarga: %@", error.localizedDescription) }
                }
                pendingDeletion = nil
            }
            Button("Cancelar", role: .cancel) { pendingDeletion = nil }
        } message: {
            Text("Este archivo se eliminará de Mis descargas, pero no de TifloLector si ya lo importaste.")
        }
        .confirmationDialog(nativeDownloadBulkText(0) + " (\(pendingBulkDeletion.count))",
                            isPresented: $confirmBulkDeletion, titleVisibility: .visible) {
            Button(role: .destructive) {
                guard !store.busy && !importing else { pendingBulkDeletion = []; return }
                let result = store.deleteSelected(pendingBulkDeletion)
                pendingBulkDeletion = []
                alertText = nativeDownloadBulkText(2) + ": \(result.removed). " + nativeDownloadBulkText(3) + ": \(result.failed)."
            } label: { Text(nativeDownloadBulkText(0)) }
            Button("Cancelar", role: .cancel) { pendingBulkDeletion = [] }
        } message: { Text(nativeDownloadBulkText(1)) }
    }
}

private func nativeDownloadBulkText(_ key: Int) -> String {
    let code = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
    let index = ["es","en","fr","de","it","pt"].firstIndex(of: code) ?? 0
    return [
        ["Eliminar todas las descargas","Delete all downloads","Supprimer tous les téléchargements","Alle Downloads löschen","Elimina tutti i download","Eliminar todas as transferências"],
        ["Se eliminarán definitivamente las copias seleccionadas de Mis descargas. Se conservarán los originales externos y las copias ya importadas a TifloLector.","The selected copies in My Downloads will be permanently deleted. External originals and copies already imported to TifloLector are kept.","Les copies sélectionnées seront définitivement supprimées de Mes téléchargements. Les originaux externes et les copies déjà importées dans TifloLector seront conservés.","Die ausgewählten Kopien in Meine Downloads werden endgültig gelöscht. Externe Originale und bereits in TifloLector importierte Kopien bleiben erhalten.","Le copie selezionate in I miei download saranno eliminate definitivamente. Gli originali esterni e le copie già importate in TifloLector saranno conservati.","As cópias selecionadas em As minhas transferências serão eliminadas definitivamente. Os originais externos e as cópias já importadas para o TifloLector serão mantidos."],
        ["Archivos eliminados","Files deleted","Fichiers supprimés","Gelöschte Dateien","File eliminati","Ficheiros eliminados"],
        ["Archivos no eliminados","Files not deleted","Fichiers non supprimés","Nicht gelöschte Dateien","File non eliminati","Ficheiros não eliminados"]
    ][key][index]
}
