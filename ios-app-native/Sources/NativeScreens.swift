import SwiftUI
import UIKit
import Combine

// Orden acordado de la portada TifloAcosta, con navegación SwiftUI.
private enum NativeDestination: String, CaseIterable, Hashable, Identifiable {
    case actualidad = "Actualidad"
    case recursos = "Recursos"
    case tifloLector = "TifloLector"
    case miMusica = "Mi Música"
    case multicines = "Multicines Accesibles"
    case recibidos = "Recibidos"
    case novedades = "Novedades"
    case descargas = "Descargar desde un enlace"
    case favoritos = "Favoritos"
    case videos = "Vídeos"
    case podcasts = "Podcast"
    case contacto = "Contacto y redes"
    case privacidad = "Privacidad y accesibilidad"
    case configuracion = "Configuración"

    var id: String { rawValue }
}

// Símbolo dibujado con trazos nativos, siguiendo las proporciones del
// emblema vectorial oficial, sin cargar imágenes web ni introducir WebView.
private struct NativeBrandMark: View {
    var body: some View {
        Canvas { context, size in
            let factor = min(size.width, size.height) / 290.88
            context.scaleBy(x: factor, y: factor)

            var glyph = Path()
            glyph.addRect(CGRect(x: 32.0832, y: 63.9936, width: 139.392, height: 32.9472))
            glyph.addRect(CGRect(x: 70.0992, y: 86.8032, width: 35.4816, height: 136.8576))
            glyph.move(to: CGPoint(x: 95.4432, y: 223.6608))
            glyph.addLine(to: CGPoint(x: 130.9248, y: 223.6608))
            glyph.addLine(to: CGPoint(x: 166.4064, y: 96.9408))
            glyph.addLine(to: CGPoint(x: 146.1312, y: 96.9408))
            glyph.closeSubpath()
            glyph.move(to: CGPoint(x: 166.4064, y: 96.9408))
            glyph.addLine(to: CGPoint(x: 227.232, y: 223.6608))
            glyph.addLine(to: CGPoint(x: 189.216, y: 223.6608))
            glyph.addLine(to: CGPoint(x: 156.2688, y: 140.0256))
            glyph.closeSubpath()
            glyph.addRect(CGRect(x: 130.9248, y: 167.904, width: 58.2912, height: 20.2752))
            context.fill(glyph, with: .color(.white))

            // Ondas curvas del emblema; el trazado queda dentro de Canvas.
            for (radius, color) in [
                (71.0, TifloVisual.brandMarkHighlight),
                (51.0, Color.white),
                (32.0, TifloVisual.brandMarkHighlight)
            ] {
                var wave = Path()
                wave.addArc(
                    center: CGPoint(x: 151, y: 101),
                    radius: radius,
                    startAngle: .degrees(-78),
                    endAngle: .degrees(-7),
                    clockwise: false
                )
                context.stroke(wave, with: .color(color), lineWidth: 12)
            }
        }
        .accessibilityHidden(true)
    }
}

struct NativeHomeScreen: View {
    @EnvironmentObject private var inbox: NativeShareInbox
    @EnvironmentObject private var library: NativeReaderLibrary
    @EnvironmentObject private var podcastPlayer: NativePodcastPlayer
    @EnvironmentObject private var podcastLibrary: NativePodcastLibrary
    @EnvironmentObject private var podcastDownloads: NativePodcastDownloads
    @EnvironmentObject private var favorites: NativeFavoritesStore
    @EnvironmentObject private var readingActivity: NativeReadingActivity
    @ObservedObject private var backups = NativeBackupCoordinator.shared
    @Environment(\.scenePhase) private var scenePhase
    @StateObject private var sharedReadingSpeech = NativeReadingSpeech()
    @EnvironmentObject private var catalog: NativeCatalogStore
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @AppStorage("native-ios-language") private var languageIndex = 0
    @State private var searchText = ""
    @State private var submittedSearch = ""
    @State private var showingSearch = false
    @State private var navigationPath = NavigationPath()
    @State private var podcastScreenVisible = false
    @State private var lastPodcastProgressEpisodeID = ""
    @State private var lastPodcastProgressSeconds = 0.0

    private func processSharedContent() {
        guard !backups.blocksExternalActions else { return }
        let receivedMusic = inbox.importPendingMusicContent()
        Task {
            guard !backups.blocksExternalActions else { return }
            await inbox.importPendingReaderContent(into: library)
            if receivedMusic && inbox.readyToRead == nil {
                navigationPath = NavigationPath()
                navigationPath.append(NativeDestination.miMusica)
            }
        }
    }

    private func openRequestedShortcut() {
        guard !backups.blocksExternalActions else { return }
        let defaults = UserDefaults.standard
        guard let route = defaults.string(forKey: NativeShortcutRoute.key) else { return }
        let destination: NativeDestination?
        switch route {
        case "actualidad": destination = .actualidad
        case "tifloLector": destination = .tifloLector
        case "createBookmark":
            // Preserve the current reader screen and its playback position.
            defaults.removeObject(forKey: NativeShortcutRoute.key)
            NativeQuickBookmarkBridge.save()
            return
        case "resumeReader":
            // The library consumes this request after it has opened.
            defaults.set(true, forKey: "native-ios-resume-last-book-shortcut-v1")
            destination = .tifloLector
        case "videos": destination = .videos
        case "miMusica": destination = .miMusica
        default: destination = nil
        }
        defaults.removeObject(forKey: NativeShortcutRoute.key)
        guard let destination else { return }
        navigationPath = NavigationPath()
        navigationPath.append(destination)
    }

    private var automaticBackupEligible: Bool {
        scenePhase == .active && navigationPath.isEmpty && !showingSearch &&
            !backups.isManagingBackups && !backups.requiresRecovery &&
            inbox.readyForBackupManagement && podcastPlayer.episode == nil
    }

    private func runAutomaticBackupChecks() async {
        while automaticBackupEligible && !Task.isCancelled {
            do {
                let result = try await backups.runAutomaticBackupIfDue(reader: library,
                    podcastLibrary: podcastLibrary, podcastDownloads: podcastDownloads,
                    favorites: favorites, activity: readingActivity,
                    canCollectSnapshot: { automaticBackupEligible && !Task.isCancelled })
                backups.recordAutomaticNotice(result)
            } catch is CancellationError {
                return
            } catch {
                if !Task.isCancelled { backups.recordAutomaticFailure() }
            }
            do { try await Task.sleep(nanoseconds: 60_000_000_000) }
            catch { return }
        }
    }

    private func search() {
        let term = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !term.isEmpty else { return }
        submittedSearch = term
        showingSearch = true
    }

    // Una portada compacta y adaptable. ScrollView evita los márgenes y
    // alturas automáticas de List(.insetGrouped) en tamaños de accesibilidad.
    // No se limita Dynamic Type ni se cambia el recorrido de VoiceOver.
    private var brandHeader: some View {
        AnyLayout(
            dynamicTypeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
                : AnyLayout(HStackLayout(alignment: .center, spacing: 12))
        ) {
            NativeBrandMark()
                .frame(width: 48, height: 48)
            VStack(alignment: .leading, spacing: 4) {
                Text("TifloAcosta App")
                    .font(.title3.bold())
                    .accessibilityAddTraits(.isHeader)
                Text("Recursos de accesibilidad y tecnología, organizados para llegar a ellos sin perderse por el camino.")
                    .font(.subheadline)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(
            RoundedRectangle(cornerRadius: TifloVisual.cornerRadius)
                .fill(TifloVisual.brandDeepRed)
        )
    }

    private var searchPanel: some View {
        VStack(alignment: .leading, spacing: 10) {
            TextField("Buscar con TifloAcosta", text: $searchText)
                .textFieldStyle(.plain)
                .font(.body)
                .submitLabel(.search)
                .textInputAutocapitalization(.sentences)
                .onSubmit(search)
                .padding(.horizontal, 14)
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(
                    RoundedRectangle(cornerRadius: TifloVisual.controlCornerRadius)
                        .fill(TifloVisual.surfaceRaised)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: TifloVisual.controlCornerRadius)
                        .strokeBorder(TifloVisual.border, lineWidth: 1)
                )

            if !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Button("Buscar", action: search)
                    .buttonStyle(.borderedProminent)
                    .tint(TifloVisual.brandRed)
                    .frame(minHeight: 48)
            }
        }
    }

    private var guidePanel: some View {
        NavigationLink {
            NativeUsageGuideScreen()
        } label: {
            HStack(spacing: 12) {
                RoundedRectangle(cornerRadius: 2)
                    .fill(TifloVisual.brandRed)
                    .frame(width: 4, height: 28)
                    .accessibilityHidden(true)
                Text(LocalizedStringKey("Guía de uso"))
                    .font(.body.weight(.semibold))
                    .foregroundStyle(TifloVisual.primaryText)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 8)
                Image(systemName: "chevron.right")
                    .foregroundStyle(TifloVisual.secondaryText)
                    .accessibilityHidden(true)
            }
            .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
            .padding(16)
            .background(
                RoundedRectangle(cornerRadius: TifloVisual.cornerRadius)
                    .fill(TifloVisual.surfaceRaised)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(LocalizedStringKey("Guía de uso")))
        .accessibilityHint(Text(LocalizedStringKey("Instrucciones para utilizar cada sección de TifloAcosta.")))
    }

    private var destinationsPanel: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Secciones")
                .font(.headline)
                .foregroundStyle(TifloVisual.primaryText)
                .accessibilityAddTraits(.isHeader)

            // The home menu has only eleven entries. Keep every accessibility
            // element instantiated even beyond the viewport: lazy loading can
            // leave VoiceOver without a successor at the visible boundary.
            VStack(spacing: 0) {
                ForEach(NativeDestination.allCases.filter { $0 != .privacidad && $0 != .contacto && $0 != .recibidos }) { destination in
                    NavigationLink(value: destination) {
                        HStack(spacing: 12) {
                            RoundedRectangle(cornerRadius: 2)
                                .fill(TifloVisual.brandRed)
                                .frame(width: 4, height: 28)
                                .accessibilityHidden(true)
                            Text(LocalizedStringKey(destination.rawValue))
                                .font(.body)
                                .foregroundStyle(.primary)
                                .fixedSize(horizontal: false, vertical: true)
                            Spacer(minLength: 8)
                            Image(systemName: "chevron.right")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(TifloVisual.secondaryText)
                                .accessibilityHidden(true)
                        }
                        .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 6)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text(LocalizedStringKey(destination.rawValue)))
                    .accessibilityIdentifier("tiflo.home." + destination.rawValue)

                    if destination != NativeDestination.allCases.last {
                        Divider()
                            .padding(.leading, 32)
                            .accessibilityHidden(true)
                    }
                }
            }
            .background(
                RoundedRectangle(cornerRadius: TifloVisual.cornerRadius)
                    .fill(TifloVisual.surfaceRaised)
            )
        }
    }

    private func closePodcastPlayback() {
        podcastPlayer.updatePosition()
        if let episode = podcastPlayer.episode {
            podcastLibrary.remember(episode, seconds: podcastPlayer.seconds,
                                    duration: podcastPlayer.duration)
        }
        podcastPlayer.stop()
    }

    private var persistentPodcastControls: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let episode = podcastPlayer.episode {
                Text(MusicLocalized.format("Escuchando en TifloAcosta: %@", episode.title))
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                    .accessibilityLabel(MusicLocalized.format("Podcast en reproducción: %@", episode.title))
                HStack(spacing: 12) {
                    Button(MusicLocalized.message(podcastPlayer.isPlaying ? "Pausar" : "Reproducir")) {
                        podcastPlayer.toggle()
                    }
                    Button("Retroceder 30 segundos") { podcastPlayer.skip(-30) }
                    Button("Avanzar 30 segundos") { podcastPlayer.skip(30) }
                    Button("Cerrar reproductor") { closePodcastPlayback() }
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(TifloVisual.surfaceRaised)
        .accessibilityElement(children: .contain)
    }

    var body: some View {
        NavigationStack(path: $navigationPath) {
            ScrollView {
                VStack(alignment: .leading, spacing: TifloVisual.sectionSpacing) {
                    brandHeader
                    NativeStoreUpdateNotice(language: NativeAppLanguage.code(for: languageIndex))
                    searchPanel
                    guidePanel
                    destinationsPanel

                    if let error = catalog.error {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(error).foregroundStyle(TifloVisual.secondaryText)
                            Button("Actualizar contenido") {
                                Task { await catalog.refresh() }
                            }
                        }
                    }
                }
                .frame(maxWidth: 680)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 16)
                .padding(.vertical, 16)
            }
            .background(TifloVisual.canvas)
            .tifloScreenSurface()
            .navigationTitle("Inicio")
            .safeAreaInset(edge: .bottom) {
                if let progress = inbox.readerImportProgress {
                    ProgressView {
                        Text(progress)
                    }
                    .padding()
                    .frame(maxWidth: .infinity)
                    .background(.regularMaterial)
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .navigationDestination(item: $inbox.readyToRead) { document in
                NativeReadingScreen(document: document, speech: sharedReadingSpeech,
                                    importOCRStatus: inbox.ocrStatus(for: document))
            }
            .onAppear {
                processSharedContent()
                openRequestedShortcut()
            }
            .onReceive(NotificationCenter.default.publisher(for: .nativeShortcutRouteRequested)) { _ in
                openRequestedShortcut()
            }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active {
                    processSharedContent()
                    openRequestedShortcut()
                }
            }
            .onChange(of: backups.blocksExternalActions) { _, blocked in
                if !blocked && scenePhase == .active {
                    processSharedContent()
                    openRequestedShortcut()
                }
            }
            .task(id: automaticBackupEligible) {
                if automaticBackupEligible { await runAutomaticBackupChecks() }
            }
            .navigationDestination(isPresented: $showingSearch) {
                NativeSearchResultsScreen(query: submittedSearch)
            }
            .navigationDestination(for: NativeDestination.self) { destination in
                switch destination {
                case .actualidad: NativeNewsScreen()
                case .recursos: NativeResourcesScreen()
                case .tifloLector: NativeReaderLibraryScreen()
                case .miMusica: NativeMyMusicScreen()
                case .multicines: NativeAccessibleCinemaScreen()
                case .recibidos: NativeInboxScreen()
                case .novedades: NativeUpdatesScreen()
                case .descargas: NativeDownloadsScreen()
                case .videos: NativeVideosScreen()
                case .podcasts: NativePodcastScreen()
                    .onAppear { podcastScreenVisible = true }
                    .onDisappear { podcastScreenVisible = false }
                case .configuracion: NativeSettingsScreen()
                case .contacto: NativeContactScreen()
                case .favoritos: NativeFavoritesScreen()
                case .privacidad: NativePrivacyAccessibilityScreen()
                }
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if podcastPlayer.episode != nil && !podcastScreenVisible && !backups.isManagingBackups {
                persistentPodcastControls
            }
        }
        .onAppear {
            podcastPlayer.resolveAudioURL = { episode in
                podcastDownloads.localURL(for: episode.id)
            }
            podcastPlayer.onEpisodeFinished = { completed in
                podcastLibrary.clearProgress(for: completed)
            }
        }
        .onReceive(Timer.publish(every: 5, on: .main, in: .common).autoconnect()) { _ in
            guard !backups.isRestoring, !backups.requiresRecovery else { return }
            guard let episode = podcastPlayer.episode else {
                lastPodcastProgressEpisodeID = ""
                lastPodcastProgressSeconds = 0
                return
            }
            podcastPlayer.updatePosition()
            guard podcastPlayer.duration > 0 else { return }
            if episode.id != lastPodcastProgressEpisodeID ||
               abs(podcastPlayer.seconds - lastPodcastProgressSeconds) >= 10 {
                podcastLibrary.remember(episode, seconds: podcastPlayer.seconds,
                                        duration: podcastPlayer.duration)
                lastPodcastProgressEpisodeID = episode.id
                lastPodcastProgressSeconds = podcastPlayer.seconds
            }
        }
    }
}

private struct NativePendingSectionScreen: View {
    let title: String

    var body: some View {
        ContentUnavailableView(
            "Sección en preparación",
            systemImage: "square.stack",
            description: Text("La versión nativa de esta sección todavía no está terminada.")
        )
        .tifloScreenSurface()
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Maps stable values to the common selector without rewriting a selection
/// when options refresh or the preferred presentation changes.
struct NativeValueChoiceMenu<Value: Equatable>: View {
    let title: String
    let values: [Value]
    let labels: [String]
    @Binding var selection: Value

    var body: some View {
        let missing = !values.contains(selection)
        let offset = missing ? 1 : 0
        NativeChoiceMenu(title: title, choices: (missing ? ["—"] : []) + labels,
            selectedIndex: Binding(
                get: { (values.firstIndex(of: selection) ?? -1) + offset },
                set: { index in
                    let target = index - offset
                    guard values.indices.contains(target) else { return }
                    selection = values[target]
                }))
            .disabled(values.isEmpty || labels.count != values.count)
    }
}

/// A native menu that applies the chosen value as soon as it closes.
struct NativeChoiceMenu: View {
    let title: String
    let choices: [String]
    @Binding var selectedIndex: Int
    @State private var showChoices = false
    @AppStorage("native-menu-adjustable-v1") private var adjustable = false

    private var validIndex: Int { min(max(0, selectedIndex), max(choices.count - 1, 0)) }
    private var currentValue: String { choices.indices.contains(validIndex) ? choices[validIndex] : "" }

    var body: some View {
        Group {
            if adjustable {
                adjustableLabel
            } else if choices.count > NativeAccessibleChoicePages.pageSize {
                Button { showChoices = true } label: { choiceLabel }
                    .buttonStyle(.plain)
            } else {
                Menu {
                    ForEach(choices.indices, id: \.self) { index in
                        Button {
                            if index != selectedIndex { selectedIndex = index }
                        } label: {
                            if index == validIndex {
                                Label(LocalizedStringKey(choices[index]), systemImage: "checkmark")
                            } else {
                                Text(LocalizedStringKey(choices[index]))
                            }
                        }
                        .accessibilityAddTraits(index == validIndex ? .isSelected : [])
                    }
                } label: { choiceLabel }
                .menuOrder(.fixed)
            }
        }
        .disabled(choices.isEmpty)
        .accessibilityLabel(Text(LocalizedStringKey(title)))
        .accessibilityValue(Text(LocalizedStringKey(currentValue)))
        .sheet(isPresented: $showChoices) {
            NavigationStack {
                NativeAccessibleChoicePages(title: title, choices: choices, selectedIndex: $selectedIndex)
            }
        }
    }

    private func adjust(_ direction: Int) {
        guard !choices.isEmpty else { return }
        let target = min(max(0, validIndex + direction), choices.count - 1)
        if target != validIndex { selectedIndex = target }
    }

    private var adjustableLabel: some View {
        VStack(alignment: .leading, spacing: 6) {
            choiceLabel
            HStack {
                Button { adjust(-1) } label: { Text(nativeMenuStyleText(3)) }
                    .buttonStyle(.bordered)
                    .disabled(validIndex == 0)
                Spacer()
                Button { adjust(1) } label: { Text(nativeMenuStyleText(4)) }
                    .buttonStyle(.bordered)
                    .disabled(validIndex + 1 >= choices.count)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(LocalizedStringKey(title)))
        .accessibilityValue(Text(LocalizedStringKey(currentValue)))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: adjust(1)
            case .decrement: adjust(-1)
            @unknown default: break
            }
        }
        .accessibilityAction(named: Text(nativeMenuStyleText(3))) { adjust(-1) }
        .accessibilityAction(named: Text(nativeMenuStyleText(4))) { adjust(1) }
    }

    private var choiceLabel: some View {
            HStack(alignment: .center, spacing: 12) {
                RoundedRectangle(cornerRadius: 3)
                    .fill(TifloVisual.actionTint)
                    .frame(width: 4, height: 46)
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 7) {
                    Text(LocalizedStringKey(title))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(TifloVisual.actionTint)
                    Text(LocalizedStringKey(currentValue))
                        .font(.body.weight(.semibold))
                        .foregroundStyle(TifloVisual.primaryText)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(
                            RoundedRectangle(cornerRadius: 8)
                                .fill(TifloVisual.surface)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 8)
                                .strokeBorder(TifloVisual.border, lineWidth: 1)
                        )
                }
                Spacer(minLength: 4)
                Image(systemName: "chevron.down")
                    .font(.title3)
                    .foregroundStyle(TifloVisual.actionTint)
                    .accessibilityHidden(true)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, minHeight: 68, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: TifloVisual.controlCornerRadius)
                    .fill(TifloVisual.selectorSurface)
            )
            .overlay(
                RoundedRectangle(cornerRadius: TifloVisual.controlCornerRadius)
                    .strokeBorder(TifloVisual.selectorBorder, lineWidth: 1.5)
            )
            .contentShape(RoundedRectangle(cornerRadius: TifloVisual.controlCornerRadius))
    }
}

/// A bounded, non-lazy page of ordinary accessible buttons replaces the
/// system's long context menu, which can lose later items to VoiceOver.
struct NativeAccessibleChoicePages: View {
    static let pageSize = 12
    let title: String
    let choices: [String]
    @Binding var selectedIndex: Int
    @Environment(\.dismiss) private var dismiss
    @State private var page = 0
    @AccessibilityFocusState private var pageFocused: Bool
    @AppStorage(NativeAppLanguage.storageKey) private var languageIndex = 0

    private var pageCount: Int { max(1, (choices.count + Self.pageSize - 1) / Self.pageSize) }
    private var currentPage: Int { min(max(0, page), pageCount - 1) }
    private var first: Int { min(choices.count, currentPage * Self.pageSize) }
    private var last: Int { min(choices.count, first + Self.pageSize) }
    private func copy(_ index: Int) -> String {
        let language = NativeAppLanguage.code(for: languageIndex)
        let column = ["es","en","fr","de","it","pt"].firstIndex(of: language) ?? 0
        return [
            ["Página anterior","Previous page","Page précédente","Vorherige Seite","Pagina precedente","Página anterior"],
            ["Página siguiente","Next page","Page suivante","Nächste Seite","Pagina successiva","Página seguinte"],
            ["Página %d de %d","Page %d of %d","Page %d sur %d","Seite %d von %d","Pagina %d di %d","Página %d de %d"]
        ][index][column]
    }
    private func changePage(_ direction: Int) {
        page = min(max(0, currentPage + direction), pageCount - 1)
        pageFocused = true
    }
    private var pageControls: some View {
        HStack {
            Button(copy(0)) { changePage(-1) }.disabled(currentPage == 0)
            Spacer()
            Button(copy(1)) { changePage(1) }.disabled(currentPage + 1 >= pageCount)
        }
    }
    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(String(format: copy(2), currentPage + 1, pageCount))
                        .accessibilityAddTraits(.isHeader)
                        .accessibilityFocused($pageFocused)
                        .id("choice-page-heading")
                    pageControls
                    ForEach(first..<last, id: \.self) { index in
                        Button {
                            guard choices.indices.contains(index) else { return }
                            selectedIndex = index
                            dismiss()
                        } label: {
                            HStack {
                                Text(LocalizedStringKey(choices[index]))
                                Spacer()
                                if selectedIndex == index {
                                    Image(systemName: "checkmark").accessibilityHidden(true)
                                }
                            }.frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        }
                        .accessibilityAddTraits(selectedIndex == index ? .isSelected : [])
                    }
                    pageControls
                }
                .padding()
            }
            .onChange(of: currentPage) { _,_ in
                proxy.scrollTo("choice-page-heading", anchor: .top)
                pageFocused = true
            }
        }
        .navigationTitle(LocalizedStringKey(title))
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cerrar") { dismiss() } }
        }
        .onAppear {
            page = min(max(0, selectedIndex / Self.pageSize), pageCount - 1)
            pageFocused = true
        }
    }
}

/// A folder is derived from the relative path of published documents, not
/// from its name or title. Direct documents and folders remain separate.
private struct NativeResourceFolderRows<Row: View>: View {
    let items: [NativeCatalogItem]
    let path: [String]
    let row: (NativeCatalogItem) -> Row

    private var directItems: [NativeCatalogItem] {
        items.filter { $0.resourceFolderPath == path }
    }

    private var childFolders: [String] {
        Set(items.compactMap { item -> String? in
            let components = item.resourceFolderPath
            guard components.count > path.count,
                  Array(components.prefix(path.count)) == path else { return nil }
            return components[path.count]
        }).sorted { $0.localizedStandardCompare($1) == .orderedAscending }
    }

    var body: some View {
        ForEach(childFolders, id: \.self) { folder in
            NavigationLink {
                NativeResourceFolderScreen(items: items, path: path + [folder], row: row)
            } label: {
                Label(folder, systemImage: "folder")
            }
        }
        ForEach(directItems) { item in
            row(item)
        }
    }
}

private struct NativeResourceFolderScreen<Row: View>: View {
    let items: [NativeCatalogItem]
    let path: [String]
    let row: (NativeCatalogItem) -> Row
    @State private var query = ""

    private var descendants: [NativeCatalogItem] {
        items.filter { Array($0.resourceFolderPath.prefix(path.count)) == path }
    }

    var body: some View {
        List {
            if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                NativeResourceFolderRows(items: descendants, path: path, row: row)
            } else {
                ForEach(descendants.filter { $0.matchesResourceQuery(query) }) { item in
                    row(item)
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle(path.last ?? "")
        .searchable(text: $query, prompt: "Buscar recursos")
    }
}

struct NativeResourcesScreen: View {
    @EnvironmentObject private var catalog: NativeCatalogStore
    @EnvironmentObject private var library: NativeReaderLibrary
    @EnvironmentObject private var resourceService: NativeResourceService
    @EnvironmentObject private var favorites: NativeFavoritesStore
    @EnvironmentObject private var readingActivity: NativeReadingActivity
    @AppStorage("native-ios-language") private var languageIndex = 0
    @State private var chosenCategory: String?
    @State private var languageFilterIndex = 0
    @State private var resourceQuery = ""
    @State private var resourceToOpen: NativeCatalogItem?
    @State private var presentingResource = false
    @State private var actionStatus: String?
    @State private var offlineTask: Task<Void, Never>?
    @State private var offlineProgress: String?

    private var spanishResources: [NativeCatalogItem] {
        catalog.resources.filter { item in
            switch languageFilterIndex {
            case 1: return true
            case 2: return item.lang == "es"
            case 3: return item.lang == "en"
            case 4: return item.lang == "pt"
            case 5: return item.lang == "fr"
            case 6: return item.lang == "it"
            case 7: return item.lang == "de"
            default: return languageIndex > 1 || item.lang == NativeAppLanguage.code(for: languageIndex)
            }
        }
    }

    private var categories: [String] {
        Array(Set(spanishResources.compactMap(\.category))).sorted {
            $0.localizedStandardCompare($1) == .orderedAscending
        }
    }

    private var categoryChoices: [String] {
        ["Selecciona un apartado"] + categories
    }

    // Píldoras use dates for 2024/2025 and edition numbers for 2026.
    private var isPillsCategory: Bool {
        chosenCategory == "Píldoras" || chosenCategory == "Pills"
    }

    private func metadataYear(for item: NativeCatalogItem) -> Int? {
        for value in [item.id, item.openUrl ?? "", item.url ?? "",
                      item.publishedAt ?? ""] {
            let parts = value.components(separatedBy: CharacterSet.decimalDigits.inverted)
            for part in parts where part.count == 4 {
                if let year = Int(part), (2000...2100).contains(year) { return year }
            }
        }
        return nil
    }

    private func pillEditionNumber(_ item: NativeCatalogItem) -> Int? {
        let parts = item.title.components(
            separatedBy: CharacterSet.decimalDigits.inverted).filter { !$0.isEmpty }
        guard let value = parts.last, value.count <= 3 else { return nil }
        return Int(value)
    }

    private func pillsYear(for item: NativeCatalogItem) -> Int? {
        if let year = metadataYear(for: item) { return year }
        // A few legacy translated records have opaque IDs. Infer the year
        // only from an unambiguous dated counterpart of the same edition.
        guard let edition = pillEditionNumber(item) else { return nil }
        let candidates = Set(catalog.resources.filter {
            ($0.category == "Píldoras" || $0.category == "Pills") &&
                pillEditionNumber($0) == edition
        }.compactMap { metadataYear(for: $0) })
        return candidates.count == 1 ? candidates.first : nil
    }

    private var pillsYears: [Int] {
        Array(Set(filtered.compactMap { pillsYear(for: $0) })).sorted(by: >)
    }

    private func pillsOrder(_ item: NativeCatalogItem, year: Int) -> Int {
        let fields = item.id.split(separator: "-").map(String.init)
        if let index = fields.firstIndex(of: String(year)),
           index + 2 < fields.count,
           let month = Int(fields[index + 1]),
           let day = Int(fields[index + 2]),
           (1...12).contains(month), (1...31).contains(day) {
            return month * 100 + day
        }
        return pillEditionNumber(item) ?? 0
    }

    private func pillsForYear(_ year: Int) -> [NativeCatalogItem] {
        filtered.filter { pillsYear(for: $0) == year }
            .sorted {
                let first = pillsOrder($0, year: year)
                let second = pillsOrder($1, year: year)
                return first == second
                    ? $0.title.localizedStandardCompare($1.title) == .orderedAscending
                    : first > second
            }
    }

    private var pillsWithoutYear: [NativeCatalogItem] {
        filtered.filter { pillsYear(for: $0) == nil }
    }

    // Preserve the native adjustable selector and its currently chosen category.
    private var categorySelection: Binding<Int> {
        Binding(
            get: {
                guard let chosenCategory else { return 0 }
                return categoryChoices.firstIndex(of: chosenCategory) ?? 0
            },
            set: { index in
                chosenCategory = index > 0 && categoryChoices.indices.contains(index)
                    ? categoryChoices[index]
                    : nil
            }
        )
    }

    private var isSearchingResources: Bool {
        !resourceQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var filtered: [NativeCatalogItem] {
        guard isSearchingResources || (chosenCategory != nil && categories.contains(chosenCategory!))
        else { return [] }
        return spanishResources.filter { item in
            if isSearchingResources {
                // A query searches all categories in the selected language(s).
                return item.matchesResourceQuery(resourceQuery)
            }
            return item.category == chosenCategory
        }
        .sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
    }

    private func updateResources() {
        Task {
            await catalog.refresh()
            announce(catalog.updateMessage ?? MusicLocalized.message("La actualización está en curso."))
        }
    }

    private func announce(_ message: String) {
        actionStatus = message
        UIAccessibility.post(notification: .announcement, argument: message)
    }

    private func read(_ item: NativeCatalogItem) {
        resourceToOpen = item
        presentingResource = true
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


    private func saveOffline(_ items: [NativeCatalogItem]) {
        guard offlineTask == nil, !items.isEmpty else { return }
        let targets = items
        offlineTask = Task { @MainActor in
            defer { offlineTask = nil; offlineProgress = nil }
            var completed = 0
            var failed = 0
            for (index, item) in targets.enumerated() {
                if Task.isCancelled { break }
                offlineProgress = "\(index + 1)/\(targets.count)"
                do {
                    try await resourceService.saveOffline(item)
                    completed += 1
                } catch {
                    if Task.isCancelled { break }
                    failed += 1
                }
            }
            announce(MusicLocalized.format("Copias sin conexión: %d guardadas, %d fallidas.", completed, failed))
        }
    }

    @ViewBuilder
    private func resourceRow(_ item: NativeCatalogItem) -> some View {
        NavigationLink {
            NativeRemoteResourceScreen(item: item)
        } label: {
            VStack(alignment: .leading, spacing: 4) {
                Text(item.title).font(.body)
                if !item.resourceLocation.isEmpty {
                    Text(item.resourceLocation).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .accessibilityLabel(item.title)
        .accessibilityValue(Text(item.resourceLocation + (resourceService.isAvailableOffline(item)
            ? ". " + MusicLocalized.message("Disponible sin conexión") : "")))
        .accessibilityAction(named: Text("Guardar sin conexión")) { saveOffline([item]) }
        .accessibilityAction(named: Text("Leer")) { read(item) }
        .accessibilityAction(named: Text("Guardar")) { save(item) }
        .accessibilityAction(named: Text("Descargar")) { download(item) }
        .accessibilityAction(named: Text(readingActivity.isSaved(.resource, item: item)
            ? "Quitar de Leer después" : "Guardar para leer después")) {
            let saved = readingActivity.toggleReadLater(.resource, item: item)
            announce(MusicLocalized.message(saved ? "Recurso guardado para leer después." :
                "Recurso retirado de Leer después."))
        }
        .accessibilityAction(named: Text("Compartir")) {
            announce(MusicLocalized.message("Preparando exportación…"))
            Task {
                do { try await resourceService.shareDocument(item) }
                catch { announce(MusicLocalized.format("No se pudo compartir: %@", error.localizedDescription)) }
            }
        }
        .accessibilityAction(named: Text(favorites.contains(.resource, item: item)
            ? "Quitar de favoritos" : "Añadir a favoritos")) {
            let added = favorites.toggle(.resource, item: item)
            announce(MusicLocalized.message(added ? "Añadido a Favoritos" : "Eliminado de Favoritos"))
        }
    }

    var body: some View {
        List {
            Section("Mis lecturas") {
                NavigationLink("Leer después e historial") {
                    NativeReadingActivityScreen(kind: .resource)
                }
            }
            Section("Contenido de Recursos") {
                if let offlineProgress {
                    ProgressView("Guardar sin conexión")
                    Text(offlineProgress).accessibilityAddTraits(.updatesFrequently)
                    Button("Cancelar") { offlineTask?.cancel() }
                }
                Button("Actualizar recursos") { updateResources() }
                    .disabled(catalog.loading)
                if catalog.loading {
                    ProgressView("Actualizando recursos")
                }
                if let lastUpdated = catalog.lastUpdated {
                    Text(MusicLocalized.format("Última actualización correcta: %@", lastUpdated.formatted(.dateTime.year().month(.abbreviated).day().hour().minute().locale(Locale(identifier: NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)))))))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                } else {
                    Text("Todavía no se ha confirmado una actualización correcta.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                if let error = catalog.error {
                    Text(error).font(.footnote).foregroundStyle(.secondary)
                }
                if let status = catalog.updateMessage, catalog.error == nil {
                    Text(status).font(.footnote).foregroundStyle(.secondary)
                }
            }
            Section("Filtrar recursos") {
                NativeChoiceMenu(
                    title: "Idioma de los recursos",
                    choices: ["Idioma de la aplicación", "Todos los idiomas", "Español", "Inglés",
                                  "Português", "Français", "Italiano", "Deutsch"],
                    selectedIndex: $languageFilterIndex
                )
                NativeChoiceMenu(
                    title: "Categoría",
                    choices: categoryChoices,
                    selectedIndex: categorySelection
                )
            }

            if (chosenCategory != nil && categories.contains(chosenCategory!)) ||
               !resourceQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Section(isSearchingResources ? "Resultados de búsqueda" : (chosenCategory ?? "Resultados de búsqueda")) {
                    if filtered.isEmpty {
                        Text(MusicLocalized.message(isSearchingResources ? "No hay resultados." : "No hay recursos en la categoría elegida."))
                    }

                    if !isSearchingResources && chosenCategory != nil && !filtered.isEmpty {
                        Button(MusicLocalized.format("Guardar %d recursos sin conexión", filtered.count)) {
                            saveOffline(filtered)
                        }
                        .disabled(offlineTask != nil)
                    }
                    if isPillsCategory && !isSearchingResources {
                        ForEach(pillsYears, id: \.self) { year in
                            NavigationLink(String(year)) {
                                List {
                                    ForEach(pillsForYear(year)) { item in
                                        resourceRow(item)
                                    }
                                }
                                .tifloScreenSurface()
                                .navigationTitle(chosenCategory == "Pills"
                                    ? "Pills \(year)" : "Píldoras \(year)")
                            }
                        }
                        // Keep undated legacy entries reachable.
                        ForEach(pillsWithoutYear) { item in
                            resourceRow(item)
                        }
                    } else if isSearchingResources {
                        ForEach(filtered) { item in
                            resourceRow(item)
                        }
                    } else {
                        NativeResourceFolderRows(items: filtered, path: [], row: resourceRow)
                    }
                }
            }
            if let actionStatus {
                Section {
                    Text(actionStatus)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Recursos")
        .searchable(text: $resourceQuery, prompt: "Buscar recursos")
        .onChange(of: languageFilterIndex) { _, _ in chosenCategory = nil }
        .navigationDestination(isPresented: $presentingResource) {
            if let resourceToOpen {
                NativeRemoteResourceScreen(item: resourceToOpen)
            }
        }
    }
}

struct NativeVideosScreen: View {
    @AppStorage("native-ios-language") private var languageIndex = 0

    private var accountHistoryLabel: String {
        switch NativeAppLanguage.code(for: languageIndex) {
        case "en": return "YouTube account history"
        case "fr": return "Historique du compte YouTube"
        case "de": return "Verlauf des YouTube-Kontos"
        case "it": return "Cronologia dell’account YouTube"
        case "pt": return "Histórico da conta YouTube"
        default: return "Historial de la cuenta de YouTube"
        }
    }

    var body: some View {
        List {
            Section("Explorar vídeos") {
                NavigationLink("Buscar en YouTube") {
                    NativeYouTubeSearchScreen()
                }
                NavigationLink("Vídeos del canal TifloAcosta") {
                    NativeTifloAcostaChannelVideosScreen()
                }
            }
            Section("Mis canales") {
                NavigationLink("Mis suscripciones de YouTube") {
                    NativeYouTubeSubscriptionsScreen()
                }
                NavigationLink("Canales seguidos sin cuenta Google") {
                    NativeYouTubeLocalChannelsScreen()
                }
                NavigationLink("Novedades de mis canales") {
                    NativeYouTubeFollowedUpdatesScreen(useYouTubeSubscriptions: false)
                }
            }
            Section("Mi actividad") {
                NavigationLink(nativeAccountCollectionCopy(0)) { NativeYouTubeAccountCollectionsScreen() }
                if let url = URL(string: "https://www.youtube.com/feed/history") {
                    Link(accountHistoryLabel, destination: url)
                }
                NavigationLink("Continuar viendo") {
                    NativeYouTubePersonalVideosScreen(showWatchLater: false)
                }
                NavigationLink("Ver después") {
                    NativeYouTubePersonalVideosScreen(showWatchLater: true)
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Vídeos")
    }
}

/// La búsqueda y sus resultados se recorren solamente al activar Buscar en YouTube.
private struct NativeYouTubeSearchScreen: View {
    @Environment(\.openURL) private var openURL
    @StateObject private var youtubeSearch = NativeYouTubeSearchStore()
    @ObservedObject private var personalVideos = NativeYouTubePersonalLibrary.shared
    @State private var searchText = ""
    @State private var filterIndex = 0
    @State private var selectedVideo: NativeYouTubeVideo?
    @State private var commentingOnVideo: NativeYouTubeVideo?

    private let searchFilters = [
        "Todos", "Vídeos", "Canales", "Listas de reproducción",
        "Vídeos cortos, menos de cuatro minutos", "En directo", "Con subtítulos", "Próximos directos"
    ]
    private let filterValues = ["all", "video", "channel", "playlist", "short", "live", "captions", "upcoming"]

    private func search(loadMore: Bool = false) {
        let available = filterValues + youtubeSearch.categories.map { "category:\($0.id):\(youtubeSearch.categoriesRegion)" }
        guard available.indices.contains(filterIndex) else { return }
        let filter = available[filterIndex]
        Task { await youtubeSearch.search(searchText, filter: filter, loadMore: loadMore) }
    }

    var body: some View {
        List {
            Section("YouTube accesible") {
                // La indicación del campo aparece una sola vez en VoiceOver.
                TextField("Buscar en todo YouTube", text: $searchText)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .accessibilityIdentifier("tiflo.youtube.search.field")
                    .onSubmit { search() }
                NativeChoiceMenu(
                    title: "Tipo de resultados",
                    choices: searchFilters + youtubeSearch.categories.map { MusicLocalized.message("Categoría") + ": " + $0.title },
                    selectedIndex: $filterIndex
                )
                .disabled(youtubeSearch.isLoading || youtubeSearch.categoriesLoading)
                if youtubeSearch.categories.isEmpty {
                    Button("Consultar categorías de YouTube") { Task { await youtubeSearch.loadCategories() } }
                        .disabled(youtubeSearch.isLoading || youtubeSearch.categoriesLoading)
                }
                if youtubeSearch.categoriesLoading { ProgressView("Buscando en YouTube") }
                if let message = youtubeSearch.categoriesMessage { Text(message).accessibilityAddTraits(.updatesFrequently) }
                Button("Buscar en YouTube") { search() }
                    .disabled(youtubeSearch.isLoading)
                if youtubeSearch.isLoading {
                    ProgressView("Buscando en YouTube")
                }
                if let message = youtubeSearch.message {
                    Text(message)
                        .font(.subheadline)
                        .foregroundStyle(TifloVisual.secondaryText)
                        .accessibilityAddTraits(.updatesFrequently)
                }
                if youtubeSearch.searchFailed {
                    Button("Reintentar búsqueda") {
                        // Preserve results already loaded if only the next
                        // page failed; do not make VoiceOver start over.
                        let retryMore = !youtubeSearch.nextPageToken.isEmpty &&
                            (!youtubeSearch.videos.isEmpty ||
                             !youtubeSearch.channels.isEmpty ||
                             !youtubeSearch.playlists.isEmpty)
                        search(loadMore: retryMore)
                    }
                        .disabled(youtubeSearch.isLoading)
                    Button("Buscar directamente en YouTube") {
                        let term = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard term.count >= 2 else { return }
                        var target = URLComponents(string: "https://www.youtube.com/results")!
                        target.queryItems = [URLQueryItem(name: "search_query", value: term)]
                        if let url = target.url { openURL(url) }
                    }
                    .disabled(searchText.trimmingCharacters(in: .whitespacesAndNewlines).count < 2)
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            if youtubeSearch.hasSearched {
                Section("Resultados de YouTube") {
                    ForEach(youtubeSearch.channels) { channel in
                        NavigationLink {
                            NativeYouTubeChannelVideosScreen(channel: channel)
                        } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(channel.title).font(.headline)
                                Text("Canal de YouTube")
                                    .font(.subheadline)
                                    .foregroundStyle(TifloVisual.secondaryText)
                            }
                        }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(MusicLocalized.format("%@. Canal de YouTube", channel.title))
                        .accessibilityAction(named: Text("Compartir canal")) {
                            NativeShare.present(url: channel.url)
                        }
                        .accessibilityAction(named: Text(personalVideos.isFollowing(channel.id)
                            ? MusicLocalized.message("Dejar de seguir canal") : MusicLocalized.message("Seguir canal sin cuenta Google"))) {
                            personalVideos.toggleFollowed(channel)
                        }
                    }
                    ForEach(youtubeSearch.playlists) { playlist in
                        NavigationLink {
                            NativeYouTubePlaylistScreen(playlist: playlist)
                        } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(playlist.title).font(.headline)
                                Text("Lista de reproducción de YouTube")
                                    .font(.subheadline)
                                    .foregroundStyle(TifloVisual.secondaryText)
                                Text(playlist.channelTitle)
                                    .font(.footnote)
                            }
                        }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(MusicLocalized.format(
                            "%@. Lista de reproducción de YouTube. Canal: %@",
                            playlist.title, playlist.channelTitle))
                        .accessibilityAction(named: Text("Compartir lista")) {
                            NativeShare.present(url: playlist.url)
                        }
                    }
                    ForEach(youtubeSearch.videos) { video in
                        NativeYouTubeVideoRow(
                            video: video, onPlay: { selectedVideo = $0 },
                            onComment: { commentingOnVideo = $0 }
                        )
                    }
                    if !youtubeSearch.nextPageToken.isEmpty {
                        Button("Mostrar diez resultados más") { search(loadMore: true) }
                            .disabled(youtubeSearch.isLoading)
                    }
                }
                .listRowBackground(TifloVisual.surfaceRaised)
            }

        }
        .tifloScreenSurface()
        .navigationTitle("Buscar en YouTube")
        .sheet(item: $selectedVideo) { video in
            NavigationStack { NativeYouTubePlayerScreen(video: video, playlist: youtubeSearch.videos) }
        }
        .sheet(item: $commentingOnVideo) { video in
            NavigationStack { NativeYouTubeCommentScreen(video: video) }
        }
    }
}

/// Los vídeos del canal editorial mantienen ordenación y carga de diez en diez.
private struct NativeTifloAcostaChannelVideosScreen: View {
    @EnvironmentObject private var catalog: NativeCatalogStore
    @EnvironmentObject private var favorites: NativeFavoritesStore
    @State private var sortIndex = 0
    @State private var visibleCount = 10
    @State private var selectedVideo: NativeYouTubeVideo?
    @State private var commentingOnVideo: NativeYouTubeVideo?

    private var ordered: [NativeCatalogItem] {
        sortIndex == 0 ? catalog.videos : Array(catalog.videos.reversed())
    }

    var body: some View {
        List {
            Section {
                NativeChoiceMenu(
                    title: "Orden",
                    choices: ["Más recientes primero", "Más antiguos primero"],
                    selectedIndex: $sortIndex
                )
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            Section("Vídeos del canal TifloAcosta") {
                if ordered.isEmpty {
                    Text("No hay vídeos del canal disponibles.")
                        .foregroundStyle(TifloVisual.secondaryText)
                }
                ForEach(Array(ordered.prefix(visibleCount))) { item in
                    if let video = NativeYouTubeVideo(catalog: item) {
                        NativeYouTubeVideoRow(
                            video: video, onPlay: { selectedVideo = $0 },
                            onComment: { commentingOnVideo = $0 }
                        )
                        .accessibilityAction(named: Text(favorites.contains(.video, item: item)
                            ? "Quitar de favoritos" : "Añadir a favoritos")) {
                            _ = favorites.toggle(.video, item: item)
                        }
                    } else {
                        Text(item.title)
                            .foregroundStyle(TifloVisual.secondaryText)
                    }
                }
                if visibleCount < ordered.count {
                    Button("Mostrar diez más") { visibleCount += 10 }
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)
        }
        .tifloScreenSurface()
        .navigationTitle("Vídeos de TifloAcosta")
        .sheet(item: $selectedVideo) { video in
            NavigationStack {
                NativeYouTubePlayerScreen(video: video,
                    playlist: Array(ordered.prefix(visibleCount)).compactMap(NativeYouTubeVideo.init(catalog:)))
            }
        }
        .sheet(item: $commentingOnVideo) { video in
            NavigationStack { NativeYouTubeCommentScreen(video: video) }
        }
        .onChange(of: sortIndex) { _, _ in visibleCount = 10 }
    }
}

/// Los contenidos personales se consultan por separado, con controles de VoiceOver.
private struct NativeYouTubePersonalVideosScreen: View {
    let showWatchLater: Bool
    @EnvironmentObject private var account: NativeYouTubeAccountStore
    @AppStorage("native-ios-language") private var languageIndex = 0
    @State private var confirmClear = false
    @State private var confirmDisable = false
    private func tr(_ key: Int) -> String { NativeYouTubePrivacyCopy.text(key, language: NativeAppLanguage.code(for: languageIndex)) }
    @ObservedObject private var personalVideos = NativeYouTubePersonalLibrary.shared
    @State private var selectedVideo: NativeYouTubeVideo?
    @State private var commentingOnVideo: NativeYouTubeVideo?

    var body: some View {
        List {
            if showWatchLater {
            Section("Ver después") {
                Text(tr(9))
                if !personalVideos.watchLater.isEmpty { Button(tr(6), role: .destructive) { confirmClear = true } }
                if personalVideos.watchLater.isEmpty {
                    Text("No has guardado vídeos para ver después.")
                }
                ForEach(personalVideos.watchLater) { saved in
                    if !NativeYouTubePersonalLibrary.metadataCurrent(saved.metadataFetchedAt) {
                        Button("Actualizar datos de YouTube") { Task { await personalVideos.refreshVideo(saved.id) } }
                            .disabled(personalVideos.metadataBusy)
                            .accessibilityHint(saved.title)
                    }
                    if let video = NativeYouTubeVideo(saved: saved) {
                        NativeYouTubeVideoRow(
                            video: video, onPlay: { selectedVideo = $0 },
                            onComment: { commentingOnVideo = $0 }
                        )
                    }
                }
            }

            } else {
            Section("Continuar viendo") {
                Text(tr(2))
                if account.authenticated { Text(tr(3)) }
                else if !personalVideos.progressRecording {
                    Button(tr(0)) { personalVideos.setProgressRecording(true) }
                }
                if personalVideos.progressRecording { Button(tr(1), role: .destructive) { confirmDisable = true } }
                if personalVideos.videos.contains(where: { $0.resumeSeconds > 0 }) {
                    if !personalVideos.progressRecording { Text(tr(10)) }
                    Button(tr(4), role: .destructive) { confirmClear = true }
                }
                if personalVideos.progressRecording && !account.authenticated {
                if personalVideos.continueWatching.isEmpty {
                    Text("No hay vídeos con una reproducción pendiente.")
                }
                ForEach(personalVideos.continueWatching) { saved in
                    if !NativeYouTubePersonalLibrary.metadataCurrent(saved.metadataFetchedAt) {
                        Button("Actualizar datos de YouTube") { Task { await personalVideos.refreshVideo(saved.id) } }
                            .disabled(personalVideos.metadataBusy)
                            .accessibilityHint(saved.title)
                    }
                    if let video = NativeYouTubeVideo(saved: saved) {
                        NativeYouTubeVideoRow(
                            video: video, onPlay: { selectedVideo = $0 },
                            onComment: { commentingOnVideo = $0 }
                        )
                        .accessibilityHint(MusicLocalized.format("Retoma el vídeo desde %@.", NativeYouTubeTime.spoken(saved.resumeSeconds)))
                        .accessibilityAction(named: Text(tr(5))) { personalVideos.clearProgress(saved.id) }
                        Button(tr(5) + ": " + saved.title, role: .destructive) { personalVideos.clearProgress(saved.id) }
                    }
                }
                }
            }

            }
        }
        .safeAreaInset(edge: .bottom) {
            if !personalVideos.metadataMessage.isEmpty { Text(personalVideos.metadataMessage).accessibilityAddTraits(.updatesFrequently) }
        }
        .onAppear { personalVideos.pruneProgress() }
        .confirmationDialog(tr(7), isPresented: $confirmClear, titleVisibility: .visible) {
            Button(showWatchLater ? tr(6) : tr(4), role: .destructive) {
                if showWatchLater { personalVideos.clearWatchLater() } else { personalVideos.clearAllProgress() }
            }
            Button(tr(8), role: .cancel) {}
        }
        .confirmationDialog(tr(1), isPresented: $confirmDisable, titleVisibility: .visible) {
            Button(tr(1), role: .destructive) { personalVideos.setProgressRecording(false) }
            Button(tr(8), role: .cancel) {}
        }
        .tifloScreenSurface()
        .navigationTitle(MusicLocalized.message(showWatchLater ? "Ver después" : "Continuar viendo"))
        .sheet(item: $selectedVideo) { video in
            NavigationStack { NativeYouTubePlayerScreen(video: video) }
        }
        .sheet(item: $commentingOnVideo) { video in
            NavigationStack { NativeYouTubeCommentScreen(video: video) }
        }
    }
}

private struct NativeYouTubeLocalChannelsScreen: View {
    @AppStorage("native-ios-language") private var languageIndex = 0
    @State private var confirmClear = false
    private func tr(_ key: Int) -> String { NativeYouTubePrivacyCopy.text(key, language: NativeAppLanguage.code(for: languageIndex)) }
    @ObservedObject private var personalVideos = NativeYouTubePersonalLibrary.shared

    var body: some View {
        List {
            Section("Canales seguidos sin cuenta Google") {
                Text(tr(9))
                if !personalVideos.followedChannels.isEmpty { Button(tr(6), role: .destructive) { confirmClear = true } }
                if personalVideos.followedChannels.isEmpty {
                    Text("No hay canales seguidos. Busca un canal y elige Seguir canal en sus acciones.")
                }
                ForEach(personalVideos.followedChannels) { saved in
                    if !NativeYouTubePersonalLibrary.metadataCurrent(saved.metadataFetchedAt) {
                        Button("Actualizar datos de YouTube") { Task { await personalVideos.refreshChannel(saved.id) } }
                            .disabled(personalVideos.metadataBusy)
                            .accessibilityHint(saved.title)
                    }
                    if let channel = NativeYouTubeChannel(saved: saved) {
                        NavigationLink(channel.title) {
                            NativeYouTubeChannelVideosScreen(channel: channel)
                        }
                        .accessibilityAction(named: Text("Dejar de seguir canal")) {
                            personalVideos.toggleFollowed(channel)
                        }
                    }
                }
            }

        }
        .tifloScreenSurface()
        .navigationTitle("Canales seguidos")
        .onAppear { personalVideos.pruneMetadata() }
        .safeAreaInset(edge: .bottom) {
            if !personalVideos.metadataMessage.isEmpty { Text(personalVideos.metadataMessage).accessibilityAddTraits(.updatesFrequently) }
        }
        .confirmationDialog(tr(7), isPresented: $confirmClear, titleVisibility: .visible) {
            Button(tr(6), role: .destructive) { personalVideos.clearFollowedChannels() }
            Button(tr(8), role: .cancel) {}
        }
    }
}

/// Noticias de canales seguidos sin cuenta Google. Cada canal aporta una página
/// de 10 elementos por cada pulsación de Cargar 10 más, y la lista se ordena
/// conjuntamente por fecha, no agrupada por canal.
/// Persist only public video metadata and the channel membership of this
/// specific local library or authorised session. Never store media or tokens.
@MainActor
enum NativeYouTubeUpdatesCache {
    struct Snapshot: Codable {
        var subscriptionIDs: Set<String> = []
        var subscriptionsCheckedAt: Date?
        var videos: [String: [NativeSavedYouTubeVideo]] = [:]
        var checkedAt: [String: Date] = [:]

        @MainActor mutating func prune() {
            if !NativeYouTubePersonalLibrary.metadataCurrent(subscriptionsCheckedAt) {
                subscriptionIDs = []
                subscriptionsCheckedAt = nil
            }
            videos = videos.mapValues { entries in
                entries.filter {
                    NativeYouTubeVideo.validID($0.id) &&
                    NativeYouTubePersonalLibrary.metadataCurrent($0.metadataFetchedAt)
                }
            }.filter { !$0.value.isEmpty }
            checkedAt = checkedAt.filter { NativeYouTubePersonalLibrary.metadataCurrent($0.value) }
        }

        mutating func retain(_ ids: Set<String>) {
            videos = videos.filter { ids.contains($0.key) }
            checkedAt = checkedAt.filter { ids.contains($0.key) }
        }

        @MainActor mutating func record(_ entries: [NativeYouTubeVideo], channelID: String) {
            var seen = Set<String>()
            let fresh = entries.map {
                NativeSavedYouTubeVideo(id: $0.id, title: $0.title,
                    channelTitle: $0.channelTitle, description: "", publishedAt: $0.publishedAt,
                    durationSeconds: $0.durationSeconds, watchLater: false, resumeSeconds: 0,
                    lastWatchedAt: nil, metadataFetchedAt: $0.metadataFetchedAt ?? Date())
            }
            // Fresh entries replace earlier metadata for the same ID; previously
            // retrieved pages keep their original retention timestamps.
            let combined = (fresh + (videos[channelID] ?? [])).filter {
                seen.insert($0.id).inserted &&
                NativeYouTubePersonalLibrary.metadataCurrent($0.metadataFetchedAt)
            }
            videos[channelID] = Array(combined.prefix(100))
            checkedAt[channelID] = Date()
        }
    }

    private static var directory: URL? {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?
            .appendingPathComponent("TifloYouTubeUpdates", isDirectory: true)
    }
    private static func file(_ scope: String, subscriptionsOnly: Bool) -> URL? {
        directory?.appendingPathComponent(scope + (subscriptionsOnly ? "-subscriptions.json" : "-channels.json"))
    }
    static func load(_ scope: String, subscriptionsOnly: Bool) -> Snapshot {
        guard let url = file(scope, subscriptionsOnly: subscriptionsOnly),
              let data = try? Data(contentsOf: url), data.count <= 20 * 1024 * 1024,
              var snapshot = try? JSONDecoder().decode(Snapshot.self, from: data)
        else { return Snapshot() }
        snapshot.prune()
        return snapshot
    }
    static func save(_ snapshot: Snapshot, scope: String, subscriptionsOnly: Bool) {
        guard let directory, let url = file(scope, subscriptionsOnly: subscriptionsOnly) else { return }
        var copy = snapshot
        copy.prune()
        let retained = Set(copy.checkedAt.sorted { $0.value > $1.value }.prefix(500).map(\.key))
        copy.retain(retained)
        guard let data = try? JSONEncoder().encode(copy), data.count <= 20 * 1024 * 1024 else { return }
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            try data.write(to: url, options: [.atomic, .completeFileProtection])
        } catch { /* The visible feed remains usable when the cache cannot be written. */ }
    }
    static func purgeAccounts(except scope: String? = nil) {
        guard let directory,
              let urls = try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)
        else { return }
        for url in urls where url.lastPathComponent.hasPrefix("account-") {
            if let scope, url.lastPathComponent.hasPrefix(scope + "-") { continue }
            try? FileManager.default.removeItem(at: url)
        }
    }
}

private struct NativeYouTubeFollowedUpdatesScreen: View {
    let useYouTubeSubscriptions: Bool
    @EnvironmentObject private var account: NativeYouTubeAccountStore
    @ObservedObject private var personalVideos = NativeYouTubePersonalLibrary.shared
    @State private var searches: [String: NativeYouTubeSearchStore] = [:]
    @State private var collected: [NativeYouTubeVideo] = []
    @State private var snapshot = NativeYouTubeUpdatesCache.Snapshot()
    @State private var restoredScope: String?
    @State private var previousChannelSignature: String?
    @State private var visibleCount = 10
    @State private var loading = false
    @State private var message: String?
    @State private var channelProgress = ""
    @State private var loadGeneration = 0
    @State private var selectedVideo: NativeYouTubeVideo?
    @State private var commentingOnVideo: NativeYouTubeVideo?

    private var channels: [NativeYouTubeChannel] {
        let local = personalVideos.followedChannels.compactMap(NativeYouTubeChannel.init(saved:))
        let subscriptions = account.updatesCacheScope != "local" ? account.subscriptions : []
        var seen = Set<String>()
        return (useYouTubeSubscriptions ? subscriptions : subscriptions + local)
            .filter { seen.insert($0.id).inserted }
    }

    private var channelSignature: String {
        // Subscription pagination changes the list during loading; it must
        // not cancel the very task that requested those pages.
        let local = useYouTubeSubscriptions ? [] : personalVideos.followedChannels.compactMap(NativeYouTubeChannel.init(saved:)).map(\.id)
        return "\(account.authenticated):\(account.sessionGeneration):\(account.updatesCacheScope):" + local.sorted().joined(separator: ",")
    }

    private var localIDs: Set<String> {
        useYouTubeSubscriptions ? [] : Set(personalVideos.followedChannels.map(\.id))
    }

    private var visibleChannelIDs: Set<String> {
        let subscribed: Set<String> = account.updatesCacheScope != "local" ? snapshot.subscriptionIDs.union(account.subscriptions.map(\.id)) : []
        return localIDs.union(subscribed)
    }

    private var lastCompleteUpdate: Date? {
        let ids = visibleChannelIDs
        guard !ids.isEmpty, ids.allSatisfy({ snapshot.checkedAt[$0] != nil }) else { return nil }
        return ids.compactMap { snapshot.checkedAt[$0] }.min()
    }

    private func persistSnapshot() {
        guard restoredScope == account.updatesCacheScope else { return }
        NativeYouTubeUpdatesCache.save(snapshot, scope: account.updatesCacheScope,
                                       subscriptionsOnly: useYouTubeSubscriptions)
    }

    private var hasMore: Bool {
        channels.contains { searches[$0.id] == nil } ||
            searches.values.contains { !$0.nextPageToken.isEmpty }
    }

    private static func publicationDate(_ text: String?) -> Date? {
        guard let text, !text.isEmpty else { return nil }
        let parser = ISO8601DateFormatter()
        parser.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = parser.date(from: text) { return date }
        parser.formatOptions = [.withInternetDateTime]
        return parser.date(from: text)
    }

    private func gather() {
        var seen = Set<String>()
        let ids = visibleChannelIDs
        let live = searches.filter { ids.contains($0.key) }.values.flatMap(\.videos)
        let saved = snapshot.videos.filter { ids.contains($0.key) }.values.flatMap { $0 }
            .compactMap(NativeYouTubeVideo.init(saved:))
        collected = (live + saved)
            .filter { NativeYouTubePersonalLibrary.metadataCurrent($0.metadataFetchedAt) && seen.insert($0.id).inserted }
            .sorted {
                let left = Self.publicationDate($0.publishedAt) ?? .distantPast
                let right = Self.publicationDate($1.publishedAt) ?? .distantPast
                return left == right
                    ? $0.title.localizedStandardCompare($1.title) == .orderedAscending
                    : left > right
            }
    }

    private func load(loadMore: Bool = false, reloadSubscriptions: Bool = false) async {
        // A newly entered screen or changed session may supersede a cancelled
        // task. Generation checks prevent its late results from replacing ours.
        if loadMore && loading { return }
        loadGeneration += 1
        let generation = loadGeneration
        loading = true
        defer {
            if generation == loadGeneration {
                loading = false
                channelProgress = ""
            }
        }
        if !loadMore {
            // Never retain results across a changed session or followed-channel set.
            if previousChannelSignature != channelSignature {
                searches.removeAll()
                collected.removeAll()
                previousChannelSignature = channelSignature
                restoredScope = account.updatesCacheScope
                snapshot = NativeYouTubeUpdatesCache.load(account.updatesCacheScope,
                                                          subscriptionsOnly: useYouTubeSubscriptions)
            }
            snapshot.prune()
            snapshot.retain(visibleChannelIDs)
            gather()
            persistSnapshot()
            message = nil
            if account.updatesCacheScope != "local" {
                // The subscription screen may already be fetching the first page.
                // Wait for that request rather than treating its in-flight state as empty.
                let deadline = ContinuousClock.now.advanced(by: .seconds(25))
                while account.subscriptionsBusy, ContinuousClock.now < deadline,
                      generation == loadGeneration, !Task.isCancelled {
                    try? await Task.sleep(for: .milliseconds(150))
                }
                guard generation == loadGeneration, !Task.isCancelled else { return }
                if account.subscriptionsBusy {
                    message = MusicLocalized.message("Consultando canales seguidos")
                    return
                }
                let membershipDue = snapshot.subscriptionsCheckedAt.map { Date().timeIntervalSince($0) >= 300 } ?? true
                let refreshMembership = reloadSubscriptions || account.subscriptions.isEmpty || membershipDue
                if refreshMembership {
                    await account.loadSubscriptions()
                }
                var tokens = Set<String>()
                while generation == loadGeneration && !Task.isCancelled,
                      !account.subscriptionsNextPageToken.isEmpty,
                      tokens.count < 50,
                      tokens.insert(account.subscriptionsNextPageToken).inserted {
                    await account.loadSubscriptions(loadMore: true)
                    if account.subscriptionsMessage != nil { break }
                }
                guard generation == loadGeneration, !Task.isCancelled else { return }
                let noSubscriptions = account.subscriptionsMessage ==
                    MusicLocalized.message("No hay canales suscritos en esta cuenta.")
                if refreshMembership && account.updatesCacheScope == restoredScope &&
                    account.subscriptionsNextPageToken.isEmpty &&
                    (account.subscriptionsMessage == nil || noSubscriptions) {
                    snapshot.subscriptionIDs = Set(account.subscriptions.map(\.id))
                    snapshot.subscriptionsCheckedAt = Date()
                }
            }
        }
        guard generation == loadGeneration, !Task.isCancelled else { return }
        let targets = channels
        let targetIDs = visibleChannelIDs
        searches = searches.filter { targetIDs.contains($0.key) }
        snapshot.retain(targetIDs)
        gather()
        persistSnapshot()
        var failures: [String] = []
        if account.authenticated, let subscriptionError = account.subscriptionsMessage {
            failures.append(subscriptionError)
        }
        // Fill missing first pages before advancing already consulted channels.
        // Otherwise a rate-limited feed can starve the channels at its tail.
        let missing = targets.filter { searches[$0.id] == nil }
        let pending = loadMore
            ? (missing.isEmpty ? targets.filter { !(searches[$0.id]?.nextPageToken ?? "").isEmpty } : missing)
            : targets.filter {
                reloadSubscriptions || (snapshot.checkedAt[$0.id].map { Date().timeIntervalSince($0) >= 300 } ?? true)
            }
        // Do not burst requests for all subscriptions or continue after a
        // quota/rate-limit response. Unconsulted channels remain recoverable.
        for (offset, channel) in pending.enumerated() {
            guard generation == loadGeneration, !Task.isCancelled else { return }
            channelProgress = "\(offset + 1)/\(pending.count)"
            let result = await consultChannel(channel, loadMore: loadMore, generation: generation, forceRefresh: reloadSubscriptions)
            guard generation == loadGeneration, !Task.isCancelled else { return }
            if let error = result.message { failures.append(error) }
            if result.limited { break }
            if offset + 1 < pending.count { try? await Task.sleep(for: .milliseconds(350)) }
        }
        gather()
        if loadMore { visibleCount += 10 }
        message = failures.isEmpty ? nil
            : MusicLocalized.format("No se pudieron consultar algunos canales: %@", failures.joined(separator: ", "))
    }

    @MainActor
    private func consultChannel(_ channel: NativeYouTubeChannel, loadMore: Bool, generation: Int, forceRefresh: Bool)
        async -> (message: String?, limited: Bool) {
        guard generation == loadGeneration, !Task.isCancelled else { return (nil, false) }
        let previous = searches[channel.id]
        let store = loadMore ? (previous ?? NativeYouTubeSearchStore()) : NativeYouTubeSearchStore()
        if loadMore, previous != nil {
            guard !store.nextPageToken.isEmpty else { return (nil, false) }
            await store.search("", channelID: channel.id, loadMore: true, recentUploads: true)
        } else {
            await store.search("", channelID: channel.id, recentUploads: true, forceRefresh: forceRefresh)
        }
        guard generation == loadGeneration, !Task.isCancelled else { return (nil, false) }
        if store.searchFailed {
            return (channel.title + (store.message.map { ": " + $0 } ?? ""), store.rateLimited)
        }
        guard restoredScope == account.updatesCacheScope else { return (nil, false) }
        searches[channel.id] = store
        snapshot.record(store.videos, channelID: channel.id)
        persistSnapshot()
        gather()
        return (nil, false)
    }

    var body: some View {
        List {
            Section(useYouTubeSubscriptions ? "Novedades de mis suscripciones" : "Novedades de mis canales") {
                Button("Actualizar novedades") { Task { await load(reloadSubscriptions: true) } }
                    .disabled(loading)
                if loading {
                    ProgressView("Consultando canales seguidos")
                    if !channelProgress.isEmpty { Text(channelProgress).accessibilityAddTraits(.updatesFrequently) }
                }
                if let date = lastCompleteUpdate {
                    HStack {
                        Text("Última actualización")
                        Text(date, style: .date)
                        Text(date, style: .time)
                    }
                    .accessibilityElement(children: .combine)
                }
                if let message { Text(message).accessibilityAddTraits(.updatesFrequently) }
                if !loading && !account.subscriptionsBusy && channels.isEmpty && message == nil {
                    Text(MusicLocalized.message(useYouTubeSubscriptions
                        ? "No hay suscripciones disponibles. Comprueba tu sesión y actualiza las suscripciones."
                        : "Sigue un canal desde los resultados de YouTube para ver aquí sus novedades."))
                }
                if restoredScope == account.updatesCacheScope {
                    ForEach(Array(collected.prefix(visibleCount))) { video in
                        NativeYouTubeVideoRow(video: video,
                            onPlay: { selectedVideo = $0 },
                            onComment: { commentingOnVideo = $0 })
                    }
                }
                if !loading && collected.isEmpty && !channels.isEmpty && message == nil {
                    Text("Todavía no se han recibido vídeos de los canales seguidos.")
                }
                if !loading && (collected.count > visibleCount || hasMore) {
                    Button("Cargar 10 más") {
                        if collected.count > visibleCount { visibleCount += 10 }
                        else if hasMore { Task { await load(loadMore: true) } }
                    }
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle(MusicLocalized.message(useYouTubeSubscriptions
            ? "Novedades de suscripciones" : "Novedades de canales"))
        .sheet(item: $selectedVideo) { video in
            NavigationStack { NativeYouTubePlayerScreen(video: video) }
        }
        .sheet(item: $commentingOnVideo) { video in
            NavigationStack { NativeYouTubeCommentScreen(video: video) }
        }
        .task(id: channelSignature) { await load() }
        .onDisappear {
            loadGeneration += 1
            loading = false
        }
    }
}

// Una sola definición de gestos para títulos en búsquedas, canal y suscripciones.
private struct NativeYouTubeTitleActions: ViewModifier {
    @EnvironmentObject private var account: NativeYouTubeAccountStore
    @ObservedObject private var personalVideos = NativeYouTubePersonalLibrary.shared
    @Environment(\.openURL) private var openURL
    let video: NativeYouTubeVideo
    let onPlay: (NativeYouTubeVideo) -> Void
    let onComment: (NativeYouTubeVideo) -> Void

    @ViewBuilder func body(content: Content) -> some View {
        let basic = content
            .accessibilityAction(named: Text("Reproducir")) { onPlay(video) }
            .accessibilityAction(named: Text("Abrir en YouTube")) { openURL(video.url) }
            .accessibilityAction(named: Text("Compartir")) {
                NativeShare.present(url: video.url)
            }
            .accessibilityAction(named: Text(personalVideos.isWatchLater(video.id)
                ? MusicLocalized.message("Quitar de Ver después") : MusicLocalized.message("Guardar para ver después"))) {
                personalVideos.toggleWatchLater(video)
            }
        if account.authenticated {
            basic
                .accessibilityAction(named: Text("Me gusta")) {
                    Task { await account.setLiked(true, videoID: video.id) }
                }
                .accessibilityAction(named: Text("Quitar Me gusta")) {
                    Task { await account.setLiked(false, videoID: video.id) }
                }
                .accessibilityAction(named: Text("Suscribirse al canal")) {
                    Task { await account.setSubscribed(true, videoID: video.id) }
                }
                .accessibilityAction(named: Text("Cancelar suscripción al canal")) {
                    Task { await account.setSubscribed(false, videoID: video.id) }
                }
                .accessibilityAction(named: Text("Comentar")) { onComment(video) }
        } else {
            basic
                .accessibilityAction(named: Text("Iniciar sesión con Google")) {
                    account.signIn(videoID: video.id)
                }
        }
    }
}

/// Miniatura meramente visual: la fila conserva un solo elemento accesible,
/// con las mismas acciones de VoiceOver, sin introducir paradas adicionales.
private struct NativeYouTubeThumbnail: View {
    let video: NativeYouTubeVideo

    private var fallback: some View {
        ZStack {
            TifloVisual.surfaceRaised
            Image(systemName: "play.rectangle.fill")
                .font(.title2)
                .foregroundStyle(TifloVisual.actionTint)
        }
    }

    var body: some View {
        AsyncImage(url: video.thumbnailURL) { phase in
            switch phase {
            case .success(let image):
                image.resizable().scaledToFill()
            case .empty, .failure:
                fallback
            @unknown default:
                fallback
            }
        }
        .frame(width: 112, height: 63)
        .clipped()
        .clipShape(RoundedRectangle(cornerRadius: 9))
        .overlay(
            RoundedRectangle(cornerRadius: 9)
                .strokeBorder(TifloVisual.border, lineWidth: 1)
        )
        .accessibilityHidden(true)
    }
}

struct NativeYouTubeVideoRow: View {
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var showingDetails = false
    let video: NativeYouTubeVideo
    let onPlay: (NativeYouTubeVideo) -> Void
    let onComment: (NativeYouTubeVideo) -> Void

    private var details: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(video.title)
                .font(.headline)
                .foregroundStyle(TifloVisual.primaryText)
            Text(MusicLocalized.format("Canal: %@", video.channelTitle))
                .font(.subheadline)
                .foregroundStyle(TifloVisual.secondaryText)
            if let date = NativeNewsMetadata.publication(video.publishedAt) {
                Text(MusicLocalized.format("Publicado: %@", date))
                    .font(.subheadline)
                    .foregroundStyle(TifloVisual.secondaryText)
            } else {
                Text("Fecha de publicación no disponible")
                    .font(.subheadline)
                    .foregroundStyle(TifloVisual.secondaryText)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    var body: some View {
        Button { onPlay(video) } label: {
            Group {
                if dynamicTypeSize.isAccessibilitySize {
                    VStack(alignment: .leading, spacing: 10) {
                        NativeYouTubeThumbnail(video: video)
                        details
                    }
                } else {
                    HStack(alignment: .top, spacing: 12) {
                        NativeYouTubeThumbnail(video: video)
                        details
                    }
                }
            }
            .padding(.vertical, 5)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .buttonStyle(.plain)
        // Conservar el botón real: un elemento artificial pierde la acción de doble toque.
        .accessibilityLabel(MusicLocalized.format("%@. Canal: %@. %@", video.title, video.channelTitle,
            NativeNewsMetadata.publication(video.publishedAt).map { MusicLocalized.format("Publicado: %@", $0) }
                ?? MusicLocalized.format("Fecha de publicación no disponible")))
        .modifier(NativeYouTubeTitleActions(
            video: video, onPlay: onPlay, onComment: onComment
        ))
        .accessibilityAction(named: Text("Detalles del vídeo")) { showingDetails = true }
        .accessibilityAction(.default) { onPlay(video) }
        .contextMenu {
            Button("Detalles del vídeo") { showingDetails = true }
        }
        .sheet(isPresented: $showingDetails) {
            NavigationStack { NativeYouTubeVideoDetailsScreen(video: video) }
        }
    }
}

struct NativeYouTubeCommentScreen: View {
    @EnvironmentObject private var account: NativeYouTubeAccountStore
    @Environment(\.dismiss) private var dismiss
    let video: NativeYouTubeVideo
    @State private var commentText = ""

    var body: some View {
        Form {
            Section("Comentario público") {
                Text(video.title)
                    .font(.headline)
                TextEditor(text: $commentText)
                    .frame(minHeight: 130)
                    .accessibilityLabel("Escribir comentario en YouTube")
            }
            .listRowBackground(TifloVisual.surfaceRaised)
            Button("Publicar comentario") {
                Task {
                    if await account.publishComment(commentText, videoID: video.id) {
                        dismiss()
                    }
                }
            }
            .disabled(!account.authenticated || account.busy ||
                      commentText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            if let message = account.message {
                Text(message).foregroundStyle(TifloVisual.secondaryText)
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Comentar en YouTube")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button("Cancelar") { dismiss() }
            }
        }
    }
}

private struct NativeYouTubeSubscriptionsScreen: View {
    @EnvironmentObject private var account: NativeYouTubeAccountStore

    var body: some View {
        List {
            if !account.authenticated {
                Section {
                    Text("Inicia sesión con Google para consultar los canales a los que estás suscrito.")
                    Button("Iniciar sesión con Google") { account.signIn() }
                        .disabled(account.busy)
                }
                .listRowBackground(TifloVisual.surfaceRaised)
            } else {
                Section("Novedades de mis suscripciones") {
                    NavigationLink("Ver novedades de mis suscripciones") {
                        NativeYouTubeFollowedUpdatesScreen(useYouTubeSubscriptions: true)
                    }
                    .accessibilityHint("Vídeos de los canales de tu cuenta de YouTube ordenados por fecha.")
                }
                Section("Canales a los que estás suscrito") {
                    ForEach(account.subscriptions) { channel in
                        NavigationLink {
                            NativeYouTubeChannelVideosScreen(channel: channel)
                        } label: {
                            Text(channel.title).font(.headline)
                        }
                        .accessibilityAction(named: Text("Compartir canal")) {
                            NativeShare.present(url: channel.url)
                        }
                    }
                    if !account.subscriptionsNextPageToken.isEmpty {
                        Button("Mostrar diez canales más") {
                            Task { await account.loadSubscriptions(loadMore: true) }
                        }
                        .disabled(account.subscriptionsBusy)
                    }
                    if account.subscriptionsBusy {
                        ProgressView("Cargando suscripciones")
                    }
                    if let message = account.subscriptionsMessage {
                        Text(message).foregroundStyle(TifloVisual.secondaryText)
                        Button("Reintentar") {
                            Task { await account.loadSubscriptions() }
                        }
                    }
                }
                .listRowBackground(TifloVisual.surfaceRaised)
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Mis suscripciones")
        .task(id: account.authenticated) {
            if account.authenticated {
                await account.verifySession()
                if account.authenticated { await account.loadSubscriptions() }
            }
        }
    }
}

private struct NativeYouTubeChannelVideosScreen: View {
    let channel: NativeYouTubeChannel
    @ObservedObject private var personalVideos = NativeYouTubePersonalLibrary.shared
    @StateObject private var youtubeSearch = NativeYouTubeSearchStore()
    @State private var channelQuery = ""
    @State private var selectedVideo: NativeYouTubeVideo?
    @State private var commentingOnVideo: NativeYouTubeVideo?

    var body: some View {
        List {
            Section("Canal") {
                Button(personalVideos.isFollowing(channel.id)
                    ? MusicLocalized.message("Dejar de seguir canal") : MusicLocalized.message("Seguir canal sin cuenta Google")) {
                    personalVideos.toggleFollowed(channel)
                }
            }
            Section {
                TextField("Buscar vídeos de este canal", text: $channelQuery)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .onSubmit {
                        let term = channelQuery.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard term.count >= 2, !youtubeSearch.isLoading else { return }
                        Task { await youtubeSearch.search(term, channelID: channel.id) }
                    }
                Button("Buscar en este canal") {
                    Task { await youtubeSearch.search(channelQuery, channelID: channel.id) }
                }
                .disabled(youtubeSearch.isLoading ||
                    channelQuery.trimmingCharacters(in: .whitespacesAndNewlines).count < 2)
                Button("Mostrar todos los vídeos de este canal") {
                    channelQuery = ""
                    Task { await youtubeSearch.search("", channelID: channel.id) }
                }
                .disabled(youtubeSearch.isLoading)
            }
            Section("Vídeos del canal") {
                if youtubeSearch.isLoading {
                    ProgressView("Cargando vídeos")
                }
                if let message = youtubeSearch.message {
                    Text(message)
                        .font(.subheadline)
                        .foregroundStyle(TifloVisual.secondaryText)
                }
                ForEach(youtubeSearch.videos) { video in
                    NativeYouTubeVideoRow(
                        video: video, onPlay: { selectedVideo = $0 },
                        onComment: { commentingOnVideo = $0 }
                    )
                }
                if !youtubeSearch.nextPageToken.isEmpty {
                    Button("Mostrar diez vídeos más") {
                        Task { await youtubeSearch.search(
                            channelQuery, channelID: channel.id, loadMore: true
                        ) }
                    }
                    .disabled(youtubeSearch.isLoading)
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)
        }
        .tifloScreenSurface()
        .navigationTitle(channel.title)
        .sheet(item: $selectedVideo) { video in
            NavigationStack { NativeYouTubePlayerScreen(video: video, playlist: youtubeSearch.videos) }
        }
        .sheet(item: $commentingOnVideo) { video in
            NavigationStack { NativeYouTubeCommentScreen(video: video) }
        }
        .task(id: channel.id) {
            await youtubeSearch.search("", channelID: channel.id)
        }
    }
}

// Actualidad con filtros y VoiceOver se mantiene en NativeNews.swift.

@MainActor
enum NativeShare {
    static func present(url: URL) {
        present(urls: [url])
    }

    static func present(urls: [URL]) {
        guard !urls.isEmpty else { return }
        guard let scene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive }),
            var presenter = scene.keyWindow?.rootViewController else { return }

        while let presented = presenter.presentedViewController {
            presenter = presented
        }
        presenter.present(
            UIActivityViewController(activityItems: urls, applicationActivities: nil),
            animated: true
        )
    }
}


private func nativeAccountCollectionCopy(_ key: Int) -> String {
    let language = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
    let i = ["es","en","fr","de","it","pt"].firstIndex(of: language) ?? 0
    return [
        ["Listas de mi cuenta de YouTube","My YouTube account lists","Listes de mon compte YouTube","Listen meines YouTube-Kontos","Playlist del mio account YouTube","Listas da minha conta YouTube"],
        ["Mis listas de reproducción","My playlists","Mes playlists","Meine Wiedergabelisten","Le mie playlist","As minhas listas de reprodução"],
        ["Vídeos que me gustan","Liked videos","Vidéos que j’aime","Videos, die mir gefallen","Video che mi piacciono","Vídeos de que gosto"],
        ["Mis vídeos publicados","My uploaded videos","Mes vidéos publiées","Meine hochgeladenen Videos","I miei video caricati","Os meus vídeos publicados"],
        ["Consultar","Load","Consulter","Abrufen","Consulta","Consultar"],
        ["Más resultados","More results","Plus de résultats","Weitere Ergebnisse","Altri risultati","Mais resultados"],
        ["No hay resultados.","No results.","Aucun résultat.","Keine Ergebnisse.","Nessun risultato.","Sem resultados."],
        ["No se pudo consultar la lista. Revisa la conexión y los permisos o ábrela en YouTube.","Could not load the list. Check the connection and permissions or open it in YouTube.","Impossible de consulter la liste. Vérifiez la connexion et les autorisations ou ouvrez-la sur YouTube.","Liste konnte nicht geladen werden. Prüfe Verbindung und Berechtigungen oder öffne sie in YouTube.","Impossibile caricare la lista. Controlla connessione e autorizzazioni o aprila su YouTube.","Não foi possível consultar a lista. Verifique a ligação e as permissões ou abra-a no YouTube."],
        ["Abrir en YouTube","Open in YouTube","Ouvrir sur YouTube","In YouTube öffnen","Apri su YouTube","Abrir no YouTube"],
        ["Identifícate con Google desde Vídeos para consultar tus listas privadas.","Sign in with Google from Videos to view your private lists.","Connectez-vous avec Google depuis Vidéos pour consulter vos listes privées.","Melde dich in Videos bei Google an, um private Listen abzurufen.","Accedi con Google da Video per consultare le playlist private.","Inicie sessão com Google em Vídeos para consultar listas privadas."]
    ][key][i]
}

private struct NativeYouTubeAccountCollectionsScreen: View {
    @EnvironmentObject private var account: NativeYouTubeAccountStore
    let kinds = ["playlists","liked","uploads"]
    var body: some View {
        List {
            if !account.authenticated { Text(nativeAccountCollectionCopy(9)) }
            ForEach(kinds.indices,id: \.self) { index in
                NavigationLink(nativeAccountCollectionCopy(index+1)) {
                    NativeYouTubeAccountCollectionScreen(kind:kinds[index],title:nativeAccountCollectionCopy(index+1))
                }
            }
        }
        .navigationTitle(nativeAccountCollectionCopy(0))
        .tifloScreenSurface()
    }
}

private struct NativeYouTubeAccountCollectionScreen: View {
    @EnvironmentObject private var account: NativeYouTubeAccountStore
    let kind: String
    let title: String
    var playlistID: String? = nil
    @State private var items: [NativeYouTubeSearchItem] = []
    @State private var token = ""
    @State private var busy = false
    @State private var loaded = false
    @State private var failed = false
    @State private var request: Task<Void,Never>?
    @State private var requestID = UUID()
    @State private var playing: NativeYouTubeVideo?
    @State private var playingIndex: Int?
    @State private var edit: NativePlaylistEdit?
    @State private var showingEdit = false
    @State private var draft = ""
    @State private var mutationNotice = ""
    @State private var refreshRequired = false

    private var externalURL: URL? {
        switch kind {
        case "liked": return URL(string:"https://www.youtube.com/playlist?list=LL")
        case "uploads": return URL(string:"https://www.youtube.com/feed/you")
        case "playlist-items":
            guard let playlistID else {return nil}
            var components=URLComponents(string:"https://www.youtube.com/playlist")
            components?.queryItems=[.init(name:"list",value:playlistID)]
            return components?.url
        default:return URL(string:"https://www.youtube.com/feed/playlists")
        }
    }

    private func load(more:Bool) {
        guard account.authenticated,!busy,(!more || !token.isEmpty) else {return}
        let generation=account.sessionGeneration
        let pageToken=more ? token : ""
        let currentRequest=UUID()
        requestID=currentRequest
        busy=true
        failed=false
        request=Task { @MainActor in
            defer {if account.sessionGeneration==generation && requestID==currentRequest {busy=false;request=nil}}
            do {
                let page=try await account.accountCollection(kind:kind,playlistID:playlistID,pageToken:pageToken)
                guard !Task.isCancelled,account.sessionGeneration==generation,requestID==currentRequest else{return}
                items=more ? items+page.items : page.items
                token=page.nextPageToken==pageToken ? "" : page.nextPageToken
                loaded=true
                refreshRequired=false
            } catch {
                if !Task.isCancelled,account.sessionGeneration==generation,requestID==currentRequest {failed=true}
            }
        }
    }
    private func propose(_ value: NativePlaylistEdit) {
        guard account.authenticated,!busy,!refreshRequired else {return}
        edit=value
        draft=value.operation=="rename" ? value.name : ""
        showingEdit=true
    }

    private func mutation(_ value: NativePlaylistEdit) {
        guard account.authenticated,!busy,!refreshRequired else{return}
        let input=draft.trimmingCharacters(in:.whitespacesAndNewlines)
        let videoID=value.operation=="add" ? nativePlaylistVideoID(input) : nil
        guard value.operation != "add" || videoID != nil else{return}
        guard !["create","rename"].contains(value.operation) || (!input.isEmpty && input.utf16.count<=150) else{return}
        let generation=account.sessionGeneration
        let currentRequest=UUID()
        requestID=currentRequest
        busy=true
        mutationNotice=""
        request=Task { @MainActor in
            defer {
                if account.sessionGeneration==generation && requestID==currentRequest {
                    items=[];token="";loaded=false;failed=false;busy=false;request=nil;refreshRequired=true
                }
            }
            do {
                try await account.mutatePlaylist(operation:value.operation,playlistID:value.playlistID,
                    title:["create","rename"].contains(value.operation) ? input : nil,videoID:videoID,itemID:value.itemID)
                guard !Task.isCancelled,account.sessionGeneration==generation,requestID==currentRequest else{return}
                mutationNotice=nativePlaylistEditCopy(7)
            } catch {
                if !Task.isCancelled,account.sessionGeneration==generation,requestID==currentRequest {
                    mutationNotice=nativePlaylistEditCopy(8)
                }
            }
        }
    }

    var body:some View {
        List {
            if let url=externalURL {Link(nativeAccountCollectionCopy(8),destination:url)}
            if account.authenticated {
                if kind=="playlists" {
                    Button(nativePlaylistEditCopy(0)){propose(.init(operation:"create"))}.disabled(busy || refreshRequired)
                }
                if kind=="playlist-items",let playlistID,playlistID.hasPrefix("PL") {
                    Button(nativePlaylistEditCopy(3)){propose(.init(operation:"add",playlistID:playlistID))}.disabled(busy || refreshRequired)
                }
                if !mutationNotice.isEmpty { Text(mutationNotice).accessibilityAddTraits(.updatesFrequently) }
                Button(nativeAccountCollectionCopy(4)){load(more:false)}.disabled(busy)
                if busy {ProgressView()}
                if failed {Text(nativeAccountCollectionCopy(7))}
                if loaded && items.isEmpty {Text(nativeAccountCollectionCopy(6))}
                ForEach(Array(items.enumerated()),id: \.offset){index,item in
                    if item.kind=="playlist",let playlist=NativeYouTubePlaylist(search:item){
                        NavigationLink(playlist.title){
                            NativeYouTubeAccountCollectionScreen(kind:"playlist-items",title:playlist.title,playlistID:playlist.id)
                        }.disabled(busy)
                        if playlist.id.hasPrefix("PL") {
                            Button(nativePlaylistEditCopy(1)+": "+playlist.title){propose(.init(operation:"rename",playlistID:playlist.id,name:playlist.title))}.disabled(busy || refreshRequired)
                            Button(nativePlaylistEditCopy(2)+": "+playlist.title,role:.destructive){propose(.init(operation:"delete",playlistID:playlist.id,name:playlist.title))}.disabled(busy || refreshRequired)
                        }
                    } else if let video=NativeYouTubeVideo(result:item){
                        Button(video.title){
                            playingIndex=items.prefix(index).compactMap { NativeYouTubeVideo(result:$0) }.count
                            playing=video
                        }.disabled(busy)
                        if kind=="playlist-items",let playlistID,playlistID.hasPrefix("PL"),let itemID=item.playlistItemId {
                            Button(nativePlaylistEditCopy(4)+": "+video.title,role:.destructive){
                                propose(.init(operation:"remove",playlistID:playlistID,itemID:itemID,name:video.title))
                            }.disabled(busy || refreshRequired)
                        }
                    }
                }
                if !token.isEmpty {Button(nativeAccountCollectionCopy(5)){load(more:true)}.disabled(busy)}
            } else {Text(nativeAccountCollectionCopy(9))}
        }
        .navigationTitle(title)
        .tifloScreenSurface()
        .sheet(item:$playing){video in
            NavigationStack {
                NativeYouTubePlayerScreen(video:video, playlist:items.compactMap { NativeYouTubeVideo(result:$0) }, playlistStartIndex:playingIndex)
            }
        }
        .alert(edit.map{nativePlaylistEditCopy($0.label)} ?? "",isPresented:$showingEdit) {
            if let value=edit {
                if ["create","rename","add"].contains(value.operation) {
                    TextField(nativePlaylistEditCopy(value.operation=="add" ? 6 : 5),text:$draft)
                        .autocorrectionDisabled()
                }
                Button(nativePlaylistEditCopy(10),role:["delete","remove"].contains(value.operation) ? .destructive : nil){
                    mutation(value)
                }.disabled(value.operation=="add" ? nativePlaylistVideoID(draft)==nil :
                    (["create","rename"].contains(value.operation) && (draft.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty || draft.utf16.count>150)))
            }
            Button(nativePlaylistEditCopy(11),role:.cancel){}
        } message: {
            Text([edit?.name ?? "",nativePlaylistEditCopy(9)].filter{ !$0.isEmpty }.joined(separator:"\n"))
        }
        .onChange(of:account.sessionGeneration){_,_ in
            requestID=UUID();request?.cancel();request=nil;items=[];token="";busy=false;loaded=false;failed=false;playing=nil;playingIndex=nil;edit=nil;showingEdit=false;draft="";mutationNotice="";refreshRequired=false
        }
        .onDisappear{
            if busy { items=[];token="";loaded=false;refreshRequired=true;mutationNotice=nativePlaylistEditCopy(8) }
            requestID=UUID();request?.cancel();request=nil;busy=false
        }
    }
}


private struct NativePlaylistEdit {
    let operation:String
    var playlistID:String? = nil
    var itemID:String? = nil
    var name:String = ""
    var label:Int {
        switch operation {case "create":return 0;case "rename":return 1;case "delete":return 2;case "add":return 3;default:return 4}
    }
}

private func nativePlaylistVideoID(_ raw:String)->String? {
    guard let url=URL(string:raw.trimmingCharacters(in:.whitespacesAndNewlines)),url.scheme?.lowercased()=="https",
          let host=url.host?.lowercased() else{return nil}
    let segments=url.pathComponents.filter{$0 != "/"}
    let candidate:String?
    if ["youtu.be","www.youtu.be"].contains(host){candidate=segments.first}
    else if ["youtube.com","www.youtube.com","m.youtube.com","music.youtube.com"].contains(host){
        if ["shorts","embed","live","v"].contains(segments.first ?? ""){candidate=segments.dropFirst().first}
        else if segments.first=="watch"{candidate=URLComponents(url:url,resolvingAgainstBaseURL:false)?.queryItems?.first(where:{$0.name=="v"})?.value}
        else{return nil}
    }else{return nil}
    guard let candidate,NativeYouTubeVideo.validID(candidate) else{return nil}
    return candidate
}

private func nativePlaylistEditCopy(_ key:Int)->String{
    let code=NativeAppLanguage.code(for:UserDefaults.standard.integer(forKey:NativeAppLanguage.storageKey))
    let i=["es","en","fr","de","it","pt"].firstIndex(of:code) ?? 0
    return [
        ["Crear lista privada","Create private playlist","Créer une playlist privée","Private Playlist erstellen","Crea playlist privata","Criar lista privada"],
        ["Cambiar nombre","Rename","Renommer","Umbenennen","Rinomina","Mudar nome"],
        ["Eliminar lista","Delete playlist","Supprimer la playlist","Playlist löschen","Elimina playlist","Eliminar lista"],
        ["Añadir vídeo por enlace","Add video by link","Ajouter une vidéo par lien","Video per Link hinzufügen","Aggiungi video tramite link","Adicionar vídeo por ligação"],
        ["Quitar de la lista","Remove from playlist","Retirer de la playlist","Aus Playlist entfernen","Rimuovi dalla playlist","Remover da lista"],
        ["Nombre de la lista","Playlist name","Nom de la playlist","Name der Playlist","Nome playlist","Nome da lista"],
        ["Enlace del vídeo de YouTube","YouTube video link","Lien de la vidéo YouTube","YouTube-Videolink","Link video YouTube","Ligação do vídeo do YouTube"],
        ["Cambio confirmado. Consulta de nuevo la lista.","Change confirmed. Load the list again.","Modification confirmée. Rechargez la liste.","Änderung bestätigt. Liste erneut abrufen.","Modifica confermata. Ricarica la playlist.","Alteração confirmada. Consulte novamente a lista."],
        ["No se pudo confirmar el cambio. Consulta la lista antes de repetirlo.","Change could not be confirmed. Reload before retrying.","Modification non confirmée. Rechargez avant de réessayer.","Änderung nicht bestätigt. Vor erneutem Versuch Liste abrufen.","Modifica non confermata. Ricarica prima di riprovare.","Alteração não confirmada. Consulte a lista antes de repetir."],
        ["Esta acción modifica tu cuenta de YouTube.","This changes your YouTube account.","Cette action modifie votre compte YouTube.","Dies ändert dein YouTube-Konto.","Questa azione modifica il tuo account YouTube.","Esta ação altera a sua conta YouTube."],
        ["Confirmar","Confirm","Confirmer","Bestätigen","Conferma","Confirmar"],
        ["Cancelar","Cancel","Annuler","Abbrechen","Annulla","Cancelar"]
    ][key][i]
}
