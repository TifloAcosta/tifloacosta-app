import Foundation
import SwiftUI
import UIKit

// Novedades solo contiene incorporaciones propias del catálogo de TifloAcosta.
// Las noticias de fuentes externas pertenecen exclusivamente a Actualidad.
private enum NativeUpdateEntry: Identifiable {
    case resource(NativeCatalogItem)
    case video(NativeCatalogItem)

    var item: NativeCatalogItem {
        switch self {
        case .resource(let item): return item
        case .video(let item): return item
        }
    }

    var id: String {
        switch self {
        case .resource(let item): return "resource:" + item.id
        case .video(let item): return "video:" + item.id
        }
    }

    var publication: String {
        item.newsDate ?? item.publishedAt ?? ""
    }

    var kind: String {
        switch self {
        case .resource: return "Recurso de TifloAcosta"
        case .video: return "Vídeo del canal TifloAcosta"
        }
    }
}

struct NativeUpdatesScreen: View {
    @EnvironmentObject private var catalog: NativeCatalogStore
    @EnvironmentObject private var library: NativeReaderLibrary
    @EnvironmentObject private var resourceService: NativeResourceService
    @EnvironmentObject private var favorites: NativeFavoritesStore
    @AppStorage("native-ios-language") private var languageIndex = 0
    @Environment(\.openURL) private var openURL

    @State private var selectedResource: NativeCatalogItem?
    @State private var showingResource = false
    @State private var actionStatus: String?

    // Seleccionar las tres publicaciones propias más recientes, ya sean recursos
    // marcados como nuevos o vídeos del canal, sin noticias externas.
    private var latestUpdates: [NativeUpdateEntry] {
        let resources = catalog.resources
            .filter { (languageIndex > 1 || $0.lang == NativeAppLanguage.code(for: languageIndex)) && $0.isNew == true && $0.resourceURL != nil }
            .map(NativeUpdateEntry.resource)
        let videos = catalog.videos
            .filter { $0.videoURL != nil }
            .map(NativeUpdateEntry.video)

        return Array((resources + videos)
            .filter { !$0.publication.isEmpty }
            .sorted {
                if $0.publication != $1.publication {
                    return $0.publication > $1.publication
                }
                return $0.id < $1.id
            }
            .prefix(3))
    }

    private func announce(_ message: String) {
        actionStatus = message
        UIAccessibility.post(notification: .announcement, argument: message)
    }

    private func read(_ item: NativeCatalogItem) {
        selectedResource = item
        showingResource = true
    }

    private func save(_ item: NativeCatalogItem) {
        Task {
            do {
                try await resourceService.saveInReader(item, library: library)
                announce(MusicLocalized.format("«%@» guardado en TifloLector.", item.title))
            } catch {
                announce(MusicLocalized.format("No se pudo guardar «%@»: %@", item.title, error.localizedDescription))
            }
        }
    }

    private func download(_ item: NativeCatalogItem) {
        Task {
            do {
                try await resourceService.exportToFiles(item)
                announce(MusicLocalized.format("Selecciona una carpeta en Archivos para descargar «%@».", item.title))
            } catch {
                announce(MusicLocalized.format("No se pudo descargar «%@»: %@", item.title, error.localizedDescription))
            }
        }
    }

    private func openVideo(_ item: NativeCatalogItem) {
        if let url = item.videoURL {
            openURL(url)
        } else {
            announce(MusicLocalized.message("El enlace del vídeo no está disponible."))
        }
    }

    private func share(_ item: NativeCatalogItem, isVideo: Bool) {
        if isVideo {
            if let url = item.videoURL {
                NativeShare.present(url: url)
            } else {
                announce(MusicLocalized.message("No hay un enlace disponible para compartir."))
            }
            return
        }
        announce(MusicLocalized.message("Preparando exportación…"))
        Task {
            do { try await resourceService.shareDocument(item) }
            catch { announce(MusicLocalized.format("No se pudo compartir: %@", error.localizedDescription)) }
        }
    }

    private func titleLabel(_ entry: NativeUpdateEntry) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(entry.item.title)
                .font(.body)
                .foregroundStyle(TifloVisual.primaryText)
            Text(MusicLocalized.message(entry.kind))
                .font(.subheadline)
                .foregroundStyle(TifloVisual.secondaryText)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    var body: some View {
        List {
            Section("Últimas incorporaciones de TifloAcosta") {
                if latestUpdates.isEmpty {
                    Text("No hay incorporaciones recientes disponibles.")
                        .foregroundStyle(TifloVisual.secondaryText)
                }
                ForEach(latestUpdates) { entry in
                    switch entry {
                    case .resource(let item):
                        NavigationLink {
                            NativeRemoteResourceScreen(item: item)
                        } label: {
                            titleLabel(entry)
                        }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(MusicLocalized.format("%@. Recurso de TifloAcosta", item.title))
                        .accessibilityAction(named: Text("Leer")) { read(item) }
                        .accessibilityAction(named: Text("Guardar")) { save(item) }
                        .accessibilityAction(named: Text("Descargar")) { download(item) }
                        .accessibilityAction(named: Text("Compartir")) {
                            share(item, isVideo: false)
                        }
                        .accessibilityAction(named: Text(MusicLocalized.message(favorites.contains(.resource, item: item) ? "Quitar de favoritos" : "Añadir a favoritos"))) {
                            _ = favorites.toggle(.resource, item: item)
                        }

                    case .video(let item):
                        Button {
                            openVideo(item)
                        } label: {
                            titleLabel(entry)
                        }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(MusicLocalized.format("%@. Vídeo del canal TifloAcosta", item.title))
                        .accessibilityAction(named: Text("Abrir en YouTube")) {
                            openVideo(item)
                        }
                        .accessibilityAction(named: Text("Compartir")) {
                            share(item, isVideo: true)
                        }
                        .accessibilityAction(named: Text(MusicLocalized.message(favorites.contains(.video, item: item) ? "Quitar de favoritos" : "Añadir a favoritos"))) {
                            _ = favorites.toggle(.video, item: item)
                        }
                    }
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            if let actionStatus {
                Text(actionStatus)
                    .font(.footnote)
                    .foregroundStyle(TifloVisual.secondaryText)
                    .listRowBackground(TifloVisual.surfaceRaised)
            }
            Section("Actualizar contenidos") {
                Button("Actualizar novedades") {
                    Task {
                        await catalog.refresh()
                        let message = catalog.updateMessage ?? MusicLocalized.message("La actualización está en curso.")
                        actionStatus = message
                        UIAccessibility.post(notification: .announcement, argument: message)
                    }
                }
                .disabled(catalog.loading)
                if catalog.loading {
                    ProgressView("Actualizando novedades")
                }
                if let lastUpdated = catalog.lastUpdated {
                    Text(MusicLocalized.format("Última actualización correcta: %@", lastUpdated.formatted(date: .abbreviated, time: .shortened)))
                        .font(.footnote)
                } else {
                    Text("Todavía no se ha confirmado una actualización correcta.")
                        .font(.footnote)
                }
                if let error = catalog.error {
                    Text(error).foregroundStyle(TifloVisual.secondaryText)
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Novedades")
        .navigationDestination(isPresented: $showingResource) {
            if let selectedResource {
                NativeRemoteResourceScreen(item: selectedResource)
            }
        }
    }
}

func nativeMenuStyleText(_ key: Int) -> String {
    let code = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
    let index = ["es","en","fr","de","it","pt"].firstIndex(of: code) ?? 0
    return [
        ["Personalización","Personalization","Personnalisation","Personalisierung","Personalizzazione","Personalização"],
        ["Estilo de navegación por los menús","Menu navigation style","Style de navigation des menus","Menünavigationsstil","Stile di navigazione dei menu","Estilo de navegação nos menus"],
        ["Selector ajustable","Adjustable selector","Sélecteur réglable","Verstellbare Auswahl","Selettore regolabile","Seletor ajustável"],
        ["Anterior","Previous","Précédent","Zurück","Precedente","Anterior"],
        ["Siguiente","Next","Suivant","Weiter","Successivo","Seguinte"],
        ["Menú desplegable","Dropdown menu","Menu déroulant","Ausklappmenü","Menu a discesa","Menu pendente"],
        ["El cambio se aplica inmediatamente a los selectores compatibles, sin modificar sus valores.","Changes apply immediately to supported selectors without changing their values.","Le changement s’applique immédiatement aux sélecteurs compatibles sans modifier leurs valeurs.","Die Änderung gilt sofort für unterstützte Auswahlfelder, ohne deren Werte zu ändern.","La modifica si applica subito ai selettori compatibili senza cambiarne i valori.","A alteração aplica-se imediatamente aos seletores compatíveis sem alterar os valores."]
    ][key][index]
}

private struct NativeMenuStyleSettings: View {
    @AppStorage("native-menu-adjustable-v1") private var adjustable = false
    var body: some View {
        List {
            Section { 
                ForEach([false,true], id: \.self) { value in
                    Button { adjustable = value } label: {
                        HStack {
                            Text(nativeMenuStyleText(value ? 2 : 5))
                            Spacer()
                            if adjustable == value { Image(systemName: "checkmark").accessibilityHidden(true) }
                        }
                    }
                    .accessibilityAddTraits(adjustable == value ? .isSelected : [])
                }
                Text(nativeMenuStyleText(6)).font(.footnote)
            } header: { Text(nativeMenuStyleText(1)) }
        }
        .tifloScreenSurface()
        .navigationTitle(nativeMenuStyleText(0))
    }
}

struct NativeSettingsScreen: View {
    @AppStorage("native-ios-color-scheme") private var schemeIndex = 0
    @AppStorage("native-ios-text-size") private var textSizeIndex = 0
    @AppStorage("native-ios-line-spacing") private var lineSpacingIndex = 0
    @AppStorage("native-ios-strong-text") private var strongText = false
    @AppStorage("native-ios-language") private var languageIndex = 0
    @Environment(\.openURL) private var openURL
    @State private var showVisualSettings = false
    @State private var showBackups = false
    @State private var backupUnavailable = false
    @ObservedObject private var backups = NativeBackupCoordinator.shared
    @ObservedObject private var ownUpdatesNotifications = NativeOwnUpdatesNotifications.shared

    private var version: String {
        let dictionary = Bundle.main.infoDictionary
        let short = dictionary?["CFBundleShortVersionString"] as? String ?? "1.0"
        let build = dictionary?["CFBundleVersion"] as? String ?? ""
        return "\(short) (\(build))"
    }

    var body: some View {
        Form {
            Section {
                NativeChoiceMenu(
                    title: "Idioma",
                    choices: NativeAppLanguage.names,
                    selectedIndex: $languageIndex
                )
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section {
                DisclosureGroup("Ajustes visuales", isExpanded: $showVisualSettings) {
                    NativeChoiceMenu(
                        title: "Perfil de contraste",
                        choices: ["Seguir el sistema", "Alto contraste claro", "Alto contraste oscuro"],
                        selectedIndex: $schemeIndex
                    )
                    NativeChoiceMenu(
                        title: "Tamaño del texto",
                        choices: ["Predeterminado", "Grande", "Muy grande", "Máximo"],
                        selectedIndex: $textSizeIndex
                    )
                    Text("El tamaño nunca será inferior al configurado en Accesibilidad de iOS.")
                        .font(.footnote)
                        .foregroundStyle(TifloVisual.secondaryText)
                    NativeChoiceMenu(
                        title: "Separación entre líneas",
                        choices: ["Normal", "Cómoda", "Amplia"],
                        selectedIndex: $lineSpacingIndex
                    )
                    Toggle("Usar texto reforzado", isOn: $strongText)
                        .tint(TifloVisual.actionTint)
                    Button("Restablecer ajustes visuales") {
                        schemeIndex = 0
                        textSizeIndex = 0
                        lineSpacingIndex = 0
                        strongText = false
                        UIAccessibility.post(notification: .announcement, argument: MusicLocalized.format("Ajustes visuales restablecidos."))
                    }
                }
                .accessibilityHint("Abre este menú para modificar la presentación de TifloAcosta.")
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section {
                NavigationLink { NativeMenuStyleSettings() } label: { Text(nativeMenuStyleText(0)) }
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section {
                NavigationLink {
                    NativeStorageCacheScreen()
                } label: {
                    Text(nativeCacheText(0))
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Copias de seguridad") {
                Button("Gestionar copias de seguridad") {
                    if backups.beginManagement() { showBackups = true }
                    else { backupUnavailable = true }
                }
                .accessibilityIdentifier("tiflo.settings.backups")
                .accessibilityHint("Crea, consulta y recupera copias locales o en iCloud.")
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Atajos de Siri") {
                NavigationLink("Consultar y configurar atajos") {
                    NativeSiriShortcutsHelpScreen()
                }
                Text("Las acciones de TifloAcosta están disponibles en Atajos de Apple. Puedes crear tus propias frases de activación desde la aplicación Atajos.")
                    .font(.footnote)
                    .foregroundStyle(TifloVisual.secondaryText)
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Notificaciones de novedades propias") {
                Text("Los avisos automáticos solo pueden referirse a nuevos documentos de TifloAcosta y vídeos de su canal. No se generan avisos desde Actualidad ni desde fuentes externas.")
                    .font(.footnote)
                    .foregroundStyle(TifloVisual.secondaryText)
                Text("Estos avisos locales se comprueban cuando la aplicación actualiza su catálogo; no son notificaciones push mientras está cerrada.")
                    .font(.footnote)
                    .foregroundStyle(TifloVisual.secondaryText)
                if ownUpdatesNotifications.enabled {
                    Button("Desactivar avisos de novedades") {
                        ownUpdatesNotifications.disable()
                    }
                } else {
                    Button("Activar avisos de novedades") {
                        Task { await ownUpdatesNotifications.enable() }
                    }
                }
                if !ownUpdatesNotifications.status.isEmpty {
                    Text(ownUpdatesNotifications.status)
                        .font(.footnote)
                        .accessibilityAddTraits(.updatesFrequently)
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Elementos compartidos") {
                NavigationLink("Revisar elementos pendientes") {
                    NativeInboxScreen()
                }
                Text("Los documentos y textos compartidos se incorporan a TifloLector automáticamente. Consulta esta sección para revisar enlaces y elementos que no se hayan podido importar.")
                    .font(.footnote)
                    .foregroundStyle(TifloVisual.secondaryText)
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Contacto y redes") {
                NavigationLink("Abrir contacto y redes") {
                    NativeContactScreen()
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Privacidad y accesibilidad") {
                NavigationLink("Consultar privacidad y accesibilidad") {
                    NativePrivacyAccessibilityScreen()
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Ayuda y diagnóstico") {
                NavigationLink("Comunicar incidencia de accesibilidad") {
                    NativeAccessibilityReportScreen()
                }
                Text("Puedes describir el problema y compartir un informe opcional con información técnica básica. El envío siempre depende de tu confirmación.")
                    .font(.footnote)
                    .foregroundStyle(TifloVisual.secondaryText)
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Aplicación") {
                LabeledContent("Versión", value: version)
                Text("TifloAcosta para iOS utiliza pantallas nativas.")
                    .font(.footnote)
                Button("Sitio web de TifloAcosta") {
                    if let url = URL(string: "https://tifloacosta.com") { openURL(url) }
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)
        }
        .tifloScreenSurface()
        .navigationTitle("Configuración")
        .fullScreenCover(isPresented: $showBackups, onDismiss: { backups.endManagement() }) {
            NativeBackupManagementScreen()
                .tifloVisualPreferences()
        }
        .alert("Copias de seguridad", isPresented: $backupUnavailable) {
            Button("Aceptar", role: .cancel) {}
        } message: {
            Text("Hay otra operación de copia en curso. Inténtalo cuando termine.")
        }
    }
}


/// Guía accesible de las acciones App Intents registradas en TifloAcosta.
struct NativeSiriShortcutsHelpScreen: View {
    @Environment(\.openURL) private var openURL

    private let shortcuts: [(name: String, detail: String)] = [
        ("Abrir Actualidad", "Accede a las noticias de Actualidad."),
        ("Abrir TifloLector", "Abre la biblioteca de documentos."),
        ("Continuar el último libro", "Recupera la lectura del último libro abierto."),
        ("Abrir Vídeos", "Abre la sección de vídeos accesibles.")
    ]

    var body: some View {
        List {
            Section("Atajos disponibles") {
                ForEach(shortcuts.indices, id: \.self) { index in
                    LabeledContent {
                        Text(LocalizedStringKey(shortcuts[index].detail))
                    } label: {
                        Text(LocalizedStringKey(shortcuts[index].name))
                    }
                }
            }
            Section("Frases personales") {
                Text("Para usar tus propias órdenes, abre Atajos, crea un nuevo atajo y añade una de las acciones de TifloAcosta. Ponle el nombre con el que quieras llamarlo mediante Siri.")
                Button("Abrir la aplicación Atajos") {
                    guard let url = URL(string: "shortcuts://") else { return }
                    openURL(url)
                }
                .accessibilityHint("Abre la aplicación Atajos de Apple, si está disponible.")
                Text("No es necesario activar permisos individuales en TifloAcosta para utilizar las acciones publicadas por la aplicación.")
                    .font(.footnote)
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Atajos de Siri")
    }
}

private func nativeCacheText(_ key: Int) -> String {
    let code = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
    let index = ["es","en","fr","de","it","pt"].firstIndex(of: code) ?? 0
    return [
        ["Almacenamiento","Storage","Stockage","Speicher","Archiviazione","Armazenamento"],
        ["Caché de los catálogos de Multicines","Cinema catalogue caches","Caches des catalogues de cinéma","Caches der Kinokataloge","Cache dei cataloghi cinema","Cache dos catálogos de cinema"],
        ["Limpiar caché","Clear cache","Vider le cache","Cache leeren","Svuota cache","Limpar cache"],
        ["Se eliminarán índices regenerables y archivos de trabajo abandonados de al menos 24 horas. Se conservan Recursos, archivos personales, descargas y conversiones terminadas.","Regenerable indexes and abandoned work files at least 24 hours old will be removed. Resources, personal files, downloads and completed conversions are kept.","Les index régénérables et fichiers de travail abandonnés depuis au moins 24 heures seront supprimés. Ressources, fichiers personnels, téléchargements et conversions terminées sont conservés.","Erneuerbare Indizes und verwaiste Arbeitsdateien ab 24 Stunden werden entfernt. Ressourcen, persönliche Dateien, Downloads und fertige Konvertierungen bleiben erhalten.","Saranno rimossi indici rigenerabili e file di lavoro abbandonati da almeno 24 ore. Risorse, file personali, download e conversioni finite restano.","Serão removidos índices regeneráveis e ficheiros de trabalho abandonados há pelo menos 24 horas. Recursos, ficheiros pessoais, descargas e conversões concluídas mantêm-se."],
        ["Bytes eliminados","Bytes removed","Octets supprimés","Gelöschte Bytes","Byte rimossi","Bytes removidos"],
        ["El catálogo está en uso. Inténtalo más tarde.","The catalogue is in use. Try again later.","Le catalogue est utilisé. Réessayez plus tard.","Der Katalog wird verwendet. Versuche es später erneut.","Il catalogo è in uso. Riprova più tardi.","O catálogo está em uso. Tente mais tarde."],
        ["No se pudo eliminar toda la caché seleccionada.","Some selected cache files could not be removed.","Impossible de supprimer tout le cache sélectionné.","Ein Teil des ausgewählten Caches konnte nicht gelöscht werden.","Impossibile rimuovere tutta la cache selezionata.","Não foi possível remover toda a cache selecionada."],
        ["Actualizar información","Refresh information","Actualiser les informations","Informationen aktualisieren","Aggiorna informazioni","Atualizar informações"],
        ["Archivos temporales recuperables","Recoverable temporary files","Fichiers temporaires récupérables","Freigebbare temporäre Dateien","File temporanei recuperabili","Ficheiros temporários recuperáveis"],
        ["Espacio recuperable comprobado","Verified reclaimable storage","Espace récupérable vérifié","Geprüfter freigebbarer Speicher","Spazio recuperabile verificato","Espaço recuperável verificado"],
        ["Limpieza automática de temporales","Automatic temporary cleanup","Nettoyage automatique des temporaires","Automatische Bereinigung temporärer Dateien","Pulizia automatica dei temporanei","Limpeza automática de temporários"],
        ["Al abrir la aplicación, como máximo una vez al día, elimina archivos de trabajo abandonados de al menos siete días. Desactivada inicialmente.","On launch, at most daily, removes abandoned work files at least seven days old. Off by default.","Au lancement, au plus une fois par jour, supprime les fichiers de travail abandonnés depuis sept jours. Désactivé par défaut.","Beim Start, höchstens täglich, werden verwaiste Arbeitsdateien ab sieben Tagen entfernt. Standardmäßig aus.","All’avvio, al massimo una volta al giorno, elimina file di lavoro abbandonati da sette giorni. Disattivata per impostazione predefinita.","Ao abrir, no máximo uma vez por dia, elimina ficheiros de trabalho abandonados há sete dias. Desativada inicialmente."],
        ["Operaciones activas omitidas; el total es parcial.","Active operations skipped; total is partial.","Opérations actives ignorées ; total partiel.","Aktive Vorgänge übersprungen; Teilsumme.","Operazioni attive escluse; totale parziale.","Operações ativas omitidas; total parcial."],
        ["Índice multimedia de Actualidad","News multimedia index","Index multimédia d’actualité","Multimedia-Nachrichtenindex","Indice multimediale delle notizie","Índice multimédia da atualidade"]
    ][key][index]
}

@MainActor
private struct NativeStorageCacheScreen: View {
    @State private var result: NativeCinemaDriveIndex.CacheCleanupResult?
    @State private var audioResult: NativeCinemaDriveIndex.CacheCleanupResult?
    @State private var temporary: NativeCinemaDriveIndex.CacheCleanupResult?
    @State private var mediaResult: NativeCinemaDriveIndex.CacheCleanupResult?
    @EnvironmentObject private var media: NativeMediaStore
    @AppStorage(NativeTemporaryCache.automaticKey) private var automatic = false
    @State private var busy = false
    @State private var confirm = false

    private func perform(_ clear: Bool) async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        let value = await NativeCinemaDriveIndex.shared.manageCache(clear: clear)
        let audio = await NativeAudiocinematecaCache.shared.manageCache(clear: clear)
        result = value
        audioResult = audio
        let scratch = await NativeTemporaryCache.shared.manage(clear: clear)
        let publicMedia = media.manageCache(clear: clear)
        temporary = scratch
        mediaResult = publicMedia
        let values = [value,audio,scratch,publicMedia]
        if clear || values.contains(where: { $0.skipped }) {
            let announcement = nativeCacheText(4) + ": " + String(values.reduce(0) { $0 + $1.removed }) +
                (values.contains(where: { $0.skipped }) ? ". " + nativeCacheText(12) : "") +
                (values.contains(where: { $0.failed }) ? ". " + nativeCacheText(6) : "")
            UIAccessibility.post(notification: .announcement, argument: announcement)
        }
    }

    var body: some View {
        List {
            Section {
                Text(nativeCacheText(1))
                if let result, let audioResult {
                    Text("Universo Audesc")
                    if result.skipped { Text(nativeCacheText(5)) }
                    else { Text(ByteCountFormatter.string(fromByteCount: result.remaining, countStyle: .file)) }
                    Text("Audiocinemateca")
                    if audioResult.skipped { Text(nativeCacheText(5)) }
                    else { Text(ByteCountFormatter.string(fromByteCount: audioResult.remaining, countStyle: .file)) }
                    if let temporary, let mediaResult {
                        Text(nativeCacheText(13))
                        Text(ByteCountFormatter.string(fromByteCount: mediaResult.remaining, countStyle: .file))
                        Text(nativeCacheText(8))
                        Text(ByteCountFormatter.string(fromByteCount: temporary.remaining, countStyle: .file))
                        let values = [result,audioResult,temporary,mediaResult]
                        Text(nativeCacheText(9) + ": " + ByteCountFormatter.string(fromByteCount: values.reduce(0) { $0 + $1.remaining }, countStyle: .file))
                        Text(nativeCacheText(4) + ": " + String(values.reduce(0) { $0 + $1.removed }))
                        if values.contains(where: { $0.skipped }) { Text(nativeCacheText(12)) }
                        if values.contains(where: { $0.failed }) { Text(nativeCacheText(6)) }
                    }
                }
                Text(nativeCacheText(3))
                Toggle(nativeCacheText(10), isOn: $automatic).disabled(busy)
                Text(nativeCacheText(11))
                Button { Task { await perform(false) } } label: { Text(nativeCacheText(7)) }
                    .disabled(busy)
                Button { confirm = true } label: { Text(nativeCacheText(2)) }
                    .disabled(busy)
            }
        }
        .tifloScreenSurface()
        .navigationTitle(nativeCacheText(0))
        .task { await perform(false) }
        .confirmationDialog(nativeCacheText(2), isPresented: $confirm, titleVisibility: .visible) {
            Button(role: .destructive) { Task { await perform(true) } } label: { Text(nativeCacheText(2)) }
            Button("Cancelar", role: .cancel) {}
        } message: { Text(nativeCacheText(3)) }
    }
}


/// Only explicitly disposable work products; no completed exports, offline media,
/// library records, credentials, backups or Recursos are eligible.
final class NativeTemporaryCache: @unchecked Sendable {
    static let shared = NativeTemporaryCache()
    static let automaticKey = "native-temporary-cleanup-enabled-v1"
    private static let lastKey = "native-temporary-cleanup-last-v1"
    private let lock = NSLock()
    private var active = Set<String>()
    private let day: TimeInterval = 86_400
    private init() {}

    func claim(_ url: URL) {
        lock.lock(); defer { lock.unlock() }
        active.insert(url.standardizedFileURL.path)
    }
    func release(_ url: URL) {
        lock.lock(); defer { lock.unlock() }
        try? FileManager.default.removeItem(at: url)
        active.remove(url.standardizedFileURL.path)
    }
    static func oldEnough(_ modified: Date, now: Date, age: TimeInterval) -> Bool {
        modified <= now && now.timeIntervalSince(modified) >= age
    }
    private func scan(clear: Bool, age: TimeInterval, now: Date) -> NativeCinemaDriveIndex.CacheCleanupResult {
        lock.lock(); defer { lock.unlock() }
        let manager = FileManager.default
        let support = manager.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let temp = manager.temporaryDirectory
        let uuid = "[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}"
        let roots: [(URL,String,Bool)] = [
            (support.appendingPathComponent("TifloCinemaPersonal"), "^" + uuid + "[.]part$", false),
            (support.appendingPathComponent("TifloCinemaAudiocinemateca"), "^" + uuid + "[.]part[.](mp3|m4a)$", false),
            (temp.appendingPathComponent("TifloLectorExport"), "^" + uuid + "[.]mp3chunks$", false),
            (temp, "^TifloDaisy-" + uuid + "$", true)
        ]
        let keys: Set<URLResourceKey> = [.isRegularFileKey,.isDirectoryKey,.isSymbolicLinkKey,.contentModificationDateKey,.fileSizeKey]
        var remaining: Int64 = 0, removed: Int64 = 0
        var skipped = false, failed = false
        for (root,pattern,directory) in roots {
            guard manager.fileExists(atPath: root.path) else { continue }
            do {
                let rootValues = try root.resourceValues(forKeys: [.isDirectoryKey,.isSymbolicLinkKey])
                guard rootValues.isDirectory == true, rootValues.isSymbolicLink != true else { failed = true; continue }
                let candidates = try manager.contentsOfDirectory(at: root, includingPropertiesForKeys: Array(keys))
                for url in candidates where url.lastPathComponent.range(of: pattern, options: .regularExpression) != nil {
                    if active.contains(url.standardizedFileURL.path) { skipped = true; continue }
                    do {
                        let values = try url.resourceValues(forKeys: keys)
                        guard values.isSymbolicLink != true,
                              url.resolvingSymlinksInPath() == root.resolvingSymlinksInPath().appendingPathComponent(url.lastPathComponent, isDirectory: directory),
                              directory ? values.isDirectory == true : values.isRegularFile == true,
                              let modified = values.contentModificationDate else { failed = true; continue }
                        guard Self.oldEnough(modified, now: now, age: age) else { continue }
                        var bytes = Int64(values.fileSize ?? 0)
                        if directory {
                            var invalid = false
                            bytes = 0
                            guard let entries = manager.enumerator(at: url, includingPropertiesForKeys: Array(keys), options: [], errorHandler: { _,_ in invalid = true; return false }) else { failed = true; continue }
                            for case let child as URL in entries {
                                let childValues = try child.resourceValues(forKeys: keys)
                                guard childValues.isSymbolicLink != true,
                                      childValues.isDirectory == true || childValues.isRegularFile == true,
                                      let date = childValues.contentModificationDate,
                                      Self.oldEnough(date, now: now, age: age) else { invalid = true; break }
                                if childValues.isRegularFile == true { bytes += Int64(childValues.fileSize ?? 0) }
                            }
                            if invalid { skipped = true; continue }
                        }
                        if clear {
                            do { try manager.removeItem(at: url); removed += bytes }
                            catch { failed = true; remaining += bytes }
                        } else { remaining += bytes }
                    } catch { failed = true }
                }
            } catch { failed = true }
        }
        return .init(remaining: remaining, removed: removed, skipped: skipped, failed: failed)
    }
    func manage(clear: Bool) async -> NativeCinemaDriveIndex.CacheCleanupResult {
        await Task.detached(priority: .utility) { self.scan(clear: clear, age: self.day, now: .now) }.value
    }
    func automaticIfDue() async {
        guard UserDefaults.standard.bool(forKey: Self.automaticKey) else { return }
        let now = Date()
        if let last = UserDefaults.standard.object(forKey: Self.lastKey) as? Date,
           !Self.oldEnough(last, now: now, age: day) { return }
        UserDefaults.standard.set(now, forKey: Self.lastKey)
        _ = await Task.detached(priority: .utility) { self.scan(clear: true, age: 7 * self.day, now: now) }.value
    }
}
