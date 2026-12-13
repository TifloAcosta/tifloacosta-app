import SwiftUI
import UIKit
import AVFoundation
import UniformTypeIdentifiers
import Combine

/// Renders local video with the same AVPlayer used by the accessible native
/// pause, seek and stop buttons. The visual layer exposes no duplicate VoiceOver
/// controls and it does not capture the user's accessibility focus.
final class NativeCinemaVideoUIView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
}

struct NativeCinemaVideoSurface: UIViewRepresentable {
    let player: AVPlayer

    func makeUIView(context: Context) -> NativeCinemaVideoUIView {
        let view = NativeCinemaVideoUIView()
        view.playerLayer.videoGravity = .resizeAspect
        view.playerLayer.player = player
        view.isAccessibilityElement = false
        view.accessibilityElementsHidden = true
        return view
    }

    func updateUIView(_ uiView: NativeCinemaVideoUIView, context: Context) {
        if uiView.playerLayer.player !== player {
            uiView.playerLayer.player = player
        }
    }

    static func dismantleUIView(_ uiView: NativeCinemaVideoUIView, coordinator: ()) {
        uiView.playerLayer.player = nil
    }
}

@MainActor
private final class NativeVideoCaptionOutput: NSObject, ObservableObject, AVPlayerItemLegibleOutputPushDelegate {
    @Published private(set) var text = ""
    var announces = false
    private weak var item: AVPlayerItem?
    private weak var player: AVPlayer?
    private var output: AVPlayerItemLegibleOutput?

    func connect(to player: AVPlayer) {
        disconnect()
        guard let item = player.currentItem else { return }
        let output = AVPlayerItemLegibleOutput()
        output.setDelegate(self, queue: .main)
        item.add(output)
        self.player = player
        self.item = item
        self.output = output
    }

    func disconnect() {
        if let output { item?.remove(output) }
        output = nil
        text = ""
    }

    nonisolated func legibleOutput(_ output: AVPlayerItemLegibleOutput,
                                  didOutputAttributedStrings strings: [NSAttributedString],
                                  nativeSampleBuffers: [Any], forItemTime itemTime: CMTime) {
        let identifier = ObjectIdentifier(output)
        let caption = strings.map(\.string).joined(separator: "\n")
        Task { @MainActor [weak self] in
            guard let self, let output = self.output,
                  ObjectIdentifier(output) == identifier, self.text != caption else { return }
            self.text = caption
            if self.announces && (self.player?.rate ?? 0) > 0 &&
                UIAccessibility.isVoiceOverRunning && !caption.isEmpty {
                UIAccessibility.post(notification: .announcement, argument: caption)
            }
        }
    }
}

struct NativeVideoCaptionControls: View {
    let player: AVPlayer
    @StateObject private var captions = NativeVideoCaptionOutput()
    @State private var group: AVMediaSelectionGroup?
    @State private var announces = false
    @State private var selection = -1

    var body: some View {
        VStack(alignment: .leading) {
            if let group, !group.options.isEmpty {
                // A required group with no current track must not silently
                // select its first option when the menu style changes.
                let includesOff = group.allowsEmptySelection
                let showsUnselected = !includesOff && selection == -1
                let offset = (includesOff || showsUnselected) ? 1 : 0
                let labels = (includesOff ? ["Desactivado"] : (showsUnselected ? ["—"] : []))
                    + group.options.map(\.displayName)
                NativeChoiceMenu(title: "Subtítulos", choices: labels,
                    selectedIndex: Binding(
                        get: { max(0, selection + offset) },
                        set: { index in
                            let track = index - offset
                            if track == -1 && includesOff { selection = -1 }
                            else if group.options.indices.contains(track) { selection = track }
                        }))
                Toggle("Leer subtítulos con VoiceOver", isOn: $announces)
                if !captions.text.isEmpty { Text(captions.text) }
            }
        }
        .task(id: player.currentItem.map { ObjectIdentifier($0) }) {
            group = nil
            captions.connect(to: player)
            guard let item = player.currentItem,
                  let available = try? await item.asset.loadMediaSelectionGroup(for: .legible),
                  !Task.isCancelled, player.currentItem === item else { return }
            let selected = item.currentMediaSelection.selectedMediaOption(in: available)
            selection = available.options.firstIndex { $0 == selected } ?? -1
            group = available
        }
        .onChange(of: selection) { _, value in
            guard let group else { return }
            player.currentItem?.select(group.options.indices.contains(value) ? group.options[value] : nil, in: group)
        }
        .onChange(of: announces) { _, value in captions.announces = value }
        .onDisappear { captions.disconnect() }
    }
}

/// Multicines Accesibles: native entry point and verified-source directory.
/// Only the original provider can deliver third-party works unless distribution
/// and streaming permissions have been explicitly documented.
enum AccessibleCinemaLanguage: String, CaseIterable, Codable, Sendable {
    case all = "Todos los idiomas"
    case spain = "Español de España"
    case latino = "Español de Latinoamérica"
    case english = "Inglés"
    case french = "Francés"
    case portuguese = "Portugués"
    case italian = "Italiano"
    case german = "Alemán"
    // Append: existing persisted language indices and Codable values remain stable.
    case spanish = "Español"

    func includes(_ actual: AccessibleCinemaLanguage) -> Bool {
        self == .all || self == actual ||
            (self == .spanish && [.spain, .latino, .spanish].contains(actual))
    }
}

enum AccessibleCinemaKind: String, CaseIterable, Codable, Sendable {
    case all = "Todos los contenidos"
    case film = "Películas"
    case series = "Series"
    case documentary = "Documentales"
    case short = "Cortometrajes"
}

private struct AccessibleCinemaSource: Identifiable {
    let id: String
    let name: String
    let languages: Set<AccessibleCinemaLanguage>
    let kinds: Set<AccessibleCinemaKind>
    let address: URL?
    let access: String
    let description: String
    let geographicNotice: String
    let isAudioOnly: Bool

    var detail: String {
        let format = isAudioOnly ? "Solo audio con audiodescripción." : "Vídeo con audiodescripción según el título."
        let effectiveAccess: String
        if id == "audesc-es" || id == "audesc-latino" {
            effectiveAccess = NativeCinemaPublicDrive.configuredKey != nil && NativeCinemaPublicDrive.publisherRoot(for: id) != nil
                ? "Catálogo público de Google Drive." : "El catálogo público de Google Drive necesita terminar su configuración."
        } else { effectiveAccess = access }
        let parts = [description, format, effectiveAccess, geographicNotice].filter { !$0.isEmpty }
        return parts.map { MusicLocalized.message($0) }.joined(separator: " ")
    }
}

/// The list contains original platform URLs only. An external link is never
/// represented as if a particular film had been checked or could play inline.
/// Audesc source IDs are reserved for a permission-verified catalogue feed:
/// never publish a personally shared Drive link in a public source repository.
private enum AccessibleCinemaDirectory {
    static let sources: [AccessibleCinemaSource] = [
        .init(id: "audesc-es", name: "Universo Audesc España",
              languages: [.spain], kinds: [.film, .series, .documentary, .short],
              address: nil, access: "Enlace oficial pendiente de incorporación segura.",
              description: "Biblioteca de películas, series, documentales y cortometrajes audiodescritos.",
              geographicNotice: "", isAudioOnly: true),
        .init(id: "audesc-latino", name: "Universo Audesc Latino",
              languages: [.latino], kinds: [.film, .series, .documentary],
              address: nil, access: "Enlace oficial pendiente de incorporación segura.",
              description: "Biblioteca con audiodescripción y voces del ámbito latinoamericano.",
              geographicNotice: "", isAudioOnly: true),
        .init(id: "audiocinemateca", name: "Audiocinemateca",
              languages: [.spain, .latino], kinds: [.film, .series, .documentary, .short],
              // The catalogue page is accessible after authentication on
              // Audiocinemateca. No protected API or private download URL is
              // accessed by TifloAcosta without the partner's agreed contract.
              address: URL(string: "https://audiocinemateca.com/catalogo"),
              access: "Registro gratuito e inicio de sesión en el servicio original.",
              description: "Películas, series, documentales y cortos audiodescritos.",
              geographicNotice: "", isAudioOnly: true),
        .init(id: "mercosur-pt", name: "Mercosur Audiovisual",
              languages: [.portuguese], kinds: [.short],
              address: URL(string: "https://play.mercosuraudiovisual.org/pt-br/recurso/ad-pt-pt-br/"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "tape-territory", name: "Tape Territory",
              languages: [.english], kinds: [.film],
              address: URL(string: "https://tapeterritory.com/audio-described"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "", isAudioOnly: false),
        .init(id: "movies-for-the-blind", name: "Movies for the Blind",
              languages: [.english], kinds: [.film],
              address: URL(string: "https://moviesfortheblind.com/"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "", isAudioOnly: true),
        .init(id: "cinema-accessibile", name: "Cinema Accessibile",
              languages: [.italian], kinds: [.short],
              address: URL(string: "https://www.cinemaaccessibile.it/it/"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "", isAudioOnly: false),
        .init(id: "rai-play-sound", name: "RaiPlay Sound",
              languages: [.italian], kinds: [.film, .series, .documentary, .short],
              address: URL(string: "https://www.raiplaysound.it/generi/audiodescrizioni-film-fiction-programmi-c31adf5d-25c7-459a-9081-66a669298a39.html"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: true),
        .init(id: "cineaudioteca", name: "Cineaudioteca Senza Barriere",
              languages: [.italian], kinds: [.film, .series, .documentary],
              address: URL(string: "https://www.cineaudioteca.it/catalogo_lista.php"),
              access: "Registro e inicio de sesión en el servicio original.",
              description: "", geographicNotice: "", isAudioOnly: true),
        .init(id: "tela-brasil", name: "Tela Brasil",
              languages: [.portuguese], kinds: [.film, .documentary, .short],
              address: URL(string: "https://telabrasil.cultura.gov.br/"),
              access: "Registro e inicio de sesión en el servicio original.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "rtp-play", name: "RTP Play",
              languages: [.portuguese], kinds: [.film, .series, .documentary],
              address: URL(string: "https://acessibilidades.rtp.pt/audiodescricao/"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "nfb", name: "National Film Board of Canada",
              languages: [.english], kinds: [.film, .documentary, .short],
              address: URL(string: "https://www.nfb.ca/explore-all-films/?accessibility=DV&language=en"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "pbs", name: "PBS",
              languages: [.english], kinds: [.series, .documentary, .film],
              address: URL(string: "https://www.pbs.org/show/american-masters/collections/accessible-episodes/"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "abc", name: "ABC iview",
              languages: [.english], kinds: [.film, .series, .documentary],
              address: URL(string: "https://iview.abc.net.au/shows/ad"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "nhb", name: "Norddeutsche Hörbücherei",
              languages: [.german], kinds: [.film, .documentary],
              address: URL(string: "https://norddeutsche-hoerbuecherei.de/hoerfilme.html"),
              access: "Registro e inicio de sesión en el servicio original.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: true),
        .init(id: "spcine", name: "Spcine Play",
              languages: [.portuguese], kinds: [.film, .series],
              address: URL(string: "https://www.spcineplay.com.br/"),
              access: "Registro e inicio de sesión en el servicio original.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "tubi", name: "Tubi (EE. UU.)",
              languages: [.english], kinds: [.film, .series],
              address: URL(string: "https://tubitv.com/category/audio_description"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "bbc-iplayer", name: "BBC iPlayer",
              languages: [.english], kinds: [.film, .series, .documentary],
              address: URL(string: "https://www.bbc.co.uk/iplayer/categories/audio-described/featured"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "pluto", name: "Pluto TV (EE. UU.)",
              languages: [.english], kinds: [.film, .series],
              address: URL(string: "https://pluto.tv/us/category/1a9072ea-901f-415c-aca0-c4ce3264389f/"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "plex-ad", name: "Plex",
              languages: [.english], kinds: [.film, .series],
              address: URL(string: "https://watch.plex.tv/on-demand/category/descriptive-audio"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        .init(id: "play-suisse-de", name: "Play Suisse (DE)",
              languages: [.german], kinds: [.film, .series],
              address: URL(string: "https://www.playsuisse.ch/de/browse/genre/audio_description?audioDescriptionLanguageFilter=de"),
              access: "Colección oficial de audiodescripción.",
              description: "", geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        // AMI is dedicated to described media rather than a general-purpose
        // television catalogue. Separate the English and French services so
        // language filters never send users to a mismatched homepage.
        .init(id: "ami", name: "AMI-tv y AMI+",
              languages: [.english], kinds: [.series, .documentary],
              address: URL(string: "https://www.ami.ca/tv"),
              access: "Servicio especializado en programas con descripción integrada.",
              description: "Programación accesible con audiodescripción integrada.",
              geographicNotice: "Disponibilidad variable fuera de Canadá.", isAudioOnly: false),
        .init(id: "ami-fr", name: "AMI-télé",
              languages: [.french], kinds: [.series, .documentary],
              address: URL(string: "https://www.amitele.ca/"),
              access: "Servicio especializado en programas con descripción integrada.",
              description: "Programación accesible en francés con descripción integrada.",
              geographicNotice: "Disponibilidad variable fuera de Canadá.", isAudioOnly: false),
        // ARD is generalist, but this official destination shows its
        // audio-described collection, never the undifferentiated homepage.
        .init(id: "ard", name: "ARD Mediathek, audiodescripción",
              languages: [.german], kinds: [.film, .series, .documentary],
              address: URL(string: "https://www.ardmediathek.de/audiodeskription"),
              access: "Colección oficial de audiodescripción.",
              description: "Producciones en alemán con audiodescripción.",
              geographicNotice: "Acceso sujeto a derechos territoriales.", isAudioOnly: false),
        // ARTE has different official audio-description collections per
        // language; each filter must open the appropriate language variant.
        .init(id: "arte", name: "ARTE (francés)",
              languages: [.french], kinds: [.film, .series, .documentary],
              address: URL(string: "https://www.arte.tv/fr/videos/programmes-en-audiodescription/"),
              access: "Colección oficial de audiodescripción.",
              description: "Programas en francés seleccionados por audiodescripción.",
              geographicNotice: "Derechos y disponibilidad dependientes del país.", isAudioOnly: false),
        .init(id: "arte-de", name: "ARTE (alemán)",
              languages: [.german], kinds: [.film, .series, .documentary],
              address: URL(string: "https://www.arte.tv/de/videos/programme-mit-audiodeskription/"),
              access: "Colección oficial de audiodescripción.",
              description: "Programas en alemán seleccionados por audiodescripción.",
              geographicNotice: "Derechos y disponibilidad dependientes del país.", isAudioOnly: false)
    ]
}

struct NativeAccessibleCinemaScreen: View {
    @StateObject private var personalLibrary = NativeCinemaLocalLibrary.shared
    @StateObject private var personalPlayer = NativeCinemaAudioPlayer.shared
    @StateObject private var cinemaRecents = NativeCinemaRecentStore.shared

    var body: some View {
        List {
            if let warning = cinemaRecents.storageWarning {
                Text(warning).accessibilityAddTraits(.updatesFrequently)
            }
            if personalPlayer.currentID != nil {
                Section("Reproductor") {
                    Text(personalPlayer.currentTitle).accessibilityAddTraits(.isHeader)
                    if personalPlayer.currentCloudIsVideo, let video = personalPlayer.videoPlayer {
                        NativeCinemaVideoSurface(player: video).frame(height: 210).accessibilityHidden(true)
                        NativeVideoCaptionControls(player: video)
                    }
                    if let failure = personalPlayer.playbackError { Text(failure) }
                    NativeCinemaTransportControls(player: personalPlayer, library: personalLibrary)
                }
            }
            NavigationLink("Buscar obras") { NativeCinemaContentScreen(mode: .search) }
            NavigationLink("Favoritos") {
                    List {
                        if let warning = cinemaRecents.storageWarning {
                            Text(warning).accessibilityAddTraits(.updatesFrequently)
                        }
                        if cinemaRecents.favorites.isEmpty { Text("No hay obras en favoritos.") }
                        ForEach(cinemaRecents.favorites) { favorite in
                            NavigationLink {
                                NativeCinemaResumeScreen(recent: favorite, autoResume: true)
                            } label: {
                                Text(favorite.title + ", " + MusicLocalized.message(favorite.providerName))
                            }
                            .accessibilityAction(named: Text("Quitar de favoritos")) {
                                cinemaRecents.removeFavorite(favorite.id)
                            }
                            .swipeActions { Button("Quitar de favoritos", role: .destructive) {
                                cinemaRecents.removeFavorite(favorite.id)
                            } }
                        }
                    }
                    .tifloScreenSurface()
                    .navigationTitle("Favoritos")
            }
            NavigationLink("Plataformas") { NativeCinemaPlatformsScreen() }
            NavigationLink("Mi colección personal") { NativeCinemaContentScreen(mode: .collection) }
            NavigationLink { NativeCinemaOwnedCollectionScreen(offlineOnly: true) } label: { Text(nativeCinemaOwnedText(1)) }
            NavigationLink("Historial de Multicines") { NativeCinemaHistoryScreen() }
            NavigationLink("Dónde ver una película") { NativeCinemaContentScreen(mode: .discovery) }
        }
        .tifloScreenSurface()
        .navigationTitle("Multicines Accesibles")
        .accessibilityAction(.magicTap) { personalPlayer.magicToggle(library: personalLibrary) }
        .onAppear { personalPlayer.refresh(library: personalLibrary) }
    }
}

/// The French public-service portal documents this official ARTE AD feed.
/// Only title-level links to the original provider are exposed; no streams.
private struct NativeArteCatalogue {
    struct Work: Identifiable {
        let id: String
        let title: String
        let year: String
        let address: URL
        let kind: AccessibleCinemaKind?
    }
    struct Result {
        let works: [Work]
        let incomplete: Bool
    }
    private static let endpoint = URL(string: "https://www.arte.tv/static/opa_static/audiodescription/fr.json")!

    static func parse(_ data: Data, query: String, kind: AccessibleCinemaKind, now: Date = Date()) throws -> Result {
        guard data.count <= 12_000_000,
              let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let programs = root["programs"] as? [[String: Any]] else {
            throw URLError(.cannotParseResponse)
        }
        let iso = ISO8601DateFormatter()
        let fractional = ISO8601DateFormatter()
        fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        func date(_ value: Any?) -> Date? {
            guard let text = value as? String else { return nil }
            return iso.date(from: text) ?? fractional.date(from: text)
        }
        var works: [Work] = []
        var ids = Set<String>()
        var incomplete = false
        for program in programs {
            guard let title = program["title"] as? String, !title.isEmpty,
                  let id = program["programId"] as? String, !id.isEmpty,
                  let raw = program["url"] as? String, let url = URL(string: raw),
                  url.scheme == "https", url.host == "www.arte.tv",
                  url.path.hasPrefix("/fr/videos/"), url.user == nil, url.password == nil else {
                incomplete = true
                continue
            }
            let year = (program["productionYear"] as? String) ?? (program["productionYear"] as? Int).map(String.init) ?? ""
            guard NativeCinemaRules.matches(query, fields: [title, year]) else { continue }
            // Rights dates must be explicit, valid and current.
            guard let begins = date(program["videoRightsBegin"]),
                  let ends = date(program["videoRightsEnd"]), ends >= begins else {
                incomplete = true
                continue
            }
            guard begins <= now, now < ends else { continue }
            let genre = (program["genrePresse"] as? String ?? "").folding(options: [.caseInsensitive, .diacriticInsensitive], locale: Locale(identifier: "fr"))
            let actual: AccessibleCinemaKind?
            switch genre {
            case "film", "long metrage", "telefilm": actual = .film
            case "serie": actual = .series
            case "documentaire": actual = .documentary
            case "court metrage": actual = .short
            default: actual = nil
            }
            if kind != .all && actual == nil { incomplete = true }
            guard kind == .all || actual == nil || actual == kind,
                  ids.insert(id).inserted else { continue }
            works.append(Work(id: id, title: title, year: year, address: url, kind: actual))
        }
        return Result(works: NativeCinemaRules.ranked(works.sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }, query: query) { [$0.title] },
                      incomplete: incomplete)
    }

    static func search(query: String, kind: AccessibleCinemaKind) async throws -> Result {
        var request = URLRequest(url: endpoint)
        request.timeoutInterval = 20
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse, http.statusCode == 200,
              http.url?.scheme == "https", http.url?.host == "www.arte.tv",
              http.url?.path == endpoint.path else { throw URLError(.badServerResponse) }
        try Task.checkCancellation()
        return try await Task.detached(priority: .utility) { try parse(data, query: query, kind: kind) }.value
    }
}

private enum NativeCinemaContentMode {
    case search, collection, discovery
    var title: String {
        switch self {
        case .search: return "Buscar obras"
        case .collection: return "Mi colección personal"
        case .discovery: return "Dónde ver una película"
        }
    }
}

@MainActor
private struct NativeCinemaContentScreen: View {
    let mode: NativeCinemaContentMode
    @State private var searchText = ""
    @State private var discoveryLanguageIndex = 0
    @AppStorage("native-cinema-collection-language-index-v1") private var collectionLanguageIndex = 0
    @AppStorage("native-cinema-collection-content-index-v1") private var collectionContentIndex = 0
    @State private var audiocinematecaResults: [NativeAudiocinematecaCatalogueIndex.Entry] = []
    @State private var audioAccountStamp: String?
    @State private var audioCatalogueWarning: String?
    @State private var consultedCatalogues = 0
    @State private var cinemaSearchLimit = 50
    @State private var submittedSearch: UUID?
    @State private var remoteSearching = false
    @State private var remoteSearched = false
    @State private var selectedPlayback: NativeCinemaPlaybackRequest?
    @AccessibilityFocusState(for: .voiceOver) private var focusedPlaybackRow: String?
    @State private var playbackReturnRow: String?
    @State private var refreshDriveIndex = false
    @State private var driveSearchProgress: String?
    @State private var searchProgress = NativeCinemaSearchProgress()
    @State private var searchCancelled = false
    @State private var tapeResults: [NativeTapeTerritoryCatalogue.Film] = []
    @State private var movieResults: [NativeMoviesForTheBlindWork] = []
    @State private var arteResults: [NativeArteCatalogue.Work] = []
    @State private var arteChecked = false
    @State private var driveResults: [NativeCinemaDriveSearchHit] = []
    @State private var unavailableSources: [String] = []
    @State private var partialSources: [String] = []
    @State private var staleSources: [String] = []
    @AppStorage("native-cinema-language-index-v1") private var languageIndex = 0
    @AppStorage("native-cinema-content-index-v1") private var contentIndex = 0
    @AppStorage("native-cinema-import-language-index-v1") private var importLanguageIndex = 1
    @AppStorage("native-cinema-import-kind-index-v1") private var importKindIndex = 1
    @State private var selectingPersonalFiles = false
    @State private var importStatus = ""
    // Shared instances allow personal playback to continue after leaving Multicines.
    @StateObject private var personalLibrary = NativeCinemaLocalLibrary.shared
    @StateObject private var personalPlayer = NativeCinemaAudioPlayer.shared
    @StateObject private var cinemaRecents = NativeCinemaRecentStore.shared

    private var selectedLanguage: AccessibleCinemaLanguage {
        let index = mode == .discovery ? discoveryLanguageIndex : (mode == .collection ? collectionLanguageIndex : languageIndex)
        return AccessibleCinemaLanguage.allCases[min(max(0, index), AccessibleCinemaLanguage.allCases.count - 1)]
    }

    private var searchLanguageChoices: [AccessibleCinemaLanguage] {
        [.all, .spanish, .spain, .latino, .english, .french, .portuguese, .italian, .german]
    }
    private var searchLanguageSelection: Binding<Int> {
        Binding(get: { searchLanguageChoices.firstIndex(of: selectedLanguage) ?? 0 },
                set: { index in
                    guard searchLanguageChoices.indices.contains(index),
                          let persisted = AccessibleCinemaLanguage.allCases.firstIndex(of: searchLanguageChoices[index]) else { return }
                    languageIndex = persisted
                })
    }

    private var selectedKind: AccessibleCinemaKind {
        let index = mode == .collection ? collectionContentIndex : contentIndex
        return AccessibleCinemaKind.allCases[min(max(0, index), AccessibleCinemaKind.allCases.count - 1)]
    }

    private var eligibleSources: [AccessibleCinemaSource] {
        AccessibleCinemaDirectory.sources.filter { source in
            (selectedLanguage == .all || source.languages.contains(where: { selectedLanguage.includes($0) })) &&
                (selectedKind == .all || source.kinds.contains(selectedKind) ||
                    ["audesc-es", "audesc-latino"].contains(source.id))
        }
    }

    private var externalSearchSources: [AccessibleCinemaSource] {
        eligibleSources.filter {
            !["audesc-es", "audesc-latino", "audiocinemateca", "tape-territory", "movies-for-the-blind"].contains($0.id) &&
                !($0.id == "arte" && arteChecked)
        }
    }

    private func adpSearchURL(provider: String? = nil) -> URL {
        var components = URLComponents(string: "https://adp.acb.org/adp-search")!
        components.queryItems = [URLQueryItem(name: "title", value: searchText)]
        if let provider {
            components.queryItems?.append(URLQueryItem(name: "provider_filter[" + provider + "]", value: provider))
        }
        return components.url!
    }

    private func providerSearchScope(_ source: AccessibleCinemaSource) -> String? {
        // The RTP accessibility help site is not the on-demand catalogue.
        if source.id == "rtp-play" { return "www.rtp.pt/play" }
        return source.address?.host
    }

    private var combinedExternalSearchURL: URL? {
        let term = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        let hosts = Set(externalSearchSources.compactMap { providerSearchScope($0) }).sorted()
        guard !term.isEmpty, !hosts.isEmpty else { return nil }
        let sites = hosts.map { "site:" + $0 }.joined(separator: " OR ")
        let variants = "\"audio description\" OR \"described video\" OR audiodescripción OR audiodescription OR Audiodeskription OR Hörfassung OR Hörfilm OR audiodescrizione OR audiodescrição OR \"áudio descrição\""
        var components = URLComponents(string: "https://www.google.com/search")
        components?.queryItems = [URLQueryItem(name: "q", value: term + " (" + sites + ") (" + variants + ")")]
        return components?.url
    }

    private func providerSearchURL(_ source: AccessibleCinemaSource) -> URL? {
        // This is explicitly an external web search, not an AD-confirmed result.
        guard let host = providerSearchScope(source) else { return nil }
        let term = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !term.isEmpty else { return nil }
        let language = source.languages.first ?? .all
        let qualifier: String
        switch language {
        case .spain, .latino, .spanish: qualifier = "audiodescripción"
        case .french: qualifier = "audiodescription"
        case .german: qualifier = "(Audiodeskription OR Hörfassung OR Hörfilm)"
        case .italian: qualifier = "audiodescrizione"
        case .portuguese: qualifier = "(audiodescrição OR \"áudio descrição\")"
        default: qualifier = "audio description"
        }
        var components = URLComponents(string: "https://www.google.com/search")
        // NFB labels accessible works as "described video" (DV), not only AD.
        let providerQualifier = source.id == "nfb" ? "(\"described video\" OR \"audio description\")" : qualifier
        components?.queryItems = [URLQueryItem(name: "q", value: "site:" + host + " " + term + " " + providerQualifier)]
        return components?.url
    }

    private func frenchDiscoveryURL(freeOnly: Bool) -> URL {
        var components = URLComponents(string: "https://audiodescription.beta.gouv.fr/recherche")!
        components.queryItems = [URLQueryItem(name: "search", value: searchText)]
        if freeOnly { components.queryItems?.append(URLQueryItem(name: "is_free", value: "1")) }
        return components.url!
    }

    private var filtered: [AccessibleCinemaSource] {
        let query = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        return AccessibleCinemaDirectory.sources.filter { source in
            let languageMatches = selectedLanguage == .all || source.languages.contains(where: { selectedLanguage.includes($0) })
            let typeMatches = selectedKind == .all || source.kinds.contains(selectedKind)
            let queryMatches = query.isEmpty || NativeCinemaRules.matches(query, fields: [MusicLocalized.message(source.name), MusicLocalized.message(source.description), source.detail])
            return languageMatches && typeMatches && queryMatches
        }
    }

    private var currentAudioStamp: String? {
        NativeAudiocinematecaCredentials.load().map { NativeCinemaRecent.digest($0.username + "\u{0}" + $0.password) }
    }
    private var spanishFilter: Bool {
        selectedLanguage == .all || selectedLanguage == .spanish || selectedLanguage == .spain || selectedLanguage == .latino
    }
    private var englishFilmsFilter: Bool {
        (selectedLanguage == .all || selectedLanguage == .english) &&
        (selectedKind == .all || selectedKind == .film)
    }
    private var searchProgressDescription: String {
        MusicLocalized.format("%d de %d catálogos procesados (%d%%)", searchProgress.completed, searchProgress.total, searchProgress.percent) + ". " +
            MusicLocalized.format("Catálogos consultados correctamente: %d", consultedCatalogues)
    }
    private func announceSearch(_ message: String) {
        guard UIAccessibility.isVoiceOverRunning else { return }
        UIAccessibility.post(notification: .announcement, argument: message)
    }
    private func finishSearchCatalogue(_ id: String, request: UUID) {
        guard !Task.isCancelled, submittedSearch == request else { return }
        if searchProgress.finish(id) {
            announceSearch(searchProgressDescription)
        }
    }
    private func resetRemoteSearch() {
        submittedSearch = nil
        searchProgress = NativeCinemaSearchProgress()
        searchCancelled = false
        refreshDriveIndex = false
        driveSearchProgress = nil
        remoteSearching = false
        remoteSearched = false
        consultedCatalogues = 0
        tapeResults = []
        movieResults = []
        arteResults = []
        arteChecked = false
        driveResults = []
        unavailableSources = []
        partialSources = []
        staleSources = []
        audioCatalogueWarning = nil
        cinemaSearchLimit = 50
    }
    @MainActor private func performRemoteSearch(_ request: UUID) async {
        let term = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !term.isEmpty, !remoteSearched, submittedSearch == request else { return }
        // A view can reappear after its task was cancelled. Restart the incomplete pass.
        consultedCatalogues = 0
        tapeResults = []
        movieResults = []
        arteResults = []
        arteChecked = false
        driveResults = []
        unavailableSources = []
        partialSources = []
        staleSources = []
        audioCatalogueWarning = nil
        // Freeze the actual automatic search scope; external links are not searched here.
        let driveSources = [("audesc-es", AccessibleCinemaLanguage.spain, "Universo Audesc España"),
                            ("audesc-latino", AccessibleCinemaLanguage.latino, "Universo Audesc Latino")].filter { source in
            selectedLanguage.includes(source.1) && eligibleSources.contains(where: { $0.id == source.0 })
        }
        let searchSpanish = spanishFilter
        let searchEnglish = englishFilmsFilter
        let searchArte = eligibleSources.contains(where: { $0.id == "arte" })
        var planned = driveSources.map { $0.0 }
        if searchSpanish { planned.append("audiocinemateca") }
        if searchEnglish { planned += ["tape-territory", "movies-for-the-blind"] }
        if searchArte { planned.append("arte") }
        searchProgress = NativeCinemaSearchProgress(planned: planned)
        searchCancelled = false
        remoteSearching = true
        if searchProgress.total > 0 { announceSearch(MusicLocalized.message("Consultando catálogos…")) }
        let refresh = refreshDriveIndex
        defer { if submittedSearch == request {
            remoteSearching = false
            remoteSearched = !Task.isCancelled
            driveSearchProgress = nil
            refreshDriveIndex = false
            if !Task.isCancelled {
                let key = !unavailableSources.isEmpty || !partialSources.isEmpty || !staleSources.isEmpty
                    ? "Búsqueda finalizada con limitaciones. Resultados: %d."
                    : "Búsqueda finalizada. Resultados: %d."
                announceSearch(MusicLocalized.format(key, rankedSearchRows.count))
            }
        } }
        // Structured sibling tasks publish results on the main actor as each
        // provider finishes; cancelling this search cancels every child.
        async let audio: Void = searchAudioCatalogue(searchSpanish, request: request)
        async let english: Void = searchEnglishCatalogues(searchEnglish, term: term, request: request)
        async let french: Void = searchFrenchCatalogue(searchArte, term: term, request: request)
        async let drive: Void = searchDriveCatalogues(driveSources, term: term, refresh: refresh, request: request)
        _ = await (audio, english, french, drive)
    }

    @MainActor private func searchAudioCatalogue(_ searchSpanish: Bool, request: UUID) async {
        guard !Task.isCancelled, submittedSearch == request else { return }
        if searchSpanish, let account = NativeAudiocinematecaCredentials.load() {
            do {
                let catalogue = try await NativeAudiocinematecaCache.shared.searchEntries(account: account)
                guard !Task.isCancelled, submittedSearch == request else { return }
                if let current = NativeAudiocinematecaCredentials.load(),
                   current.username == account.username, current.password == account.password {
                    audioAccountStamp = currentAudioStamp
                    audiocinematecaResults = catalogue.entries
                    if catalogue.stale {
                        staleSources.append("Audiocinemateca")
                        audioCatalogueWarning = "Audiocinemateca: " + MusicLocalized.message("No se ha podido actualizar el catálogo.")
                    } else { consultedCatalogues += 1 }
                } else {
                    audiocinematecaResults = []
                    audioAccountStamp = nil
                    unavailableSources.append("Audiocinemateca")
                    audioCatalogueWarning = MusicLocalized.message("Inicia sesión en Audiocinemateca para buscar en su catálogo.")
                }
            } catch {
                guard !Task.isCancelled, submittedSearch == request else { return }
                audiocinematecaResults = []
                audioAccountStamp = nil
                unavailableSources.append("Audiocinemateca")
                switch error as? NativeAudiocinematecaCatalogueError {
                case .some(.denied):
                    audioCatalogueWarning = MusicLocalized.message("Audiocinemateca ha rechazado el acceso. Revisa tu cuenta.")
                case .some(.invalidAccount):
                    audioCatalogueWarning = MusicLocalized.message("Inicia sesión en Audiocinemateca para buscar en su catálogo.")
                default:
                    audioCatalogueWarning = "Audiocinemateca: " + MusicLocalized.message("No se ha podido actualizar el catálogo.")
                }
            }
        } else if searchSpanish {
            audiocinematecaResults = []
            audioAccountStamp = nil
            unavailableSources.append("Audiocinemateca")
            audioCatalogueWarning = MusicLocalized.message("Inicia sesión en Audiocinemateca para buscar en su catálogo.")
        }
        if searchSpanish { finishSearchCatalogue("audiocinemateca", request: request) }
        guard !Task.isCancelled, submittedSearch == request else { return }
    }

    @MainActor private func searchEnglishCatalogues(_ searchEnglish: Bool, term: String, request: UUID) async {
        guard !Task.isCancelled, submittedSearch == request else { return }
        if searchEnglish {
            do {
                let films = try await NativeTapeTerritoryCatalogue.fetchFilms()
                guard !Task.isCancelled, submittedSearch == request else { return }
                tapeResults = NativeCinemaRules.ranked(films.filter { NativeCinemaRules.matches(term, fields: [$0.title, String($0.year)]) }, query: term) { [$0.title] }
                consultedCatalogues += 1
            } catch { if !Task.isCancelled, submittedSearch == request { unavailableSources.append("Tape Territory") } }
            finishSearchCatalogue("tape-territory", request: request)
            guard !Task.isCancelled, submittedSearch == request else { return }
            do {
                let works = try await NativeMoviesForTheBlindWork.fetchWorks()
                guard !Task.isCancelled, submittedSearch == request else { return }
                movieResults = NativeCinemaRules.ranked(works.filter { NativeCinemaRules.matches(term, fields: [$0.title]) }, query: term) { [$0.title] }
                consultedCatalogues += 1
            } catch { if !Task.isCancelled, submittedSearch == request { unavailableSources.append("Movies for the Blind") } }
            finishSearchCatalogue("movies-for-the-blind", request: request)
        }
        guard !Task.isCancelled, submittedSearch == request else { return }
    }

    @MainActor private func searchFrenchCatalogue(_ searchArte: Bool, term: String, request: UUID) async {
        guard !Task.isCancelled, submittedSearch == request else { return }
        if searchArte {
            do {
                let catalogue = try await NativeArteCatalogue.search(query: term, kind: selectedKind)
                guard !Task.isCancelled, submittedSearch == request else { return }
                arteResults = catalogue.works
                arteChecked = !catalogue.incomplete
                if catalogue.incomplete { partialSources.append("ARTE (francés)") }
                else { consultedCatalogues += 1 }
            } catch {
                if !Task.isCancelled, submittedSearch == request { unavailableSources.append("ARTE (francés)") }
            }
            finishSearchCatalogue("arte", request: request)
        }
    }

    @MainActor private func searchDriveCatalogues(_ driveSources: [(String, AccessibleCinemaLanguage, String)], term: String, refresh: Bool, request: UUID) async {
        for (sourceID, _, name) in driveSources {
            guard !Task.isCancelled, submittedSearch == request else { return }
            driveSearchProgress = name + ": " + MusicLocalized.message("Consultando catálogos…")
            do {
                let result = try await NativeCinemaPublicDrive().searchPublished(
                    sourceID: sourceID, query: term, kind: selectedKind, refresh: refresh
                ) { partial, pages in
                    guard !Task.isCancelled, submittedSearch == request else { return }
                    driveSearchProgress = partial.stale
                        ? MusicLocalized.format("%@: índice anterior, pendiente de actualizar", name)
                        : MusicLocalized.format("%@: %d páginas consultadas", name, pages)
                    if partial.stale && !staleSources.contains(name) { staleSources.append(name) }
                    if staleSources.contains(name), !partial.stale {
                        // Keep the older hits visibly marked until the fresh
                        // pass completes; a partial pass must not imply deletion.
                        let newIDs = Set(partial.hits.map(\.id))
                        driveResults.removeAll { $0.sourceID == sourceID && newIDs.contains($0.id) }
                    } else {
                        driveResults.removeAll { $0.sourceID == sourceID }
                    }
                    driveResults.append(contentsOf: partial.hits)
                }
                guard !Task.isCancelled, submittedSearch == request else { return }
                driveResults.removeAll { $0.sourceID == sourceID }
                driveResults.append(contentsOf: result.hits)
                if !result.incomplete && !result.stale { consultedCatalogues += 1 }
                if result.incomplete { partialSources.append(name) }
                if result.stale && !staleSources.contains(name) { staleSources.append(name) }
                if !result.stale { staleSources.removeAll { $0 == name } }
            } catch {
                if !Task.isCancelled, submittedSearch == request {
                    unavailableSources.append(name)
                    if let failure = error as? NativeCinemaPublicDriveError,
                       failure == .denied || failure == .noLongerAvailable {
                        driveResults.removeAll { $0.sourceID == sourceID }
                        staleSources.removeAll { $0 == name }
                    }
                }
            }
            finishSearchCatalogue(sourceID, request: request)
            if submittedSearch == request { driveSearchProgress = nil }
        }
    }

    @MainActor private func playbackRow(_ selection: NativeCinemaPlaybackSelection, title: String? = nil) -> some View {
        let rowID = selection.keys.joined(separator: "|")
        return Button {
            playbackReturnRow = rowID
            selectedPlayback = NativeCinemaPlaybackRequest(selection: selection)
        } label: {
            Text(title ?? selection.label)
        }
        .accessibilityFocused($focusedPlaybackRow, equals: rowID)
        .accessibilityHint(MusicLocalized.message("Información de la obra"))
        .accessibilityAction(named: Text("Reproducir desde el principio")) {
            playbackReturnRow = rowID
            selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, fromBeginning: true)
        }
        .accessibilityAction(named: Text("Información de la obra")) {
            playbackReturnRow = rowID
            selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, informationOnly: true)
        }
        .accessibilityAction(named: Text(MusicLocalized.message(cinemaRecents.isFavorite(selection) ? "Quitar de favoritos" : "Añadir a favoritos"))) {
            cinemaRecents.toggleFavorite(selection)
        }
        .accessibilityActions {
            switch selection {
            case .tape(let film):
                if personalLibrary.downloadedProviderItem("tape-territory:" + NativeCinemaRecent.digest(film.slug)) == nil {
                    Button(nativeCinemaOwnedText(30)) {
                        playbackReturnRow = rowID
                        selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, offlineRequested: true)
                    }
                }
            case .audio(let entry):
                if entry.parts.count == 1, let part = entry.parts.first,
                   personalLibrary.downloadedProviderItem(NativeAudiocinematecaPlaybackRow.reference(entry: entry, part: part)) == nil {
                    Button(nativeCinemaOwnedText(21)) {
                        playbackReturnRow = rowID
                        selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, offlineRequested: true)
                    }
                }
            case .drive:
                Button(nativeCinemaOwnedText(33)) {
                    playbackReturnRow = rowID
                    selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, offlineRequested: true)
                }
                Button(nativeCinemaOwnedText(34)) {
                    playbackReturnRow = rowID
                    selectedPlayback = NativeCinemaPlaybackRequest(selection: selection, exportRequested: true)
                }
            default: EmptyView()
            }
        }
    }

    private struct SearchRow: Identifiable {
        enum Destination {
            case playback(NativeCinemaPlaybackSelection)
            case external(NativeArteCatalogue.Work)
        }
        let id: String
        let titles: [String]
        let destination: Destination
    }

    private var rankedSearchRows: [SearchRow] {
        var rows = tapeResults.map {
            SearchRow(id: "tape:" + $0.id, titles: [$0.title], destination: .playback(.tape($0)))
        }
        rows += movieResults.map {
            SearchRow(id: "movies:" + $0.id, titles: [$0.title], destination: .playback(.movie($0)))
        }
        rows += arteResults.map {
            SearchRow(id: "arte:" + $0.id, titles: [$0.title], destination: .external($0))
        }
        rows += driveResults.map {
            SearchRow(id: "drive:" + $0.id,
                      titles: [($0.entry.name as NSString).deletingPathExtension] + $0.path.dropFirst().map(\.name),
                      destination: .playback(.drive($0)))
        }
        rows += matchingAudiocinemateca.map {
            SearchRow(id: "audio:" + $0.id, titles: [$0.title], destination: .playback(.audio($0)))
        }
        rows += personalItems.map {
            SearchRow(id: "personal:" + $0.id.uuidString, titles: [$0.title], destination: .playback(.personal($0)))
        }
        let ranked = NativeCinemaRules.ranked(NativeCinemaRules.uniqueResults(rows, id: { $0.id }), query: searchText) { $0.titles }
        return NativeCinemaRules.preferAudioVersions(ranked, group: { row in
            guard case .playback(.drive(let hit)) = row.destination else { return nil }
            let stem = NativeCinemaRules.searchKey((hit.entry.name as NSString).deletingPathExtension)
            guard !stem.isEmpty else { return nil }
            return [hit.sourceID] + hit.path.map(\.id) + [stem]
        }, isVideo: { row in
            if case .playback(.drive(let hit)) = row.destination { return hit.entry.isVideo }
            return false
        })
    }

    @ViewBuilder private var remoteResults: some View {
        let rows = rankedSearchRows
        Section("Resultados de catálogos") {
            ForEach(rows.prefix(cinemaSearchLimit)) { row in
                switch row.destination {
                case .external(let work):
                    Link([work.title, work.year, "ARTE", MusicLocalized.message("Francés")]
                        .filter { !$0.isEmpty }.joined(separator: " — "), destination: work.address)
                        .accessibilityHint(MusicLocalized.format("Abrir plataforma original: %@", "ARTE"))
                        .accessibilityValue(Text("Reproductor externo"))
                case .playback(let selection):
                    if case .drive(let hit) = selection,
                       !NativeCinemaRules.matches(searchText, fields: [hit.entry.name]),
                       let folder = hit.path.dropFirst().reversed().first(where: { NativeCinemaRules.matches(searchText, fields: [$0.name]) }) {
                        playbackRow(selection, title: [folder.name, selection.label].joined(separator: " — "))
                    } else {
                        playbackRow(selection)
                    }
                }
            }
            if rows.count > cinemaSearchLimit {
                Text(MusicLocalized.format("Mostrando %d de %d resultados", cinemaSearchLimit, rows.count))
                    .font(.footnote)
                Button("Cargar más resultados") { cinemaSearchLimit += 50 }
            }
            if let audioCatalogueWarning {
                Text(audioCatalogueWarning).accessibilityAddTraits(.updatesFrequently)
            }
            if !unavailableSources.isEmpty {
                Text(MusicLocalized.message("Catálogos no disponibles: ") + unavailableSources.joined(separator: ", "))
            }
            if !partialSources.isEmpty {
                Text(MusicLocalized.message("Búsqueda parcial: ") + partialSources.joined(separator: ", "))
            }
            if !staleSources.isEmpty {
                Text(MusicLocalized.message("Índice anterior, pendiente de actualizar: ") + staleSources.joined(separator: ", "))
            }
            let resultCount = rows.count
            if remoteSearched {
                Text(MusicLocalized.format("Catálogos consultados correctamente: %d", consultedCatalogues))
                Text(MusicLocalized.format("Resultados: %d", resultCount)).accessibilityAddTraits(.updatesFrequently)
                if NativeCinemaRules.canDeclareEmpty(completed: remoteSearched, count: resultCount,
                    unavailable: unavailableSources.count, partial: partialSources.count, attempted: consultedCatalogues, stale: staleSources.count) {
                    Text("No se encontraron obras en los catálogos consultados.")
                } else if resultCount == 0 {
                    Text("No hay resultados confirmados. Consulta también las plataformas originales.")
                }
            }
            if !externalSearchSources.isEmpty {
                Text("Los resultados corresponden únicamente a los catálogos consultados. Las demás plataformas requieren una búsqueda externa.")
                    .font(.footnote)
            }
        }
    }

    private var matchingAudiocinemateca: [NativeAudiocinematecaCatalogueIndex.Entry] {
        let query = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty, let stamp = currentAudioStamp, stamp == audioAccountStamp else { return [] }
        let categories: [AccessibleCinemaKind: String] = [
            .film: "peliculas", .series: "series", .documentary: "documentales", .short: "cortometrajes"
        ]
        let prepared = NativeCinemaRules.PreparedQuery(query)
        let matches = audiocinematecaResults.filter { item in
            (selectedKind == .all || item.category == categories[selectedKind]) &&
            (selectedLanguage == .all || selectedLanguage == .spanish || (selectedLanguage == .spain && item.languageCode == "1") ||
             (selectedLanguage == .latino && item.languageCode == "2")) &&
            prepared.matches([item.title, item.year, item.genre, item.synopsis])
        }.sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
        return NativeCinemaRules.ranked(matches, query: query) { [$0.title] }
    }

    private var personalItems: [NativeCinemaLocalItem] {
        let query = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        let prepared = NativeCinemaRules.PreparedQuery(query)
        let matches = personalLibrary.items.filter { item in
            item.providerKey == nil && (NativeCinemaRules.permits(selectedLanguage, all: .all, actual: item.language) ||
             (selectedLanguage == .spanish && selectedLanguage.includes(item.language)))
                && NativeCinemaRules.permits(selectedKind, all: .all, actual: item.kind)
                && prepared.matches([item.title])
        }
        .sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
        return NativeCinemaRules.ranked(matches, query: query) { [$0.title] }
    }

    @MainActor private func importPersonalFiles(_ result: Result<[URL], Error>) {
        switch result {
        case .failure(let error):
            importStatus = error.localizedDescription
        case .success(let files):
            var imported = 0
            var problems: [String] = []
            let language = AccessibleCinemaLanguage.allCases[
                min(max(1, importLanguageIndex), AccessibleCinemaLanguage.allCases.count - 1)]
            let kind = AccessibleCinemaKind.allCases[
                min(max(1, importKindIndex), AccessibleCinemaKind.allCases.count - 1)]
            for file in files {
                do {
                    try personalLibrary.importAudio(from: file, language: language, kind: kind)
                    imported += 1
                } catch {
                    problems.append(file.lastPathComponent + ": " + error.localizedDescription)
                }
            }
            importStatus = MusicLocalized.format("Archivos importados: %d. Fallos: %d.", imported, problems.count)
            if let first = problems.first { importStatus += " " + first }
            UIAccessibility.post(notification: .announcement, argument: importStatus)
        }
    }

    @MainActor private func importCloudAudio(_ url: URL) throws {
        let language = AccessibleCinemaLanguage.allCases[
            min(max(1, importLanguageIndex), AccessibleCinemaLanguage.allCases.count - 1)]
        let kind = AccessibleCinemaKind.allCases[
            min(max(1, importKindIndex), AccessibleCinemaKind.allCases.count - 1)]
        let item = try personalLibrary.importAudio(from: url, language: language, kind: kind)
        importStatus = MusicLocalized.format("Archivo incorporado: %@", item.title)
    }

    @ViewBuilder private var personalRows: some View {
        if !importStatus.isEmpty {
            Text(importStatus)
                .font(.footnote)
                .accessibilityAddTraits(.updatesFrequently)
        }
        if personalItems.isEmpty {
            Text("No hay obras personales para estos filtros.")
                .font(.footnote)
                .foregroundStyle(TifloVisual.secondaryText)
        }
        ForEach(personalItems) { item in
            NavigationLink {
                NativeCinemaPersonalDetailScreen(itemID: item.id)
            } label: {
                Text(item.title)
                    .accessibilityValue(MusicLocalized.message(item.language.rawValue) + ", " + MusicLocalized.message(item.kind.rawValue))
            }
            .accessibilityAction(named: Text(MusicLocalized.message(cinemaRecents.isFavorite(.personal(item)) ? "Quitar de favoritos" : "Añadir a favoritos"))) {
                cinemaRecents.toggleFavorite(.personal(item))
            }
            .accessibilityActions {
                if item.providerKey == nil, let url = personalLibrary.fileURL(for: item) {
                    Button("Compartir") { NativeShare.present(url: url) }
                }
            }
        }
    }

    var body: some View {
        List {
            if mode == .search {
            Section("Explorar Multicines Accesibles") {
                TextField("Buscar plataformas y contenidos audiodescritos", text: $searchText)
                    .textInputAutocapitalization(.sentences)
                    .submitLabel(.search)
                    .onSubmit { resetRemoteSearch(); submittedSearch = UUID() }
                    .accessibilityHint("Busca títulos y fuentes.")
                NativeChoiceMenu(
                    title: "Idioma de audiodescripción",
                    choices: searchLanguageChoices.map { $0 == .latino ? "Español latino" : $0.rawValue },
                    selectedIndex: searchLanguageSelection
                )
                NativeChoiceMenu(
                    title: "Tipo de contenido",
                    choices: AccessibleCinemaKind.allCases.map(\.rawValue),
                    selectedIndex: $contentIndex
                )
                if !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    Button("Buscar obras") { resetRemoteSearch(); submittedSearch = UUID() }
                    if remoteSearching {
                        if searchProgress.total > 0 {
                            ProgressView(value: Double(searchProgress.completed), total: Double(searchProgress.total)) {
                                Text("Consultando catálogos…")
                            } currentValueLabel: {
                                Text(searchProgressDescription)
                            }
                            .accessibilityLabel(Text("Consultando catálogos…"))
                            .accessibilityValue(Text(searchProgressDescription))
                        } else {
                            ProgressView("Consultando catálogos…")
                        }
                        if let driveSearchProgress {
                            Text(driveSearchProgress).accessibilityAddTraits(.updatesFrequently)
                        }
                        Button("Cancelar") {
                            submittedSearch = nil
                            remoteSearching = false
                            remoteSearched = false
                            driveSearchProgress = nil
                            searchCancelled = true
                            announceSearch(MusicLocalized.message("Búsqueda cancelada. Se conservan los resultados obtenidos."))
                        }
                    } else if searchCancelled {
                        Text("Búsqueda cancelada. Se conservan los resultados obtenidos.")
                            .font(.footnote)
                    }
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)

            if remoteSearched || remoteSearching || !driveResults.isEmpty || !tapeResults.isEmpty || !movieResults.isEmpty || !arteResults.isEmpty ||
                (!searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && (!personalItems.isEmpty || !matchingAudiocinemateca.isEmpty)) { remoteResults }

            if spanishFilter && !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Section("Audiocinemateca") {
                    NavigationLink("Explorar catálogo audiodescrito") {
                        NativeAudiocinematecaBrowser(query: searchText, kind: selectedKind, language: selectedLanguage)
                    }
                }
            }


                if !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    if !remoteSearching && spanishFilter {
                        Button("Actualizar índice de Universo Audesc") {
                            resetRemoteSearch()
                            refreshDriveIndex = true
                            submittedSearch = UUID()
                        }
                    }
                    if !externalSearchSources.isEmpty {
                        NavigationLink("Buscar en plataformas externas") {
                            List {
                            Text("Estos catálogos no se consultan automáticamente. Abre la plataforma o busca el título en su web. Comprueba que la obra tenga audiodescripción.")
                                .font(.footnote)
                            if let url = combinedExternalSearchURL {
                                Link("Buscar en todas las webs de estas plataformas", destination: url)
                            }
                            ForEach(externalSearchSources) { source in
                                NavigationLink {
                                    List {
                                        if source.id == "ard" {
                                            Link("Buscar en la plataforma original", destination: URL(string: "https://www.ardmediathek.de/suche")!)

                                        }
                                        if let provider = ["tubi": "Tubi", "pluto": "Pluto", "plex-ad": "Plex"][source.id] {
                                            Link("Audio Description Project", destination: adpSearchURL(provider: provider))
                                        }
                                        if let url = providerSearchURL(source) {
                                            Link("Buscar título en la web", destination: url)
                                        }
                                        NavigationLink("Explorar catálogo audiodescrito") {
                                            NativeCinemaProviderScreen(source: source, selectedKind: selectedKind, selectedLanguage: selectedLanguage, query: searchText)
                                        }
                                    }
                                    .tifloScreenSurface()
                                    .navigationTitle(MusicLocalized.message(source.name))
                                } label: { Text(MusicLocalized.message(source.name)) }
                            }
                            }
                            .tifloScreenSurface()
                            .navigationTitle("Buscar en plataformas externas")
                        }
                    }
                    if selectedLanguage == .all || selectedLanguage == .english || selectedLanguage == .french ||
                        selectedLanguage == .german || selectedLanguage == .italian {
                        Section("Buscadores especializados") {
                            if selectedLanguage == .all || selectedLanguage == .english {
                                Link("Audio Description Project", destination: adpSearchURL())
                            }
                            if selectedLanguage == .all || selectedLanguage == .french {
                                Link("Portail de l’audiodescription", destination: frenchDiscoveryURL(freeOnly: false))
                                Link("Películas gratuitas", destination: frenchDiscoveryURL(freeOnly: true))
                            }
                            if selectedLanguage == .all || selectedLanguage == .german {
                                Link("hörfilm.info", destination: URL(string: "https://hoerfilm.info/mediatheken.html")!)
                            }
                            if selectedLanguage == .all || selectedLanguage == .italian {
                                Link("CiecandoScherzando", destination: URL(string: "https://ciecandoscherzando.it/audiodescrizioni/")!)
                            }
                        }
                    }
                    if !filtered.isEmpty {
                        Section("Plataformas") {
                            ForEach(filtered) { source in
                                NavigationLink {
                                    NativeCinemaProviderScreen(source: source, selectedKind: selectedKind, selectedLanguage: selectedLanguage, query: searchText)
                                } label: {
                                    Text(MusicLocalized.message(source.name))
                                }
                            }
                        }
                        .listRowBackground(TifloVisual.surfaceRaised)
                    }
                }
            }
            if mode == .discovery {
                NativeChoiceMenu(
                    title: "Idioma de audiodescripción",
                    choices: AccessibleCinemaLanguage.allCases.map(\.rawValue),
                    selectedIndex: $discoveryLanguageIndex
                )
            if selectedLanguage == .all || selectedLanguage == .english || selectedLanguage == .french || selectedLanguage == .german || selectedLanguage == .italian {
                Section("Dónde ver una película") {
                    if selectedLanguage == .all || selectedLanguage == .english {
                        Link("Audio Description Project", destination: URL(string: "https://adp.acb.org/adp-search")!)
                    }
                    if selectedLanguage == .all || selectedLanguage == .french {
                        Link("Portail de l’audiodescription", destination: URL(string: "https://audiodescription.culture.gouv.fr/")!)
                        Link("Películas gratuitas", destination: URL(string: "https://audiodescription.beta.gouv.fr/recherche?is_free=1")!)
                    }
                    if selectedLanguage == .all || selectedLanguage == .german {
                        Link("hörfilm.info", destination: URL(string: "https://hoerfilm.info/mediatheken.html")!)
                    }
                    if selectedLanguage == .all || selectedLanguage == .italian {
                        Link("CiecandoScherzando", destination: URL(string: "https://ciecandoscherzando.it/audiodescrizioni/")!)
                    }
                }
            }


                if selectedLanguage == .spanish || selectedLanguage == .spain || selectedLanguage == .latino || selectedLanguage == .portuguese {
                    Text("No hay fuentes para estos filtros")
                        .foregroundStyle(TifloVisual.secondaryText)
                }
            }
            if mode == .collection {
                Section("Mi colección personal") {
                    NavigationLink { NativeCinemaOwnedCollectionScreen(offlineOnly: false) } label: { Text(nativeCinemaOwnedText(0)) }
                    NavigationLink("Importar") {
                        List {
                            Section {
                Text("Añade tus propios archivos de audio o vídeo. Se conservarán en el iPhone para reproducirlos en TifloAcosta, con la última posición de escucha.")
                    .font(.footnote)
                NativeChoiceMenu(
                    title: "Idioma de los archivos que vas a importar",
                    choices: Array(AccessibleCinemaLanguage.allCases.dropFirst()).map(\.rawValue),
                    selectedIndex: Binding(
                        get: { max(0, importLanguageIndex - 1) },
                        set: { importLanguageIndex = $0 + 1 }))
                NativeChoiceMenu(
                    title: "Tipo de archivo que vas a importar",
                    choices: Array(AccessibleCinemaKind.allCases.dropFirst()).map(\.rawValue),
                    selectedIndex: Binding(
                        get: { max(0, importKindIndex - 1) },
                        set: { importKindIndex = $0 + 1 }))
                Button("Importar audio o vídeo desde Archivos") {
                    selectingPersonalFiles = true
                }
                .frame(minHeight: 44, alignment: .leading)

                                if !importStatus.isEmpty {
                                    Text(importStatus).accessibilityAddTraits(.updatesFrequently)
                                }
                            }
            Section("Nubes") {
                Text("Selecciona tus propios archivos de audio desde una nube conectada. Se importarán a tu colección personal con el idioma y el tipo elegidos arriba.")
                    .font(.footnote)
                NavigationLink("Google Drive") {
                    NativeCloudGooglePickerScreen(
                        onImport: { _ in },
                        allowCellularDownloads: true,
                        onImportValidated: { url in try importCloudAudio(url) }
                    )
                }
                NavigationLink("Dropbox") {
                    NativeCloudFolderBrowserScreen(
                        provider: .dropbox,
                        onImport: { _ in },
                        allowCellularDownloads: true,
                        onImportValidated: { url in try importCloudAudio(url) }
                    )
                }
            }
            .listRowBackground(TifloVisual.surfaceRaised)


                        }
                        .tifloScreenSurface()
                        .navigationTitle("Importar")
                        .fileImporter(
                            isPresented: $selectingPersonalFiles,
                            allowedContentTypes: [.audio, .movie],
                            allowsMultipleSelection: true
                        ) { result in
                            Task { @MainActor in importPersonalFiles(result) }
                        }
                    }
                    NativeChoiceMenu(
                        title: "Idioma de audiodescripción",
                        choices: AccessibleCinemaLanguage.allCases.map(\.rawValue),
                        selectedIndex: $collectionLanguageIndex
                    )
                    NativeChoiceMenu(
                        title: "Tipo de contenido",
                        choices: AccessibleCinemaKind.allCases.map(\.rawValue),
                        selectedIndex: $collectionContentIndex
                    )
                    personalRows
                }
                .listRowBackground(TifloVisual.surfaceRaised)
            }
        }
        .tifloScreenSurface()
        .navigationTitle(MusicLocalized.message(mode.title))
        .onChange(of: searchText) { _, _ in resetRemoteSearch() }
        .onChange(of: languageIndex) { _, _ in resetRemoteSearch() }
        .onChange(of: contentIndex) { _, _ in resetRemoteSearch() }
        .sheet(item: $selectedPlayback, onDismiss: {
            guard let rowID = playbackReturnRow else { return }
            playbackReturnRow = nil
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(350))
                guard selectedPlayback == nil else { return }
                focusedPlaybackRow = rowID
            }
        }) { request in
            NavigationStack { NativeCinemaDirectPlaybackScreen(request: request) }
        }
        .task(id: submittedSearch) {
            if let request = submittedSearch { await performRemoteSearch(request) }
        }
        .onAppear {
            guard mode == .search else { return }
            let stamp = currentAudioStamp
            if stamp != audioAccountStamp {
                audiocinematecaResults = []
                audioAccountStamp = stamp
                if submittedSearch != nil {
                    resetRemoteSearch()
                    if !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { submittedSearch = UUID() }
                }
            }
            if submittedSearch == nil {
                Task { @MainActor in
                    if let account = NativeAudiocinematecaCredentials.load(),
                       let entries = try? await NativeAudiocinematecaCache.shared.cachedEntries(account: account),
                       submittedSearch == nil,
                       let current = NativeAudiocinematecaCredentials.load(),
                       current.username == account.username, current.password == account.password {
                        audioAccountStamp = currentAudioStamp
                        audiocinematecaResults = entries
                    }
                }
            }
        }
        .onReceive(Timer.publish(every: 1, on: .main, in: .common).autoconnect()) { _ in
            personalPlayer.refresh(library: personalLibrary)
        }
        .onDisappear { personalPlayer.refresh(library: personalLibrary) }
    }
}

@MainActor
private struct NativeCinemaPersonalDetailScreen: View {
    let itemID: UUID
    @Environment(\.dismiss) private var dismiss
    @StateObject private var personalLibrary = NativeCinemaLocalLibrary.shared
    @StateObject private var personalPlayer = NativeCinemaAudioPlayer.shared
    @StateObject private var cinemaRecents = NativeCinemaRecentStore.shared
    @State private var confirmDeletion = false
    @State private var playbackStatus = ""
    @AccessibilityFocusState(for: .voiceOver) private var primaryFocused: Bool
    @State private var initialFocusSet = false

    private var item: NativeCinemaLocalItem? {
        personalLibrary.items.first { $0.id == itemID }
    }

    var body: some View {
        List {
            if let item {
                if personalPlayer.currentID == item.id, personalPlayer.playbackError == nil {
                    Section("Reproductor") {
                        Button(MusicLocalized.message(personalPlayer.playing ? "Pausar reproducción" : "Reanudar reproducción")) {
                            personalPlayer.magicToggle(library: personalLibrary)
                        }
                        .accessibilityFocused($primaryFocused)
                        if item.isVideoFile, let videoPlayer = personalPlayer.videoPlayer {
                            NativeCinemaVideoSurface(player: videoPlayer)
                                .frame(maxWidth: .infinity)
                                .frame(height: 210)
                                .accessibilityHidden(true)
                            NativeVideoCaptionControls(player: videoPlayer)
                        }
                        NativeCinemaTransportControls(player: personalPlayer, library: personalLibrary, showsPrimary: false)
                    }
                } else {
                    if personalPlayer.currentID == item.id, let playbackError = personalPlayer.playbackError {
                        Text(playbackError).accessibilityAddTraits(.updatesFrequently)
                    }
                    Button("Reproducir") {
                        playbackStatus = ""
                        do { try personalPlayer.open(item, library: personalLibrary) }
                        catch { playbackStatus = error.localizedDescription }
                    }
                    .accessibilityFocused($primaryFocused)
                }
                if item.providerKey == nil, let url = personalLibrary.fileURL(for: item) {
                    Button("Compartir") { NativeShare.present(url: url) }
                }
                if !playbackStatus.isEmpty {
                    Text(playbackStatus).accessibilityAddTraits(.updatesFrequently)
                }
                Button(MusicLocalized.message(cinemaRecents.isFavorite(.personal(item)) ? "Quitar de favoritos" : "Añadir a favoritos")) {
                    cinemaRecents.toggleFavorite(.personal(item))
                }
                NavigationLink("Información") {
                    List {
                        Text(MusicLocalized.message(item.language.rawValue))
                        Text(MusicLocalized.message(item.kind.rawValue))
                    }
                    .tifloScreenSurface()
                    .navigationTitle("Información")
                }
                Button(MusicLocalized.format("Eliminar de mi colección: %@", item.title), role: .destructive) {
                    confirmDeletion = true
                }
            } else {
                Text(NativeCinemaLocalError.missing.localizedDescription)
            }
        }
        .tifloScreenSurface()
        .navigationTitle(item?.title ?? MusicLocalized.message("Mi colección personal"))
        .task {
            guard !initialFocusSet else { return }
            initialFocusSet = true
            try? await Task.sleep(for: .milliseconds(350))
            guard !Task.isCancelled else { return }
            primaryFocused = true
        }
        .accessibilityAction(.magicTap) {
            guard personalPlayer.currentID == itemID else { return }
            personalPlayer.magicToggle(library: personalLibrary)
        }
        .confirmationDialog(
            MusicLocalized.format("¿Eliminar «%@»?", item?.title ?? ""),
            isPresented: $confirmDeletion, titleVisibility: .visible
        ) {
            Button("Eliminar archivo personal", role: .destructive) {
                guard let item else { return }
                if personalPlayer.currentID == item.id {
                    personalPlayer.pauseAndSave(library: personalLibrary)
                }
                do {
                    try personalLibrary.remove(item)
                    cinemaRecents.removeDeletedPersonal(item.id.uuidString)
                    dismiss()
                } catch { playbackStatus = error.localizedDescription }
            }
            Button("Cancelar", role: .cancel) {}
        } message: {
            Text("Se eliminará el archivo guardado en esta colección personal.")
        }
    }
}

private struct NativeCinemaPlatformsScreen: View {
    var body: some View {
        List {
            NavigationLink("Español") { NativeCinemaLanguageScreen(language: .spain) }
            NavigationLink("Inglés") { NativeCinemaLanguageScreen(language: .english) }
            NavigationLink("Francés") { NativeCinemaLanguageScreen(language: .french) }
            NavigationLink("Portugués") { NativeCinemaLanguageScreen(language: .portuguese) }
            NavigationLink("Italiano") { NativeCinemaLanguageScreen(language: .italian) }
            NavigationLink("Alemán") { NativeCinemaLanguageScreen(language: .german) }
        }
        .tifloScreenSurface()
        .navigationTitle("Plataformas")
    }
}

private struct NativeCinemaLanguageScreen: View {
    let language: AccessibleCinemaLanguage

    private var sources: [AccessibleCinemaSource] {
        AccessibleCinemaDirectory.sources.filter { source in
            let matches = language == .spain
                ? source.languages.contains(.spain) || source.languages.contains(.latino)
                : source.languages.contains(language)
            return matches && !["audesc-es", "audesc-latino"].contains(source.id)
        }
    }

    var body: some View {
        List {
            if language == .spain {
                NavigationLink("Universo Audesc") { NativeCinemaAudescScreen() }
            }
            ForEach(sources) { source in
                NavigationLink {
                    NativeCinemaProviderScreen(source: source)
                } label: {
                    Text(MusicLocalized.message(source.name))
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle(MusicLocalized.message(language == .spain ? "Español" : language.rawValue))
    }
}

private struct NativeCinemaAudescScreen: View {
    var body: some View {
        List {
            Section("Idioma de audiodescripción") {
                ForEach(AccessibleCinemaDirectory.sources.filter { ["audesc-es", "audesc-latino"].contains($0.id) }) { source in
                    NavigationLink {
                        NativeCinemaProviderScreen(source: source)
                    } label: {
                        Text(MusicLocalized.message(source.id == "audesc-es" ? "Español de España" : "Español latino"))
                    }
                }
            }
            Section("Información y agradecimientos") {
                Text("Catálogo público de Google Drive.")
                    .accessibilityIdentifier("tiflo.cinema.audesc.info")
                Text(MusicLocalized.format("Gracias a %@ por su disposición y colaboración con Multicines Accesibles.", "Alfredo Amate"))
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Universo Audesc")
    }
}

/// A provider-scoped index search. The live public folder browser is a separate route.
@MainActor
private struct NativeCinemaProviderIndexScreen: View {
    let source: AccessibleCinemaSource
    private struct SearchRequest {
        let id = UUID()
        let term: String
        let refresh: Bool
    }
    @State private var query = ""
    @State private var request: SearchRequest?
    @State private var results: [NativeCinemaDriveSearchHit] = []
    @State private var loading = false
    @State private var completed = false
    @State private var stale = false
    @State private var incomplete = false
    @State private var failure: String?
    @State private var limit = 50
    @State private var playback: NativeCinemaPlaybackRequest?
    @StateObject private var recents = NativeCinemaRecentStore.shared

    private func reset() {
        request = nil
        loading = false
        completed = false
        stale = false
        incomplete = false
        failure = nil
        results = []
        limit = 50
    }

    private func search(refresh: Bool) {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !term.isEmpty else { return }
        reset()
        loading = true
        request = SearchRequest(term: term, refresh: refresh)
    }

    var body: some View {
        List {
            Section("Explorar catálogo audiodescrito") {
                TextField("Buscar plataformas y contenidos audiodescritos", text: $query)
                    .submitLabel(.search)
                    .onSubmit { search(refresh: false) }
                Button("Buscar obras") { search(refresh: false) }
                    .disabled(loading || query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                Button("Actualizar índice de Universo Audesc") { search(refresh: true) }
                    .disabled(loading || query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if loading {
                    ProgressView("Consultando catálogos…")
                    Button("Cancelar") { request = nil; loading = false }
                }
            }
            if loading || completed || !results.isEmpty || failure != nil {
                Section("Resultados de catálogos") {
                    ForEach(results.prefix(limit)) { hit in
                        let selection = NativeCinemaPlaybackSelection.drive(hit)
                        Button { playback = NativeCinemaPlaybackRequest(selection: selection) } label: {
                            Text(selection.label)
                        }
                        .accessibilityAction(named: Text("Reproducir desde el principio")) {
                            playback = NativeCinemaPlaybackRequest(selection: selection, fromBeginning: true)
                        }
                        .accessibilityAction(named: Text(MusicLocalized.message(recents.isFavorite(selection) ? "Quitar de favoritos" : "Añadir a favoritos"))) {
                            recents.toggleFavorite(selection)
                        }
                    }
                    if results.count > limit {
                        Button("Cargar más resultados") { limit += 50 }
                    }
                    if stale {
                        Text(MusicLocalized.message("Índice anterior, pendiente de actualizar: ") + source.name)
                            .accessibilityAddTraits(.updatesFrequently)
                    }
                    if incomplete {
                        Text(MusicLocalized.message("Búsqueda parcial: ") + source.name)
                            .accessibilityAddTraits(.updatesFrequently)
                    }
                    if let failure {
                        Text(failure).accessibilityAddTraits(.updatesFrequently)
                    }
                    if completed {
                        Text(MusicLocalized.format("Resultados: %d", results.count))
                            .accessibilityAddTraits(.updatesFrequently)
                        if results.isEmpty && !stale && !incomplete && failure == nil {
                            Text("No se encontraron obras en los catálogos consultados.")
                        } else if results.isEmpty {
                            Text("No hay resultados confirmados. Consulta también las plataformas originales.")
                        }
                    }
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle(MusicLocalized.message(source.name))
        .onChange(of: query) { _, _ in reset() }
        .sheet(item: $playback) { selected in
            NavigationStack { NativeCinemaDirectPlaybackScreen(request: selected) }
        }
        .task(id: request?.id) {
            guard let active = request else { return }
            defer { if request?.id == active.id { loading = false } }
            do {
                let found = try await NativeCinemaPublicDrive().searchPublished(
                    sourceID: source.id, query: active.term, kind: .all, refresh: active.refresh
                ) { partial, _ in
                    guard !Task.isCancelled, request?.id == active.id else { return }
                    results = partial.hits
                    stale = partial.stale
                    incomplete = partial.incomplete
                }
                guard !Task.isCancelled, request?.id == active.id else { return }
                results = found.hits
                stale = found.stale
                incomplete = found.incomplete
                completed = true
            } catch {
                guard !Task.isCancelled, request?.id == active.id else { return }
                failure = (error as? NativeCinemaPublicDriveError ?? .unavailable).localizedDescription
                completed = true
            }
        }
    }
}

private struct NativeCinemaProviderScreen: View {
    let source: AccessibleCinemaSource
    var selectedKind: AccessibleCinemaKind = .all
    var selectedLanguage: AccessibleCinemaLanguage = .all
    var query: String = ""

    private var collaborator: String? {
        switch source.id {
        case "audiocinemateca": return "José Manuel Delicado"
        case "cinema-accessibile": return "Paolo Bernardini (Medialica)"
        case "tape-territory": return "Mike Bamonte"
        default: return nil
        }
    }

    var body: some View {
        List {
                        if ["audesc-es", "audesc-latino"].contains(source.id) {
                            if NativeCinemaPublicDrive.configuredKey != nil && NativeCinemaPublicDrive.publisherRoot(for: source.id) != nil {
                                    NavigationLink("Explorar catálogo audiodescrito") {
                                        NativeCinemaProviderIndexScreen(source: source)
                                    }
                                    NavigationLink("Explorar carpeta de Google Drive") {
                                        NativeCinemaPublishedDriveBrowser(
                                            sourceID: source.id,
                                            sourceName: MusicLocalized.message(source.name))
                                    }
                                    .frame(minHeight: 44, alignment: .leading)
                            } else {
                                Text(MusicLocalized.message("El catálogo público de Google Drive necesita terminar su configuración."))
                            }
                            if let originalFolder = NativeCinemaPublicDrive.originalFolderURL(
                                for: source.id) {
                                Link("Abrir carpeta original en Google Drive",
                                     destination: originalFolder)
                                    .frame(minHeight: 44, alignment: .leading)
                            }
                        }
                        if source.id == "cineaudioteca" {
                            Link("Escuchar en línea", destination: URL(string: "https://www.cineaudioteca.it/login_catalogo.php")!)
                                .frame(minHeight: 44, alignment: .leading)
                            Link("Cómo inscribirse", destination: URL(string: "https://www.cineaudioteca.it/come_iscriversi.php")!)
                                .frame(minHeight: 44, alignment: .leading)
                        }
                        if source.id == "rtp-play" {
                            Link("RTP Play", destination: URL(string: "https://www.rtp.pt/play/")!)
                                .frame(minHeight: 44, alignment: .leading)
                        }
                        if source.id == "rai-play-sound" {
                            NavigationLink("Explorar catálogo audiodescrito") {
                                NativeRaiPlaySoundScreen(kind: selectedKind)
                            }
                        }
                        if source.id == "tape-territory" {
                            NavigationLink("Explorar catálogo audiodescrito") {
                                NativeTapeTerritoryScreen()
                            }
                        }
                        if source.id == "movies-for-the-blind" {
                            NavigationLink("Explorar catálogo audiodescrito") {
                                NativeMoviesForTheBlindScreen()
                            }
                        }
                        if source.id == "audiocinemateca" {
                            NavigationLink("Entrar en Audiocinemateca") {
                                NativeAudiocinematecaBrowser(query: query, kind: selectedKind, language: selectedLanguage)
                            }
                            Link("Crear cuenta gratuita", destination: URL(string: "https://audiocinemateca.com/usuario/register")!)
                            .frame(minHeight: 44, alignment: .leading)
                        }
                        if let address = source.address, source.id != "audiocinemateca" {
                            Link(MusicLocalized.format("Abrir plataforma original: %@", MusicLocalized.message(source.name)), destination: address)
                                .font(.body.weight(.semibold))
                                .frame(minHeight: 44, alignment: .leading)
                        } else if source.address == nil && !["audesc-es", "audesc-latino"].contains(source.id) {
                            Text("Fuente pendiente de conexión segura")
                                .font(.subheadline)
                                .foregroundStyle(TifloVisual.secondaryText)
                        }

            if source.id == "audiocinemateca" {
                Section("Información y agradecimientos") {
                    Text(source.detail)
                        .accessibilityIdentifier("tiflo.cinema.audiocinemateca.info")
                    if let address = source.address {
                        Link(MusicLocalized.format("Abrir plataforma original: %@", MusicLocalized.message(source.name)), destination: address)
                    }
                    if let collaborator {
                        Text(MusicLocalized.format("Gracias a %@ por su disposición y colaboración con Multicines Accesibles.", collaborator))
                    }
                }
            } else {
                NavigationLink {
                    List {
                        Section("Sobre el acceso") {
                            Text(source.detail)
                            if let collaborator {
                                Text(MusicLocalized.format("Gracias a %@ por su disposición y colaboración con Multicines Accesibles.", collaborator))
                            }
                        }
                    }
                    .tifloScreenSurface()
                    .navigationTitle(MusicLocalized.message(collaborator == nil ? "Información" : "Información y agradecimientos"))
                } label: {
                    Text(MusicLocalized.message(collaborator == nil ? "Información" : "Información y agradecimientos"))
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle(MusicLocalized.message(source.name))
    }
}


func nativeCinemaOwnedText(_ key: Int) -> String {
    let code = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
    let index = ["es","en","fr","de","it","pt"].firstIndex(of: code) ?? 0
    return [
        ["Organizar colección personal","Organize personal collection","Organiser la collection personnelle","Persönliche Sammlung organisieren","Organizza collezione personale","Organizar coleção pessoal"],
        ["Disponibles sin conexión","Available offline","Disponibles hors ligne","Offline verfügbar","Disponibili offline","Disponíveis offline"],
        ["Importar archivos propios","Import your own files","Importer vos fichiers","Eigene Dateien importieren","Importa i tuoi file","Importar ficheiros próprios"],
        ["Importar carpeta propia","Import your own folder","Importer votre dossier","Eigenen Ordner importieren","Importa la tua cartella","Importar pasta própria"],
        ["Crear carpeta virtual","Create virtual folder","Créer un dossier virtuel","Virtuellen Ordner erstellen","Crea cartella virtuale","Criar pasta virtual"],
        ["Renombrar carpeta","Rename folder","Renommer le dossier","Ordner umbenennen","Rinomina cartella","Mudar nome da pasta"],
        ["Eliminar carpeta virtual","Remove virtual folder","Supprimer le dossier virtuel","Virtuellen Ordner entfernen","Rimuovi cartella virtuale","Remover pasta virtual"],
        ["Las obras se conservan en la colección.","Titles remain in the collection.","Les œuvres restent dans la collection.","Titel bleiben in der Sammlung.","Le opere restano nella collezione.","As obras ficam na coleção."],
        ["Mover a carpeta","Move to folder","Déplacer vers un dossier","In Ordner verschieben","Sposta nella cartella","Mover para pasta"],
        ["Sin carpeta","No folder","Sans dossier","Ohne Ordner","Senza cartella","Sem pasta"],
        ["Eliminar copia local","Delete local copy","Supprimer la copie locale","Lokale Kopie löschen","Elimina copia locale","Eliminar cópia local"],
        ["Eliminar todas las copias visibles","Delete all visible copies","Supprimer toutes les copies visibles","Alle sichtbaren Kopien löschen","Elimina tutte le copie visibili","Eliminar todas as cópias visíveis"],
        ["Se borrarán solo las copias de TifloAcosta. Los originales no se modifican. La obra activa se conserva.","Only TifloAcosta copies are deleted. Originals are unchanged. The active title is kept.","Seules les copies TifloAcosta seront supprimées. Les originaux et l’œuvre active sont conservés.","Nur TifloAcosta-Kopien werden gelöscht. Originale und aktiver Titel bleiben erhalten.","Saranno eliminate solo le copie TifloAcosta. Originali e opera attiva restano.","Só as cópias TifloAcosta serão eliminadas. Originais e obra ativa mantêm-se."],
        ["Archivos incorporados","Imported files","Fichiers importés","Importierte Dateien","File importati","Ficheiros importados"],
        ["Duplicados omitidos","Duplicates skipped","Doublons ignorés","Duplikate übersprungen","Duplicati ignorati","Duplicados ignorados"],
        ["Errores","Errors","Erreurs","Fehler","Errori","Erros"],
        ["Nombre de carpeta","Folder name","Nom du dossier","Ordnername","Nome cartella","Nome da pasta"],
        ["Todas las obras","All titles","Toutes les œuvres","Alle Titel","Tutte le opere","Todas as obras"],
        ["Copias eliminadas","Copies deleted","Copies supprimées","Gelöschte Kopien","Copie eliminate","Cópias eliminadas"],
        ["Bytes de archivos eliminados","Deleted file bytes","Octets supprimés","Gelöschte Dateibytes","Byte dei file eliminati","Bytes dos ficheiros eliminados"],
        ["Selecciona únicamente archivos que tengas derecho a conservar. Esta colección no descarga catálogos externos.","Select only files you are entitled to keep. This collection does not download external catalogues.","Sélectionnez uniquement les fichiers que vous pouvez conserver. Aucun catalogue externe n’est téléchargé.","Wähle nur Dateien, die du behalten darfst. Externe Kataloge werden nicht heruntergeladen.","Seleziona solo file che puoi conservare. Non vengono scaricati cataloghi esterni.","Seleciona apenas ficheiros que podes conservar. Não são descarregados catálogos externos."],
        ["Descargar para escuchar sin conexión","Download for offline listening","Télécharger pour écouter hors ligne","Zum Offline-Hören herunterladen","Scarica per ascoltare offline","Descarregar para ouvir offline"],
        ["Copia privada de Audiocinemateca. No redistribuir. Una descarga individual a la vez.","Private Audiocinemateca copy. Do not redistribute. One individual download at a time.","Copie privée Audiocinemateca. Ne pas redistribuer. Un téléchargement à la fois.","Private Audiocinemateca-Kopie. Nicht weitergeben. Ein Download zur Zeit.","Copia privata Audiocinemateca. Non ridistribuire. Un download alla volta.","Cópia privada Audiocinemateca. Não redistribuir. Uma descarga de cada vez."],
        ["Descargar solo por Wi-Fi","Download over Wi-Fi only","Télécharger uniquement en Wi-Fi","Nur über WLAN herunterladen","Scarica solo via Wi-Fi","Descarregar apenas por Wi-Fi"],
        ["Autorizar datos móviles esta vez","Allow mobile data this time","Autoriser les données mobiles cette fois","Mobile Daten diesmal erlauben","Consenti dati mobili questa volta","Autorizar dados móveis desta vez"],
        ["Descarga completada","Download complete","Téléchargement terminé","Download abgeschlossen","Download completato","Descarga concluída"],
        ["Ya disponible sin conexión","Already available offline","Déjà disponible hors ligne","Bereits offline verfügbar","Già disponibile offline","Já disponível offline"],
        ["Reproducir desde la nube","Play from cloud","Lire depuis le cloud","Aus der Cloud abspielen","Riproduci dal cloud","Reproduzir da nuvem"],
        ["Permitir reproducción con datos móviles","Allow playback over mobile data","Autoriser la lecture sur données mobiles","Wiedergabe über mobile Daten erlauben","Consenti riproduzione su rete mobile","Permitir reprodução com dados móveis"],
        ["Descargas oficiales de Tape Territory","Official Tape Territory downloads","Téléchargements officiels de Tape Territory","Offizielle Downloads von Tape Territory","Download ufficiali di Tape Territory","Descargas oficiais de Tape Territory"],
        ["Descargar audio audiodescrito","Download described audio","Télécharger l’audio décrit","Audiodeskription herunterladen","Scarica audio descritto","Descarregar áudio audiodescrito"],
        ["Se guardará la banda sonora audiodescrita oficial, sin vídeo, para escuchar sin conexión.","The official described soundtrack, without video, will be saved for offline listening.","La bande sonore audiodécrite officielle sera enregistrée sans vidéo.","Die offizielle audiodeskribierte Tonspur ohne Video wird gespeichert.","Verrà salvata la traccia audiodescritta ufficiale, senza video.","Será guardada a banda sonora audiodescrita oficial, sem vídeo."],
        ["Descarga directa no disponible. Utiliza las descargas oficiales del proveedor.","Direct download unavailable. Use the publisher’s official downloads.","Téléchargement direct indisponible. Utilisez les téléchargements officiels.","Direkter Download nicht verfügbar. Verwende die offiziellen Downloads.","Download diretto non disponibile. Usa i download ufficiali.","Descarga direta indisponível. Utilize as descargas oficiais."],
        ["Descargar para ver sin conexión","Download for offline playback","Télécharger pour lire hors ligne","Zur Offline-Wiedergabe herunterladen","Scarica per la riproduzione offline","Descarregar para reprodução offline"],
        ["Descargar al dispositivo","Download to device","Télécharger sur l’appareil","Auf das Gerät herunterladen","Scarica sul dispositivo","Descarregar para o dispositivo"],
        ["Se guardará una copia en TifloAcosta para uso personal sin conexión.","A copy will be saved in TifloAcosta for personal offline use.","Une copie sera enregistrée dans TifloAcosta pour un usage personnel hors ligne.","Eine Kopie wird in TifloAcosta zur persönlichen Offline-Nutzung gespeichert.","Una copia sarà salvata in TifloAcosta per uso personale offline.","Será guardada uma cópia no TifloAcosta para uso pessoal offline."],
        ["Elige dónde guardar el archivo cuando termine la descarga.","Choose where to save the file when the download finishes.","Choisissez où enregistrer le fichier à la fin du téléchargement.","Wähle nach dem Download den Speicherort der Datei.","Scegli dove salvare il file al termine del download.","Escolhe onde guardar o ficheiro quando terminar a descarga."]
    ][key][index]
}

@MainActor
private struct NativeCinemaOwnedCollectionScreen: View {
    let offlineOnly: Bool
    @ObservedObject private var library = NativeCinemaLocalLibrary.shared
    @ObservedObject private var player = NativeCinemaAudioPlayer.shared
    @ObservedObject private var favorites = NativeCinemaRecentStore.shared
    @State private var folderID: UUID?
    @State private var onlyFavorites = false
    @State private var query = ""
    @State private var selectingFiles = false
    @State private var selectingFolder = false
    @State private var importTask: Task<Void,Never>?
    @State private var status = ""
    @State private var language: AccessibleCinemaLanguage = .spain
    @State private var kind: AccessibleCinemaKind = .film
    @State private var editFolder = false
    @State private var renaming: UUID?
    @State private var folderName = ""
    @State private var deleteFolder: NativeCinemaPersonalFolder?
    @State private var movingItem: NativeCinemaLocalItem?
    @State private var deleteIDs: Set<UUID> = []
    @State private var confirmCopies = false

    private func t(_ key: Int) -> String { nativeCinemaOwnedText(key) }

    private var visible: [NativeCinemaLocalItem] {
        let membership = library.personalFolders.first(where: { $0.id == folderID })?.itemIDs
        return library.items.filter { item in
            (offlineOnly || item.providerKey == nil) && (folderID == nil || membership?.contains(item.id) == true)
                && (!onlyFavorites || favorites.isFavorite(.personal(item)))
                && (query.isEmpty || item.title.localizedCaseInsensitiveContains(query))
                && library.fileURL(for: item) != nil
        }.sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
    }

    private func run(_ operation: () throws -> Void) {
        do { try operation() } catch { status = error.localizedDescription }
    }

    private func startImport(_ result: Result<[URL],Error>, tree: Bool) {
        guard importTask == nil else { return }
        let urls: [URL]
        do { urls = try result.get() } catch { status = error.localizedDescription; return }
        let target = folderID
        let selectedLanguage = language, selectedKind = kind
        importTask = Task { @MainActor in
            var imported = 0, duplicates = 0, failures = 0
            defer { importTask = nil }
            @MainActor
            func add(_ url: URL, folder: UUID?) async throws {
                try Task.checkCancellation()
                do {
                    if try await library.importOwned(from: url, folderID: folder, language: selectedLanguage, kind: selectedKind) { imported += 1 }
                    else { duplicates += 1 }
                } catch is CancellationError { throw CancellationError() }
                catch { failures += 1 }
                status = t(13) + ": \(imported). " + t(14) + ": \(duplicates). " + t(15) + ": \(failures)"
            }
            do {
                for url in urls {
                    try Task.checkCancellation()
                    if !tree { try await add(url, folder: target); continue }
                    let scoped = url.startAccessingSecurityScopedResource()
                    defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                    let worker = Task.detached(priority: .utility) { () throws -> [(URL,String)] in
                        let keys: [URLResourceKey] = [.isRegularFileKey,.isSymbolicLinkKey]
                        guard let enumerator = FileManager.default.enumerator(at: url, includingPropertiesForKeys: keys, options: [.skipsHiddenFiles,.skipsPackageDescendants]) else { throw NativeCinemaLocalError.invalidFile }
                        var rows: [(URL,String)] = []
                        let allowed = Set(["mp3","m4a","m4b","aac","wav","aif","aiff","caf","flac","mp4","m4v","mov"])
                        for case let file as URL in enumerator {
                            try Task.checkCancellation()
                            let values = try file.resourceValues(forKeys: Set(keys))
                            if values.isSymbolicLink == true { enumerator.skipDescendants(); continue }
                            guard values.isRegularFile == true, allowed.contains(file.pathExtension.lowercased()) else { continue }
                            let rootParts = url.standardizedFileURL.pathComponents
                            let fileParts = file.deletingLastPathComponent().standardizedFileURL.pathComponents
                            guard fileParts.starts(with: rootParts) else { continue }
                            let relative = ([url.lastPathComponent] + Array(fileParts.dropFirst(rootParts.count))).joined(separator: "/")
                            rows.append((file,relative))
                            guard rows.count <= 10000 else { throw NativeCinemaLocalError.invalidFile }
                        }
                        return rows
                    }
                    let rows = try await withTaskCancellationHandler { try await worker.value } onCancel: { worker.cancel() }
                    var folders: [String:UUID] = [:]
                    for (file,path) in rows {
                        try Task.checkCancellation()
                        let destination: UUID
                        if let existing = folders[path] { destination = existing }
                        else {
                            destination = try library.createPersonalFolder(path)
                            folders[path] = destination
                        }
                        try await add(file, folder: destination)
                    }
                }
            } catch is CancellationError { status += ". " + MusicLocalized.message("Cancelar") }
            catch { status += ". " + error.localizedDescription }
            if !status.isEmpty { UIAccessibility.post(notification: .announcement, argument: status) }
        }
    }

    var body: some View {
        List {
            Section {
                if !offlineOnly { Text(t(20)) }
                if !offlineOnly {
                    let languages = Array(AccessibleCinemaLanguage.allCases.dropFirst())
                    let kinds = Array(AccessibleCinemaKind.allCases.dropFirst())
                    NativeChoiceMenu(
                        title: "Idioma de audiodescripción",
                        choices: languages.map { $0.rawValue },
                        selectedIndex: Binding(
                            get: { languages.firstIndex(of: language) ?? 0 },
                            set: { index in
                                guard languages.indices.contains(index) else { return }
                                language = languages[index]
                            }
                        )
                    )
                    NativeChoiceMenu(
                        title: "Tipo de contenido",
                        choices: kinds.map { $0.rawValue },
                        selectedIndex: Binding(
                            get: { kinds.firstIndex(of: kind) ?? 0 },
                            set: { index in
                                guard kinds.indices.contains(index) else { return }
                                kind = kinds[index]
                            }
                        )
                    )
                    Button { selectingFolder = false; selectingFiles = true } label: { Text(t(2)) }.disabled(importTask != nil)
                    Button { selectingFolder = true; selectingFiles = true } label: { Text(t(3)) }.disabled(importTask != nil)
                    NavigationLink("Google Drive") {
                        NativeCloudGooglePickerScreen(onImport: { _ in }, allowCellularDownloads: false,
                            onCinemaImport: { url in
                                _ = try await library.importOwned(from: url, folderID: folderID, language: language, kind: kind)
                            })
                    }.disabled(importTask != nil)
                    NavigationLink("Dropbox") {
                        NativeCloudFolderBrowserScreen(provider: .dropbox, onImport: { _ in }, allowCellularDownloads: false,
                            onCinemaImport: { url in
                                _ = try await library.importOwned(from: url, folderID: folderID, language: language, kind: kind)
                            })
                    }.disabled(importTask != nil)
                    Button { renaming = nil; folderName = ""; editFolder = true } label: { Text(t(4)) }.disabled(importTask != nil)
                }
                if importTask != nil {
                    ProgressView()
                    Button("Cancelar") { importTask?.cancel() }
                }
                if !status.isEmpty { Text(status).accessibilityAddTraits(.updatesFrequently) }
                Toggle("Favoritos", isOn: $onlyFavorites)
                if folderID != nil { Button { folderID = nil } label: { Text(t(17)) } }
            }
            if !offlineOnly && folderID == nil {
                ForEach(library.personalFolders) { folder in
                    Button { folderID = folder.id } label: {
                        Text(folder.name + " (\(library.items.filter { folder.itemIDs.contains($0.id) }.count))")
                    }
                    .accessibilityAction(named: Text(t(5))) { renaming = folder.id; folderName = folder.name; editFolder = true }
                    .accessibilityAction(named: Text(t(6))) { deleteFolder = folder }
                    .swipeActions(allowsFullSwipe: false) {
                        Button(role: .destructive) { deleteFolder = folder } label: { Text(t(6)) }
                        Button { renaming = folder.id; folderName = folder.name; editFolder = true } label: { Text(t(5)) }
                    }
                }
            }
            ForEach(visible) { item in
                NavigationLink { NativeCinemaPersonalDetailScreen(itemID: item.id) } label: {
                    VStack(alignment: .leading) {
                        Text(item.title)
                        if let providerKey = item.providerKey { Text(providerKey.hasPrefix("audesc:") ? "Universo Audesc" : providerKey.hasPrefix("tape-territory:") ? "Tape Territory" : "Audiocinemateca") }
                        Text(ByteCountFormatter.string(fromByteCount: library.personalSize(item), countStyle: .file))
                    }
                }
                .accessibilityAction(named: Text(MusicLocalized.message(favorites.isFavorite(.personal(item)) ? "Quitar de favoritos" : "Añadir a favoritos"))) {
                    favorites.toggleFavorite(.personal(item))
                }
                .accessibilityActions {
                    if !offlineOnly { Button(t(8)) { movingItem = item } }
                    if item.providerKey == nil, let url = library.fileURL(for: item) {
                        Button("Compartir") { NativeShare.present(url: url) }
                    }
                }
                .accessibilityAction(named: Text(t(10))) {
                    if importTask == nil && player.currentID != item.id { deleteIDs = [item.id]; confirmCopies = true }
                }
                .swipeActions(allowsFullSwipe: false) {
                    if player.currentID != item.id && importTask == nil {
                        Button(role: .destructive) { deleteIDs = [item.id]; confirmCopies = true } label: { Text(t(10)) }
                    }
                    if !offlineOnly { Button { movingItem = item } label: { Text(t(8)) } }
                }
            }
            if !visible.isEmpty {
                Button(role: .destructive) { deleteIDs = Set(visible.map(\.id)); confirmCopies = true }
                    label: { Text(t(11)) }.disabled(importTask != nil)
            }
        }
        .tifloScreenSurface()
        .navigationTitle(t(offlineOnly ? 1 : 0))
        .searchable(text: $query, prompt: "Título de la obra")
        .fileImporter(isPresented: $selectingFiles, allowedContentTypes: selectingFolder ? [.folder] : [.audio,.movie], allowsMultipleSelection: !selectingFolder) { startImport($0, tree: selectingFolder) }
        .alert(t(renaming == nil ? 4 : 5), isPresented: $editFolder) {
            TextField(t(16), text: $folderName)
            Button("Guardar") { run { if let renaming { try library.renamePersonalFolder(renaming,name: folderName) } else { _ = try library.createPersonalFolder(folderName) } } }
            Button("Cancelar", role: .cancel) {}
        }
        .confirmationDialog(t(6) + ": " + (deleteFolder?.name ?? ""), isPresented: Binding(get: { deleteFolder != nil }, set: { if !$0 { deleteFolder = nil } }), titleVisibility: .visible) {
            Button(role: .destructive) { if let folder = deleteFolder { run { try library.removePersonalFolder(folder.id) } }; deleteFolder = nil } label: { Text(t(6)) }
            Button("Cancelar", role: .cancel) { deleteFolder = nil }
        } message: { Text(t(7)) }
        .confirmationDialog(t(8), isPresented: Binding(get: { movingItem != nil }, set: { if !$0 { movingItem = nil } }), titleVisibility: .visible) {
            Button { if let item = movingItem { run { try library.movePersonalItem(item.id, folderID: nil) } }; movingItem = nil } label: { Text(t(9)) }
            ForEach(library.personalFolders) { folder in
                Button(folder.name) { if let item = movingItem { run { try library.movePersonalItem(item.id, folderID: folder.id) } }; movingItem = nil }
            }
            Button("Cancelar", role: .cancel) { movingItem = nil }
        }
        .confirmationDialog(t(10) + ": \(deleteIDs.count)", isPresented: $confirmCopies, titleVisibility: .visible) {
            Button(role: .destructive) {
                let value = library.removeOwnedCopies(deleteIDs)
                status = t(18) + ": \(value.removed). " + t(19) + ": \(value.bytes). " + t(15) + ": \(value.failed)"
                deleteIDs = []
                UIAccessibility.post(notification: .announcement, argument: status)
            } label: { Text(t(10)) }
            Button("Cancelar", role: .cancel) { deleteIDs = [] }
        } message: { Text(t(12)) }
    }
}
