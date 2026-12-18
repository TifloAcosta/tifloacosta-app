import SwiftUI
import AVFoundation
import Foundation

// Only an internal diagnostic screen until approved samples and device tests exist.
enum ReaderNeuralCopy {
    static func text(_ index: Int, language: String) -> String {
        let translations: [String: [String]] = ["es":["Catálogo de voces neuronales","Catálogo en evaluación. Ninguna voz nueva está habilitada para leer o descargar.","Idioma y variante","Todos los idiomas","Sin muestra autorizada","Escuchar muestra generada por IA","Detener muestra","Volver","No se pudo cargar el catálogo.","Ruta no compatible con este sistema","Compatibilidad pendiente de validar","Tamaño de referencia","Paquete completo","Archivos de diagnóstico","Modelo y voces; faltan componentes","Solo modelo principal","Tamaño pendiente de confirmar","Preparando muestra","Reproduciendo muestra","No se pudo reproducir la muestra","Voces registradas"],"en":["Neural voice catalog","Catalog under evaluation. No new voice is enabled for reading or downloading.","Language and variant","All languages","No approved sample","Listen to AI-generated sample","Stop sample","Back","Could not load catalog.","Runtime route not compatible with this system","Compatibility awaiting validation","Reference size","Complete bundle","Diagnostic assets","Model and voices; other components excluded","Main model only","Size awaiting confirmation","Preparing sample","Playing sample","Could not play sample","Registered voices"],"pt":["Catálogo de vozes neurais","Catálogo em avaliação. Nenhuma voz nova está disponível para leitura ou download.","Idioma e variante","Todos os idiomas","Sem amostra autorizada","Ouvir amostra gerada por IA","Parar amostra","Voltar","Não foi possível carregar o catálogo.","Runtime incompatível com este sistema","Compatibilidade por validar","Tamanho de referência","Pacote completo","Ficheiros de diagnóstico","Modelo e vozes; faltam componentes","Apenas modelo principal","Tamanho por confirmar","A preparar amostra","A reproduzir amostra","Não foi possível reproduzir a amostra","Vozes registadas"],"fr":["Catalogue de voix neuronales","Catalogue en cours d’évaluation. Aucune nouvelle voix n’est disponible pour la lecture ou le téléchargement.","Langue et variante","Toutes les langues","Aucun extrait autorisé","Écouter un extrait généré par IA","Arrêter l’extrait","Retour","Impossible de charger le catalogue.","Moteur incompatible avec ce système","Compatibilité à valider","Taille de référence","Ensemble complet","Fichiers de diagnostic","Modèle et voix ; autres composants exclus","Modèle principal uniquement","Taille à confirmer","Préparation de l’extrait","Lecture de l’extrait","Impossible de lire l’extrait","Voix répertoriées"],"de":["Katalog neuronaler Stimmen","Katalog in Prüfung. Keine neue Stimme ist zum Lesen oder Herunterladen verfügbar.","Sprache und Variante","Alle Sprachen","Keine freigegebene Hörprobe","KI-generierte Hörprobe anhören","Hörprobe stoppen","Zurück","Katalog konnte nicht geladen werden.","Laufzeit nicht mit diesem System kompatibel","Kompatibilität noch zu prüfen","Referenzgröße","Vollständiges Paket","Diagnosedateien","Modell und Stimmen; weitere Komponenten fehlen","Nur Hauptmodell","Größe noch zu bestätigen","Hörprobe wird vorbereitet","Hörprobe wird abgespielt","Hörprobe konnte nicht abgespielt werden","Erfasste Stimmen"],"it":["Catalogo di voci neurali","Catalogo in valutazione. Nessuna nuova voce è disponibile per lettura o download.","Lingua e variante","Tutte le lingue","Nessun campione autorizzato","Ascolta campione generato dall’IA","Interrompi campione","Indietro","Impossibile caricare il catalogo.","Motore non compatibile con questo sistema","Compatibilità da convalidare","Dimensione di riferimento","Pacchetto completo","File diagnostici","Modello e voci; mancano altri componenti","Solo modello principale","Dimensione da confermare","Preparazione del campione","Riproduzione del campione","Impossibile riprodurre il campione","Voci registrate"]]
        return (translations[language] ?? translations["es"]!)[index]
    }
}
private final class ReaderNeuralNoRedirect: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}
@MainActor private final class ReaderNeuralPreviewPlayer: ObservableObject {
    @Published private(set) var status: Int? = nil
    @Published private(set) var activeVoice: String? = nil
    private var task: Task<Void, Never>?
    private var player: AVAudioPlayer?
    private var generation = UUID()
    func stop() {
        generation = UUID()
        task?.cancel(); task = nil
        player?.stop(); player = nil
        activeVoice = nil; status = nil
    }
    func play(catalog: ReaderNeuralCatalog, voice: ReaderNeuralCatalog.Voice, before: () -> Void) {
        guard let sample = catalog.approvedPreview(voice), let url = URL(string: sample.url),
              catalog.voices.contains(where: { $0.id == voice.id && $0.preview?.sha256 == sample.sha256 })
        else { return }
        stop(); before()
        let current = generation
        activeVoice = voice.id; status = 17
        task = Task {
            let configuration = URLSessionConfiguration.ephemeral
            configuration.httpShouldSetCookies = false
            configuration.httpCookieStorage = nil
            configuration.urlCredentialStorage = nil
            configuration.urlCache = nil
            configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
            configuration.timeoutIntervalForRequest = 8
            configuration.timeoutIntervalForResource = 20
            let session = URLSession(configuration: configuration, delegate: ReaderNeuralNoRedirect(), delegateQueue: nil)
            defer { session.invalidateAndCancel() }
            do {
                var request = URLRequest(url: url)
                request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
                let (stream,response) = try await session.bytes(for: request)
                guard let http = response as? HTTPURLResponse, http.statusCode == 200,
                      response.url == url,
                      response.mimeType?.lowercased() == sample.mimeType,
                      http.value(forHTTPHeaderField: "Content-Encoding").map({ $0.lowercased() == "identity" }) ?? true,
                      response.expectedContentLength < 0 || response.expectedContentLength == Int64(sample.bytes)
                else { throw URLError(.badServerResponse) }
                var bytes = Data()
                bytes.reserveCapacity(sample.bytes)
                for try await byte in stream {
                    try Task.checkCancellation()
                    guard bytes.count < sample.bytes else { throw URLError(.dataLengthExceedsMaximum) }
                    bytes.append(byte)
                }
                try Task.checkCancellation()
                guard generation == current, catalog.verifySample(bytes, for: voice) else { throw URLError(.cannotDecodeContentData) }
                let candidate = try AVAudioPlayer(data: bytes)
                guard candidate.duration > 0, candidate.duration <= ReaderNeuralCatalog.maxPreviewSeconds,
                      abs(candidate.duration - sample.durationSeconds) <= max(0.25, sample.durationSeconds * 0.1)
                else { throw URLError(.cannotDecodeContentData) }
                guard candidate.prepareToPlay(), candidate.play() else { throw URLError(.cannotDecodeContentData) }
                player = candidate; status = 18
                while candidate.isPlaying {
                    try await Task.sleep(for: .milliseconds(150))
                }
                if generation == current { stop() }
            } catch {
                if generation == current && !Task.isCancelled {
                    player?.stop(); player = nil; activeVoice = nil; status = 19
                }
            }
        }
    }
}
struct ReaderNeuralCatalogScreen: View {
    @AccessibilityFocusState private var titleFocused: Bool
    @AccessibilityFocusState private var focusedEngineID: String?
    @State private var catalog: ReaderNeuralCatalog?
    @State private var selectedEngineID: String?
    @State private var lastEngineID: String?
    @StateObject private var installer=ReaderNeuralInstallController.shared
    private var language: String { NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)) }
    private func tr(_ index: Int) -> String { ReaderNeuralCopy.text(index, language: language) }

    var body: some View {
        List {
            Text(verbatim: tr(0)).font(.headline).accessibilityAddTraits(.isHeader).accessibilityFocused($titleFocused)
            ReaderNeuralNotices(language:language)
            if installer.approved.isEmpty { Text(verbatim: tr(1)) }
            else if let summary=installer.maintenance {
                ReaderNeuralStorageControls(summary:summary,language:language,
                    enabled:installer.selected==nil && !installer.maintenanceBusy,
                    message:installer.maintenanceMessage,onCleanup:installer.cleanupUnused)
            }
            if let catalog {
                ForEach(catalog.engines) { engine in
                    Button {
                        lastEngineID = engine.id
                        selectedEngineID = engine.id
                    } label: { Text(verbatim: engine.name) }
                    .accessibilityIdentifier("tiflo.reader.neural.engine." + engine.id)
                    .accessibilityFocused($focusedEngineID, equals: engine.id)
                }
            } else { Text(verbatim: tr(8)) }
        }
        .navigationTitle(Text(verbatim: tr(0)))
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $selectedEngineID) { id in
            if let catalog, let engine = catalog.engines.first(where: { $0.id == id }) {
                ReaderNeuralEngineScreen(catalog: catalog, engine: engine)
            }
        }
        .onAppear {
            installer.refresh()
            if let url = Bundle.main.url(forResource: "reader-neural-voice-catalog", withExtension: "json"),
               let data = try? Data(contentsOf: url) { catalog = try? ReaderNeuralCatalog.decode(data) }
        }
        .task(id: selectedEngineID) {
            guard selectedEngineID == nil else { return }
            do { try await Task.sleep(for: .milliseconds(450)) } catch { return }
            guard !Task.isCancelled, selectedEngineID == nil else { return }
            if let lastEngineID { focusedEngineID = lastEngineID }
            else { titleFocused = true }
        }
    }
}

private struct ReaderNeuralEngineScreen: View {
    let catalog: ReaderNeuralCatalog
    let engine: ReaderNeuralCatalog.Engine
    @Environment(\.scenePhase) private var scenePhase
    @AccessibilityFocusState private var titleFocused: Bool
    @State private var filter = ""
    #if TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_SAFE_PUBLIC_18
    @State private var showSupertonicTerms = false
    @State private var supertonicAccepted = ReaderNeuralSupertonicTerms.accepted()
    #endif
    @StateObject private var preview = ReaderNeuralPreviewPlayer()
    @StateObject private var installer=ReaderNeuralInstallController.shared
    private var language: String { NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)) }
    private func tr(_ index: Int) -> String { ReaderNeuralCopy.text(index, language: language) }
    private var locale: Locale { Locale(identifier: language) }
    private func languageLabel(_ code: String) -> String { locale.localizedString(forIdentifier: code) ?? code }
    private var filters: [String] {
        let values = catalog.voices.filter { $0.engine == engine.id }.map(\.locale)
        return Set(values + values.compactMap { $0.split(separator: "-").first.map(String.init) }).sorted {
            languageLabel($0).localizedCompare(languageLabel($1)) == .orderedAscending
        }
    }
    private func sizeLabel(_ engine: ReaderNeuralCatalog.Engine) -> String {
        guard let model = engine.model else { return tr(16) }
        let size = ByteCountFormatter.string(fromByteCount: model.bytes, countStyle: .file)
        let scope = ["bundle":12,"diagnostic-assets":13,"model-and-voice-assets-excludes-frontend-runtime":14,"q8-main-model-only":15][model.scope] ?? 16
        return tr(11) + ": " + size + ". " + tr(scope)
    }
    var body: some View {
        List {
            Text(verbatim: engine.name).font(.headline).accessibilityAddTraits(.isHeader).accessibilityFocused($titleFocused)
            let engineVoices = catalog.voices.filter { $0.engine == engine.id }
            let voices = catalog.filtered(filter).filter { $0.engine == engine.id }
            let tags = [""] + filters
            NativeChoiceMenu(
                title: tr(2),
                choices: tags.map { $0.isEmpty ? tr(3) : languageLabel($0) },
                selectedIndex: Binding(
                    get: { tags.firstIndex(of: filter) ?? 0 },
                    set: { index in
                        guard tags.indices.contains(index) else { return }
                        filter = tags[index]
                    }
                )
            )
            Text(verbatim: tr(20) + ": " + String(voices.count))
            if let status = preview.status { Text(verbatim: tr(status)).accessibilityAddTraits(.updatesFrequently) }
            // The same voice-row button changes from Listen to Stop.
            Section {
                Text(verbatim: sizeLabel(engine))
                #if TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_SAFE_PUBLIC_18
                if engine.id == "supertonic3" && !supertonicAccepted {
                    Button { showSupertonicTerms = true } label: {
                        Text(verbatim: ReaderNeuralSupertonicAgreement.copy(0,language))
                    }
                    Text(verbatim: ReaderNeuralSupertonicAgreement.copy(1,language))
                }
                #endif
                if case .incompatibleRoute = catalog.compatibility(engine, iosMajor: ProcessInfo.processInfo.operatingSystemVersion.majorVersion) {
                    Text(verbatim: tr(9))
                } else if !engineVoices.contains(where: { installer.approved.contains($0.id) }) {
                    Text(verbatim: tr(10))
                }
                ForEach(voices) { voice in
                    let name = voice.providerVoice + ", " + languageLabel(voice.locale)
                    VStack(alignment: .leading) {
                        Text(verbatim: name)
                        if installer.approved.contains(voice.id),let state=installer.states[voice.id] {
                            ReaderNeuralInstallControls(state:state,language:language,actionsEnabled:!installer.maintenanceBusy && (installer.selected==nil || installer.selected==voice.id)) { action in
                                #if TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_SAFE_PUBLIC_18
                                if ReaderNeuralSupertonicTerms.applies(voice.id),
                                   [.download,.resume,.retry].contains(action),
                                   !ReaderNeuralSupertonicTerms.accepted() {
                                    showSupertonicTerms = true
                                    return
                                }
                                #endif
                                installer.perform(voice.id,action)
                            }
                        } else if !installer.approved.contains(voice.id) {
                            Text(verbatim: ReaderNeuralInstallPresentation.status(.init(phase: .blocked),language: language))
                        }
                        if catalog.approvedPreview(voice) != nil {
                            Button {
                                if preview.activeVoice == voice.id { preview.stop() }
                                else { preview.play(catalog: catalog, voice: voice) { NativeReaderPlaybackBridge.pauseActiveReader?() } }
                            } label: { Text(verbatim: tr(preview.activeVoice == voice.id ? 6 : 5) + ": " + name) }
                        } else { Text(verbatim: tr(4)).font(.caption) }
                    }
                }
            }
        }
        .navigationTitle(Text(verbatim: engine.name))
        .navigationBarTitleDisplayMode(.inline)
        #if TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_SAFE_PUBLIC_18
        .sheet(isPresented:$showSupertonicTerms) {
            ReaderNeuralSupertonicAgreement(language:language) {
                supertonicAccepted = ReaderNeuralSupertonicTerms.accepted()
            }
        }
        #endif
        .onAppear { installer.refresh() }
        .task {
            try? await Task.sleep(for: .milliseconds(200))
            if !Task.isCancelled { titleFocused = true }
        }
        .onChange(of: filter) { _,_ in preview.stop() }
        .onChange(of: scenePhase) { _, phase in if phase != .active { preview.stop();installer.pauseOnExit() } }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { _ in preview.stop() }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.routeChangeNotification)) { note in
            if let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
               AVAudioSession.RouteChangeReason(rawValue: raw) == .oldDeviceUnavailable { preview.stop() }
        }
        .onDisappear { preview.stop();installer.pauseOnExit() }
    }
}

// A confirmed snapshot is passed back to the serialized worker for revalidation.
private struct ReaderNeuralStorageControls:View {
    let summary:ReaderNeuralRemovalOwner.Summary
    let language:String
    let enabled:Bool
    let message:Int?
    let onCleanup:(Set<String>)->Void
    @State private var confirmed=Set<String>()
    @State private var showConfirmation=false
    private func tr(_ index:Int)->String {ReaderNeuralInstallPresentation.maintenanceText(index,language:language)}
    var body:some View {
        VStack(alignment:.leading) {
            Text(verbatim:tr(0)).accessibilityAddTraits(.isHeader)
            Text(verbatim:ReaderNeuralInstallPresentation.maintenanceSize(1,bytes:summary.occupied,language:language))
            Text(verbatim:ReaderNeuralInstallPresentation.maintenanceSize(2,bytes:summary.reclaimable,language:language))
            if enabled && !summary.candidates.isEmpty {
                Button {confirmed=summary.candidates;showConfirmation=true} label:{Text(verbatim:tr(3))}
            }
            if let message {Text(verbatim:tr(message))}
        }
        .confirmationDialog(Text(verbatim:tr(4)),isPresented:$showConfirmation,titleVisibility:.visible) {
            Button(role:.destructive) {
                if enabled && confirmed==summary.candidates {onCleanup(confirmed)}
            } label:{Text(verbatim:tr(3))}
            Button(role:.cancel) {} label:{Text(verbatim:ReaderNeuralInstallPresentation.text(18,language:language))}
        } message:{Text(verbatim:tr(5))}
    }
}

// Reusable native menu. No actions are offered for a blocked voice.
struct ReaderNeuralInstallControls: View {
    let state: ReaderNeuralInstallPresentation.State
    let language: String
    var actionsEnabled:Bool=true
    let onAction: (ReaderNeuralInstallPresentation.Action) -> Void
    @State private var confirmRemove = false
    private func tr(_ index: Int) -> String { ReaderNeuralInstallPresentation.text(index,language:language) }
    var body: some View {
        VStack(alignment:.leading) {
            Text(verbatim:tr(0)).accessibilityAddTraits(.isHeader)
            Text(verbatim:ReaderNeuralInstallPresentation.status(state,language:language)+(ReaderNeuralInstallPresentation.progressText(state,language:language).map { " · "+$0 } ?? ""))
            if let space=ReaderNeuralInstallPresentation.storageText(state.storage,language:language) { Text(verbatim:space) }
            if actionsEnabled && !state.actions.isEmpty {
                Menu {
                    ForEach(state.actions,id: \.self) { action in
                        Button {
                            if action == .remove { confirmRemove = true }
                            else if state.actions.contains(action) { onAction(action) }
                        } label: { Text(verbatim:tr(9+action.rawValue)) }
                    }
                } label: { Text(verbatim:tr(15)) }
            }
        }
        .confirmationDialog(Text(verbatim:tr(16)),isPresented:$confirmRemove,titleVisibility:.visible) {
            Button(role:.destructive) {
                if actionsEnabled && state.actions.contains(.remove) { onAction(.remove) }
            } label: { Text(verbatim:tr(19)) }
            Button(role:.cancel) {} label: { Text(verbatim:tr(18)) }
        } message: { Text(verbatim:tr(17)) }
        .onChange(of:state.phase) { _,_ in if !state.actions.contains(.remove) { confirmRemove=false } }
    }
}


#if TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_SAFE_PUBLIC_18
// Readable local original license and deliberate, model-specific acceptance.
// Other engines are not gated; declining does not change any existing voice.
private struct ReaderNeuralSupertonicAgreement: View {
    let language: String
    let onAccept: () -> Void
    @Environment(\.dismiss) private var dismiss
    @AccessibilityFocusState private var headingFocused: Bool
    private let terms = ReaderNeuralSupertonicTerms.checkedText()

    static func copy(_ i:Int,_ language:String)->String {
        let v:[String:[String]]=[
            "es":["Condiciones de uso de Supertonic","Antes de instalar o utilizar estas voces, debes aceptar su licencia, incluidas las restricciones de los apartados 4, 5 y anexo A. El audio es generado por inteligencia artificial; debes indicarlo al difundirlo.","He leído y acepto las condiciones de uso","Cancelar","No se puede verificar la licencia original."],
            "en":["Supertonic terms of use","Before installing or using these voices, you must accept their license, including the restrictions in sections 4, 5 and Attachment A. The audio is AI-generated; disclose this when sharing it.","I have read and accept the terms of use","Cancel","The original license could not be verified."],
            "pt":["Condições de utilização do Supertonic","Antes de instalar ou usar estas vozes, deve aceitar a licença, incluindo as restrições dos pontos 4, 5 e anexo A. O áudio é gerado por inteligência artificial; indique-o ao divulgá-lo.","Li e aceito as condições de utilização","Cancelar","Não foi possível verificar a licença original."],
            "fr":["Conditions d’utilisation de Supertonic","Avant d’installer ou d’utiliser ces voix, vous devez accepter leur licence, notamment les restrictions des sections 4, 5 et de l’annexe A. Le son est généré par intelligence artificielle ; signalez-le lors de sa diffusion.","J’ai lu et j’accepte les conditions d’utilisation","Annuler","Impossible de vérifier la licence originale."],
            "de":["Nutzungsbedingungen für Supertonic","Vor der Installation oder Nutzung dieser Stimmen müssen Sie deren Lizenz einschließlich der Einschränkungen in den Abschnitten 4, 5 und Anhang A akzeptieren. Das Audio ist KI-generiert; weisen Sie bei der Veröffentlichung darauf hin.","Ich habe die Nutzungsbedingungen gelesen und akzeptiere sie","Abbrechen","Die ursprüngliche Lizenz konnte nicht überprüft werden."],
            "it":["Condizioni d’uso di Supertonic","Prima di installare o usare queste voci, devi accettare la licenza, incluse le restrizioni delle sezioni 4, 5 e dell’allegato A. L’audio è generato dall’intelligenza artificiale; dichiaralo quando lo diffondi.","Ho letto e accetto le condizioni d’uso","Annulla","Impossibile verificare la licenza originale."]
        ]
        return (v[language] ?? v["es"]!)[i]
    }
    var body: some View {
        NavigationStack {
            VStack(alignment:.leading) {
                ScrollView {
                    VStack(alignment:.leading,spacing:12) {
                        Text(verbatim:Self.copy(0,language)).font(.headline)
                            .accessibilityAddTraits(.isHeader).accessibilityFocused($headingFocused)
                        Text(verbatim:Self.copy(1,language))
                        if let terms {
                            ForEach(Array(terms.components(separatedBy:"\n\n").enumerated()),id:\.offset) { _,paragraph in
                                Text(verbatim:paragraph)
                            }
                        } else { Text(verbatim:Self.copy(4,language)) }
                    }.frame(maxWidth:.infinity,alignment:.leading).padding()
                }
                if terms != nil {
                    Button {
                        guard ReaderNeuralSupertonicTerms.accept() else{return}
                        onAccept();dismiss()
                    } label: { Text(verbatim:Self.copy(2,language)) }
                    .buttonStyle(.borderedProminent).padding(.horizontal)
                }
                Button(role:.cancel) { dismiss() } label:{Text(verbatim:Self.copy(3,language))}
                    .padding()
            }
            .navigationTitle(Text(verbatim:Self.copy(0,language)))
            .task { headingFocused = true }
        }
    }
}
#endif
