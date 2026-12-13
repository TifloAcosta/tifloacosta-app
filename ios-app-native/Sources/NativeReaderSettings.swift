import SwiftUI
import AVFoundation
import UIKit

/// Voice-specific, opt-in adjustments. Voices without a saved profile keep
/// their natural pace, pitch and punctuation. An unsaved draft has no effect.
struct NativeReaderVoiceProfile: Codable, Equatable {
    var speedIndex: Int
    var pitchIndex: Int
    var pauseStyle: Int
    var pauseSeconds: [Double]
    // Optional for backwards compatibility with saved voice profiles.
    // The default 1.0 preserves the original volume of existing users.
    var volume: Float? = nil

    static let natural = Self(speedIndex: NativeReaderSpeedOptions.storedIndex(for: 5),
        pitchIndex: 2, pauseStyle: 0, pauseSeconds: [0.15, 0.25, 0.25, 0.40, 0.60])
}

enum NativeReaderVoiceProfileStore {
    private static let prefix = "native-reader-voice-profile-"
    private static let migratedKey = "native-reader-voice-profiles-migrated-v1"

    private static func key(_ voiceIdentifier: String) -> String {
        prefix + (voiceIdentifier.isEmpty ? "system-default" : voiceIdentifier)
    }

    /// Respect existing users' voice adjustments by assigning old global
    /// values to the voice that was selected before this version.
    private static func migrateIfNeeded(_ defaults: UserDefaults = .standard) {
        guard !defaults.bool(forKey: migratedKey) else { return }
        let oldSpeed = defaults.object(forKey: "native-reading-speed-index") as? Int ?? 2
        let oldPitch = defaults.object(forKey: "native-reading-pitch-index") as? Int ?? 2
        let oldStyle = defaults.integer(forKey: "native-reading-pause-style")
        if oldSpeed != 2 || oldPitch != 2 || oldStyle != 0 {
            let previousVoice = defaults.string(forKey: "native-reading-voice-id") ?? ""
            if defaults.data(forKey: key(previousVoice)) == nil {
                let names = ["comma", "semicolon", "colon", "sentence", "paragraph"]
                let durations = zip(names, NativeReaderVoiceProfile.natural.pauseSeconds).map { item in
                    let (name, fallback) = item
                    return defaults.object(forKey: "native-reading-pause-" + name) == nil
                        ? fallback : defaults.double(forKey: "native-reading-pause-" + name)
                }
                let profile = NativeReaderVoiceProfile(speedIndex: oldSpeed, pitchIndex: oldPitch,
                    pauseStyle: oldStyle, pauseSeconds: durations)
                if let bytes = try? JSONEncoder().encode(profile) {
                    defaults.set(bytes, forKey: key(previousVoice))
                }
            }
        }
        defaults.set(true, forKey: migratedKey)
    }

    static func load(for voiceIdentifier: String) -> NativeReaderVoiceProfile? {
        migrateIfNeeded()
        guard let data = UserDefaults.standard.data(forKey: key(voiceIdentifier)) else { return nil }
        return try? JSONDecoder().decode(NativeReaderVoiceProfile.self, from: data)
    }

    static func save(_ profile: NativeReaderVoiceProfile, for voiceIdentifier: String) {
        migrateIfNeeded()
        guard let data = try? JSONEncoder().encode(profile) else { return }
        UserDefaults.standard.set(data, forKey: key(voiceIdentifier))
    }

    /// Export decoded voice profiles only; never export the defaults domain.
    static func backupProfiles(defaults: UserDefaults = .standard) throws -> [String: NativeReaderVoiceProfile] {
        var result: [String: NativeReaderVoiceProfile] = [:]
        for (key, value) in defaults.dictionaryRepresentation() where key.hasPrefix(prefix) {
            let identifier = String(key.dropFirst(prefix.count))
            guard !identifier.isEmpty, identifier.utf8.count <= 512,
                  let data = value as? Data, data.count <= 65_536 else {
                throw CocoaError(.fileReadCorruptFile)
            }
            let profile = try JSONDecoder().decode(NativeReaderVoiceProfile.self, from: data)
            guard profile.pauseSeconds.count == 5,
                  profile.pauseSeconds.allSatisfy({ $0.isFinite && $0 >= 0 }),
                  profile.volume.map({ $0.isFinite && $0 >= 0 && $0 <= 1 }) ?? true else {
                throw CocoaError(.fileReadCorruptFile)
            }
            result[identifier] = profile
        }
        return result
    }


    /// Preserve all existing profiles. Do not trigger legacy migration during
    /// preparation, and never write any value outside the profile namespace.
    static func prepareBackupProfiles(_ profiles: [String: NativeReaderVoiceProfile],
                                      defaults: UserDefaults = .standard, recovery: NativeBackupRecoveryBuilder? = nil) throws
        -> (omittedKeys: [String], apply: () throws -> Void, rollback: () throws -> Void) {
        var updates: [String: Data] = [:]
        var omitted = [String]()
        for (identifier, profile) in profiles {
            guard !identifier.isEmpty, identifier.utf8.count <= 512,
                  !identifier.unicodeScalars.contains(where: { CharacterSet.controlCharacters.contains($0) }),
                  NativeBackupPersonalDataValidation.validVoiceProfile(profile) else {
                omitted.append("voice-profile:" + identifier)
                continue
            }
            let storage = key(identifier)
            // Exclude the reserved migration marker and preserve old profiles.
            guard storage != migratedKey else {
                omitted.append("voice-profile:" + identifier)
                continue
            }
            if defaults.object(forKey: storage) == nil {
                updates[storage] = try JSONEncoder().encode(profile)
            } else {
                recovery?.recordPreserved(section: "preferences", kind: "voice-profile", identifiers: [identifier])
            }
        }
        let before = NativeBackupDefaultsBeforeState(defaults: defaults, keys: Array(updates.keys), recovery: recovery)
        let staged = updates
        return (omitted.sorted(), {
            for (key, bytes) in staged { defaults.set(bytes, forKey: key) }
        }, { before.restore() })
    }

    static func remove(for voiceIdentifier: String) {
        migrateIfNeeded()
        UserDefaults.standard.removeObject(forKey: key(voiceIdentifier))
    }
}

@MainActor
private final class NativeReaderVoicePreview: ObservableObject {
    private let synthesizer = AVSpeechSynthesizer()

    func listen(voiceIdentifier: String, profile: NativeReaderVoiceProfile) {
        synthesizer.stopSpeaking(at: .immediate)
        let sample = "Hola, esta es una prueba de lectura. ¿Te gusta el resultado? "
            + "Hay pausas: después de dos puntos; y también de una coma.\nAhora sigue el párrafo."
        for segment in NativeReaderPauseProfile.segments(sample, profile: profile) {
            let utterance = AVSpeechUtterance(string: segment.text)
            utterance.voice = voiceIdentifier.isEmpty ? nil : AVSpeechSynthesisVoice(identifier: voiceIdentifier)
            utterance.rate = min(AVSpeechUtteranceMaximumSpeechRate,
                max(AVSpeechUtteranceMinimumSpeechRate,
                    AVSpeechUtteranceDefaultSpeechRate * Float(
                        NativeReaderSpeedOptions.rate(for: profile.speedIndex))))
            utterance.pitchMultiplier = [0.8, 0.9, 1.0, 1.1, 1.2][max(0, min(4, profile.pitchIndex))]
            utterance.volume = max(0, min(1, profile.volume ?? 1))
            utterance.postUtteranceDelay = segment.delay
            synthesizer.speak(utterance)
        }
    }

    func stop() { synthesizer.stopSpeaking(at: .immediate) }
}

struct NativeReaderVoiceCustomizationControls: View {
    let voiceIdentifier: String
    @State private var draft = NativeReaderVoiceProfile.natural
    @StateObject private var preview = NativeReaderVoicePreview()
    @State private var feedback = ""

    private let pauseNames = ["Pausa después de coma", "Pausa después de punto y coma",
        "Pausa después de dos puntos", "Pausa después de punto, interrogación o exclamación",
        "Pausa después de salto de párrafo"]
    private var pauseChoices: [String] { (0...30).map { MusicLocalized.format("%.2f segundos", Double($0) * 0.05) } }

    private func load() {
        preview.stop()
        draft = NativeReaderVoiceProfileStore.load(for: voiceIdentifier) ?? .natural
        feedback = ""
    }

    var body: some View {
        NativeChoiceMenu(title: "Velocidad de voz", choices: NativeReaderSpeedOptions.choices,
            selectedIndex: Binding(
                get: { NativeReaderSpeedOptions.choiceIndex(for: draft.speedIndex) },
                set: { draft.speedIndex = NativeReaderSpeedOptions.storedIndex(for: $0) }))
        NativeChoiceMenu(title: "Tono de lectura",
            choices: ["Más grave", "Grave", "Normal", "Agudo", "Más agudo"],
            selectedIndex: $draft.pitchIndex)
        // Adjust the selected TifloLector voice, never the iPhone or VoiceOver.
        NativeChoiceMenu(title: "Volumen de esta voz",
            choices: (0...20).map { MusicLocalized.format("%d por ciento", $0 * 5) },
            selectedIndex: Binding(
                get: { max(0, min(20, Int(((draft.volume ?? 1) * 20).rounded()))) },
                set: { draft.volume = Float($0) / 20 }
            ))
        NativeChoiceMenu(title: "Pausas por puntuación",
            choices: ["Normal", "Mayor", "Expresiva", "Personalizadas"],
            selectedIndex: $draft.pauseStyle)
        if draft.pauseStyle == 3 {
            ForEach(0..<pauseNames.count, id: \.self) { index in
                NativeChoiceMenu(title: pauseNames[index], choices: pauseChoices,
                    selectedIndex: Binding(
                        get: { max(0, min(30, Int((draft.pauseSeconds[index] / 0.05).rounded()))) },
                        set: { draft.pauseSeconds[index] = Double($0) * 0.05 }))
            }
        }
        Button("Escuchar muestra") {
            preview.listen(voiceIdentifier: voiceIdentifier, profile: draft)
        }
        Button("Detener muestra") { preview.stop() }
        Button("Guardar cambios de esta voz") {
            NativeReaderVoiceProfileStore.save(draft, for: voiceIdentifier)
            feedback = "Cambios guardados exclusivamente para esta voz."
        }
        Button("Descartar cambios") { load() }
        Button("Restablecer voz natural") {
            NativeReaderVoiceProfileStore.remove(for: voiceIdentifier)
            load()
            feedback = "Esta voz utiliza de nuevo sus ajustes naturales."
        }
        if !feedback.isEmpty {
            Text(LocalizedStringKey(feedback)).accessibilityAddTraits(.updatesFrequently)
        }
        Text("La muestra utiliza los cambios provisionales. Las demás voces no se modifican.")
            .font(.footnote)
        .onAppear { load() }
        .onChange(of: voiceIdentifier) { _, _ in load() }
        .onDisappear { preview.stop() }
    }
}

/// Pausas añadidas entre fragmentos del sintetizador del sistema, en segundos.
/// El perfil Normal conserva la puntuación natural propia de cada voz.
enum NativeReaderPauseProfile {
    struct Segment {
        let text: String
        let delay: TimeInterval
    }

    static func duration(for sign: Character, settings: UserDefaults = .standard) -> TimeInterval {
        let style = settings.integer(forKey: "native-reading-pause-style")
        guard style != 0 else { return 0 }
        let key: String
        switch sign {
        case ",": key = "comma"
        case ";": key = "semicolon"
        case ":": key = "colon"
        case ".", "!", "?": key = "sentence"
        case "\n": key = "paragraph"
        default: return 0
        }
        let major: [String: Double] = [
            "comma": 0.18, "semicolon": 0.28, "colon": 0.28,
            "sentence": 0.48, "paragraph": 0.65
        ]
        let expressive: [String: Double] = [
            "comma": 0.32, "semicolon": 0.48, "colon": 0.48,
            "sentence": 0.80, "paragraph": 1.10
        ]
        if style == 1 { return major[key] ?? 0 }
        if style == 2 { return expressive[key] ?? 0 }
        let storageKey = "native-reading-pause-" + key
        // @AppStorage defaults are not necessarily present in UserDefaults
        // before the user first opens the controls.
        let defaultValues: [String: Double] = [
            "comma": 0.15, "semicolon": 0.25, "colon": 0.25,
            "sentence": 0.40, "paragraph": 0.60
        ]
        let configured = settings.object(forKey: storageKey) == nil
            ? (defaultValues[key] ?? 0) : settings.double(forKey: storageKey)
        return min(1.5, max(0, configured))
    }

    static func duration(for sign: Character, profile: NativeReaderVoiceProfile) -> TimeInterval {
        guard profile.pauseStyle != 0 else { return 0 }
        let index: Int
        switch sign {
        case ",": index = 0
        case ";": index = 1
        case ":": index = 2
        case ".", "!", "?": index = 3
        case "\n": index = 4
        default: return 0
        }
        if profile.pauseStyle == 1 { return [0.18, 0.28, 0.28, 0.48, 0.65][index] }
        if profile.pauseStyle == 2 { return [0.32, 0.48, 0.48, 0.80, 1.10][index] }
        guard profile.pauseSeconds.indices.contains(index) else { return 0 }
        return min(1.5, max(0, profile.pauseSeconds[index]))
    }

    static func segments(_ text: String, voiceIdentifier: String) -> [Segment] {
        let profile = NativeReaderVoiceProfileStore.load(for: voiceIdentifier) ?? .natural
        return segments(text, profile: profile)
    }

    static func segments(_ text: String, profile: NativeReaderVoiceProfile) -> [Segment] {
        var parts: [Segment] = []
        var buffer = ""
        for character in text {
            buffer.append(character)
            let delay = duration(for: character, profile: profile)
            if delay > 0 || ",;:.!?\n".contains(character) {
                parts.append(Segment(text: buffer, delay: delay))
                buffer = ""
            }
        }
        if !buffer.isEmpty { parts.append(Segment(text: buffer, delay: 0)) }
        if parts.isEmpty { parts.append(Segment(text: text, delay: 0)) }
        return parts
    }

    static func segments(_ text: String, settings: UserDefaults = .standard) -> [Segment] {
        var parts: [Segment] = []
        var buffer = ""
        for character in text {
            buffer.append(character)
            let delay = duration(for: character, settings: settings)
            // Preserve sentence boundaries even in Normal mode, so a live
            // speed, pitch or voice change applies to the next sentence.
            if delay > 0 || ",;:.!?\n".contains(character) {
                parts.append(Segment(text: buffer, delay: delay))
                buffer = ""
            }
        }
        if !buffer.isEmpty { parts.append(Segment(text: buffer, delay: 0)) }
        if parts.isEmpty { parts.append(Segment(text: text, delay: 0)) }
        return parts
    }
}

/// Las versiones anteriores guardaban índices 0–4 para 0,75; 0,90; 1; 1,25; 1,50.
/// Los nuevos índices se guardan como 100 + posición para no reinterpretar libros existentes.
enum NativeReaderSpeedOptions {
    static let rates: [Double] = (15...30).map { Double($0) / 20.0 }
    static var choices: [String] { rates.map { rate in
        abs(rate - 1.0) < 0.001 ? MusicLocalized.message("Normal, 1,00 veces") :
            MusicLocalized.format("%.2f veces", rate)
    } }
    private static let legacyRates: [Double] = [0.75, 0.9, 1.0, 1.25, 1.5]
    static func rate(for stored: Int) -> Double {
        if stored >= 100 {
            return rates[max(0, min(rates.count - 1, stored - 100))]
        }
        return legacyRates[max(0, min(legacyRates.count - 1, stored))]
    }
    static func choiceIndex(for stored: Int) -> Int {
        if stored >= 100 { return max(0, min(rates.count - 1, stored - 100)) }
        let old = rate(for: stored)
        return rates.firstIndex(where: { abs($0 - old) < 0.001 }) ?? 5
    }
    static func storedIndex(for choice: Int) -> Int {
        100 + max(0, min(rates.count - 1, choice))
    }
}

/// Controles ajustables con VoiceOver, sin introducir números mediante teclado.
struct NativeReaderPunctuationControls: View {
    @AppStorage("native-reading-pause-style") private var style = 0
    @AppStorage("native-reading-pause-comma") private var comma = 0.15
    @AppStorage("native-reading-pause-semicolon") private var semicolon = 0.25
    @AppStorage("native-reading-pause-colon") private var colon = 0.25
    @AppStorage("native-reading-pause-sentence") private var sentence = 0.4
    @AppStorage("native-reading-pause-paragraph") private var paragraph = 0.6

    private var choices: [String] { (0...30).map {
        MusicLocalized.format("%.2f segundos", Double($0) * 0.05)
    } }

    private func selection(_ value: Binding<Double>) -> Binding<Int> {
        Binding(
            get: { max(0, min(30, Int((value.wrappedValue / 0.05).rounded()))) },
            set: { value.wrappedValue = Double($0) * 0.05 }
        )
    }

    var body: some View {
        NativeChoiceMenu(
            title: "Pausas por puntuación",
            choices: ["Normal", "Mayor", "Expresiva", "Personalizadas"],
            selectedIndex: $style
        )
        if style == 3 {
            NativeChoiceMenu(title: "Pausa después de coma",
                                   choices: choices, selectedIndex: selection($comma))
            NativeChoiceMenu(title: "Pausa después de punto y coma",
                                   choices: choices, selectedIndex: selection($semicolon))
            NativeChoiceMenu(title: "Pausa después de dos puntos",
                                   choices: choices, selectedIndex: selection($colon))
            NativeChoiceMenu(title: "Pausa después de punto, interrogación o exclamación",
                                   choices: choices, selectedIndex: selection($sentence))
            NativeChoiceMenu(title: "Pausa después de salto de párrafo",
                                   choices: choices, selectedIndex: selection($paragraph))
        }
    }
}

/// VoiceOver-adjustable output level of one generated voice only.
struct NativeReaderGeneratedVoiceVolumeControls: View {
    let engine: Int
    let voice: String
    @State private var level = 20

    private func reload() {
        level = NativeReaderGeneratedVoiceVolume.level(engine: engine, voice: voice)
    }

    var body: some View {
        NativeChoiceMenu(title: "Volumen de esta voz",
            choices: (0...20).map { MusicLocalized.format("%d por ciento", $0 * 5) },
            selectedIndex: Binding(
                get: { level },
                set: { value in
                    let adjusted = max(0, min(20, value))
                    level = adjusted
                    NativeReaderGeneratedVoiceVolume.setLevel(
                        adjusted, engine: engine, voice: voice)
                }
            ))
        .onAppear { reload() }
        .onChange(of: voice) { _, _ in reload() }
        .onChange(of: engine) { _, _ in reload() }
    }
}

/// Reusable VoiceOver-adjustable controls. A document can supply independent
/// bindings; the general settings keep using the existing AppStorage keys.
struct NativeReaderAudioControls: View {
    @AppStorage("native-reading-speed-index") private var generalSpeed = 2
    @AppStorage("native-reading-pitch-index") private var generalPitch = 2
    @AppStorage("native-reading-voice-id") private var generalVoiceID = ""
    @AppStorage("native-reader-reading-engine") private var readingEngine = 0
    @AppStorage("native-reader-gemini-voice") private var geminiVoice = "Kore"
    @AppStorage("native-reader-gemini-validated-3.8-flash-tts") private var geminiValidated = false
    @AppStorage("native-reader-phonon-voice") private var phononVoice = ""
    let speedSelection: Binding<Int>?
    let readingEngineSelection: Binding<Int>?
    let geminiVoiceSelection: Binding<String>?
    let phononVoiceSelection: Binding<String>?
    let pitchSelection: Binding<Int>?
    let voiceSelection: Binding<String>?
    let allowVoiceDownloads: Bool
    let neuralBookID:UUID?
    @State private var neuralActive=false
    @State private var filterIndex = 0
    @State private var systemVoices: [AVSpeechSynthesisVoice] = []
    @State private var showVoiceHelp = false
    @State private var personalVoiceStatus = AVSpeechSynthesizer.personalVoiceAuthorizationStatus

    init(speedSelection: Binding<Int>? = nil, pitchSelection: Binding<Int>? = nil,
         voiceSelection: Binding<String>? = nil,
         readingEngineSelection: Binding<Int>? = nil,
         geminiVoiceSelection: Binding<String>? = nil,
         phononVoiceSelection: Binding<String>? = nil,
         allowVoiceDownloads: Bool = true, neuralBookID:UUID? = nil) {
        self.speedSelection = speedSelection
        self.pitchSelection = pitchSelection
        self.voiceSelection = voiceSelection
        self.readingEngineSelection = readingEngineSelection
        self.geminiVoiceSelection = geminiVoiceSelection
        self.phononVoiceSelection = phononVoiceSelection
        self.allowVoiceDownloads = allowVoiceDownloads
        self.neuralBookID = neuralBookID
    }

    private var selectedVoiceID: String { voiceSelection?.wrappedValue ?? generalVoiceID }
    private var chosenEngine: Int {
        let saved = readingEngineSelection?.wrappedValue ?? readingEngine
        return availableEngines.contains(where: { $0.id == saved }) ? saved : 0
    }
    private var chosenGeminiVoice: String { geminiVoiceSelection?.wrappedValue ?? geminiVoice }
    private var chosenPhononVoice: String { phononVoiceSelection?.wrappedValue ?? phononVoice }
    private var availableEngines: [(id: Int, title: String)] {
        var engines: [(id: Int, title: String)] = [(0, "Voces del sistema")]
        if geminiValidated && NativeVoiceCredentialStore.hasKey("gemini") {
            engines.append((1, "Gemini"))
        }
        if NativePhononRuntime.isUsable { engines.append((2, "Phonon")) }
        return engines
    }
    private var availableEngineSelection: Binding<Int> {
        let storage = readingEngineSelection ?? $readingEngine
        return Binding(
            get: { availableEngines.firstIndex(where: { $0.id == storage.wrappedValue }) ?? 0 },
            set: { index in
                guard availableEngines.indices.contains(index) else { return }
                storage.wrappedValue = availableEngines[index].id
            }
        )
    }
    private var speedChoiceBinding: Binding<Int> {
        let storage = speedSelection ?? $generalSpeed
        return Binding(
            get: { NativeReaderSpeedOptions.choiceIndex(for: storage.wrappedValue) },
            set: { storage.wrappedValue = NativeReaderSpeedOptions.storedIndex(for: $0) }
        )
    }

    private var voices: [AVSpeechSynthesisVoice] {
        switch filterIndex {
        case 1: return systemVoices.filter { $0.language.lowercased().hasPrefix("es") }
        case 2: return systemVoices.filter { $0.language.lowercased().hasPrefix("en") }
        default: return systemVoices
        }
    }

    private var voiceChoices: [String] {
        ["Predeterminada del sistema"] + voices.map { voice in
            let language = Locale(identifier: NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)))
                .localizedString(forIdentifier: voice.language) ?? voice.language
            let quality = MusicLocalized.message(voice.voiceTraits.contains(.isPersonalVoice) ? "Voz personal" :
                (voice.quality == .enhanced ? "mejorada" : "estándar"))
            return "\(voice.name), \(language), \(quality)"
        }
    }

    private var selectedVoiceIndex: Binding<Int> {
        Binding(
            get: {
                guard let index = voices.firstIndex(where: { $0.identifier == selectedVoiceID }) else {
                    return 0
                }
                return index + 1
            },
            set: { index in
                let identifier = index > 0 && voices.indices.contains(index - 1)
                    ? voices[index - 1].identifier : ""
                if let voiceSelection { voiceSelection.wrappedValue = identifier }
                else { generalVoiceID = identifier }
            }
        )
    }

    private func refreshVoices() {
        systemVoices = AVSpeechSynthesisVoice.speechVoices().sorted {
            if $0.language != $1.language { return $0.language < $1.language }
            return $0.name.localizedStandardCompare($1.name) == .orderedAscending
        }
    }

    var body: some View {
        ReaderNeuralVoiceSelectionControls(book:neuralBookID,neuralActive:$neuralActive)
        if !neuralActive {
        NativeChoiceMenu(
            title: readingEngineSelection == nil ? "Motor de lectura predeterminado" : "Motor de lectura de esta obra",
            choices: availableEngines.map { $0.title },
            selectedIndex: availableEngineSelection
        )
        if !geminiValidated || !NativeVoiceCredentialStore.hasKey("gemini") {
            if NativeVoiceCredentialStore.hasKey("gemini") {
                Text(verbatim:NativeGeminiStatusCopy.text(0))
            }
            NavigationLink {
                NativeReaderExternalVoiceDetailScreen(provider:.gemini)
            } label: {
                Text(verbatim:NativeGeminiStatusCopy.text(9))
            }
        }
        if chosenEngine == 1 {
            if NativeVoiceCredentialStore.hasKey("gemini") {
                NativeChoiceMenu(
                    title: geminiVoiceSelection == nil ? "Voz Gemini predeterminada" : "Voz Gemini de esta obra",
                    choices: NativeGeminiSpeech.voices,
                    selectedIndex: Binding(
                        get: { NativeGeminiSpeech.voices.firstIndex(of: chosenGeminiVoice) ?? 0 },
                        set: { (geminiVoiceSelection ?? $geminiVoice).wrappedValue = NativeGeminiSpeech.voices[$0] }
                    )
                )
            } else {
                Text("Gemini necesita una clave API guardada en Motores externos antes de reproducir.")
                    .font(.footnote)
            }
        } else if chosenEngine == 2 {
            if !NativePhononRuntime.isUsable {
                Text("Configura Phonon en Motores externos antes de utilizarlo.")
            }
        }
        if chosenEngine == 1 || chosenEngine == 2 {
            NativeReaderGeneratedVoiceVolumeControls(
                engine: chosenEngine,
                voice: chosenEngine == 1 ? chosenGeminiVoice : chosenPhononVoice)
        }
        if chosenEngine == 0 {
        if speedSelection != nil || pitchSelection != nil {
            // Existing per-book overrides remain available for books that
            // already have their own reading preferences.
            NativeChoiceMenu(title: "Velocidad específica del documento",
                choices: NativeReaderSpeedOptions.choices, selectedIndex: speedChoiceBinding)
            NativeChoiceMenu(title: "Tono específico del documento",
                choices: ["Más grave", "Grave", "Normal", "Agudo", "Más agudo"],
                selectedIndex: pitchSelection ?? $generalPitch)
        }
        NativeChoiceMenu(
            title: "Mostrar voces",
            choices: ["Todos los idiomas", "Español", "Inglés"],
            selectedIndex: $filterIndex
        )
        NativeChoiceMenu(
            title: "Voz del sistema",
            choices: voiceChoices,
            selectedIndex: selectedVoiceIndex
        )
        .onAppear {
            personalVoiceStatus = AVSpeechSynthesizer.personalVoiceAuthorizationStatus
            refreshVoices()
        }
        .onReceive(NotificationCenter.default.publisher(for: AVSpeechSynthesizer.availableVoicesDidChangeNotification)) { _ in
            refreshVoices()
        }
        NativeReaderVoiceCustomizationControls(voiceIdentifier: selectedVoiceID)
        }
        if allowVoiceDownloads && chosenEngine == 0 {
            if personalVoiceStatus == .notDetermined {
                Button("Permitir mi Voz personal") {
                    Task {
                        personalVoiceStatus = await AVSpeechSynthesizer.requestPersonalVoiceAuthorization()
                        refreshVoices()
                    }
                }
                .accessibilityHint("Solicita permiso al sistema para utilizar una Voz personal ya creada.")
            } else if personalVoiceStatus == .denied {
                Text("Voz personal no autorizada. El permiso puede cambiarse en Ajustes del iPhone.")
            } else if personalVoiceStatus == .unsupported {
                Text("Este dispositivo no admite el uso de Voz personal en TifloLector.")
            }
            Button("Cómo instalar más voces del sistema") { showVoiceHelp = true }
                .accessibilityHint("Indica dónde descargar voces adicionales de iOS.")
                .alert("Buscar más voces", isPresented: $showVoiceHelp) {
                    Button("Entendido", role: .cancel) {}
                } message: {
                    Text("Abre Ajustes del iPhone, Accesibilidad, Contenido leído, Voces. Descarga las voces deseadas y vuelve al lector. Después entra de nuevo en Audio para actualizar la lista.")
                }
        }
        // Voice list is refreshed when this control group appears.
        }
    }
}


struct NativeReaderVisualControls: View {
    @AppStorage("native-reading-text-size") private var generalTextSize = 20.0
    @AppStorage("native-reading-line-spacing-index") private var generalSpacing = 0
    @AppStorage("native-reading-strong-text") private var generalStrongText = false

    let textSizeSelection: Binding<Double>?
    let spacingSelection: Binding<Int>?
    let strongTextSelection: Binding<Bool>?

    init(textSizeSelection: Binding<Double>? = nil, spacingSelection: Binding<Int>? = nil,
         strongTextSelection: Binding<Bool>? = nil) {
        self.textSizeSelection = textSizeSelection
        self.spacingSelection = spacingSelection
        self.strongTextSelection = strongTextSelection
    }

    private var textSizeBinding: Binding<Double> { textSizeSelection ?? $generalTextSize }
    private var strongTextBinding: Binding<Bool> { strongTextSelection ?? $generalStrongText }

    var body: some View {
        NativeChoiceMenu(
            title: "Tamaño de letra",
            choices: stride(from: 14, through: 40, by: 2).map { "\($0) puntos" },
            selectedIndex: Binding(
                get: { max(0, min(13, Int((textSizeBinding.wrappedValue - 14) / 2))) },
                set: { textSizeBinding.wrappedValue = Double(14 + $0 * 2) }
            )
        )
        NativeChoiceMenu(
            title: "Espacio entre líneas",
            choices: ["Normal", "Cómodo", "Amplio"],
            selectedIndex: spacingSelection ?? $generalSpacing
        )
        NativeChoiceMenu(
            title: "Texto reforzado",
            choices: ["Desactivado", "Activado"],
            selectedIndex: Binding(
                get: { strongTextBinding.wrappedValue ? 1 : 0 },
                set: { strongTextBinding.wrappedValue = $0 == 1 }
            )
        )
    }
}

// Preview catalog is safe independently of model installation approval.
private struct NativeReaderNeuralCatalogLink: View {
    var body: some View {
        NavigationLink {
            ReaderNeuralCatalogScreen()
        } label: {
            Text(verbatim: ReaderNeuralCopy.text(0, language: NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))))
        }
        .accessibilityIdentifier("tiflo.reader.neural.catalog")
    }
}

struct NativeReaderAudioSettingsScreen: View {
    var body: some View {
        List {
            Section("Audio y voces del sistema") { NativeReaderAudioControls() }
            NativeReaderNeuralCatalogLink()
        }
        .tifloScreenSurface()
        .navigationTitle("Audio y voces")
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct NativeReaderVisualSettingsScreen: View {
    var body: some View {
        List {
            Section("Presentación del documento") { NativeReaderVisualControls() }
        }
        .tifloScreenSurface()
        .navigationTitle("Ajustes visuales")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Only real, supported decoders are described as available.
struct NativeReaderSupportedFormatsScreen: View {
    var body: some View {
        List {
            ForEach(NativeReaderFormats.supportedFormatGroups) { group in
                Section(LocalizedStringKey(group.title)) { Text(LocalizedStringKey(group.details)) }
            }
            Section("Formatos antiguos") {
                Text("PPS, PPT y XLS todavía necesitan recuperar su conversión a texto accesible. Para las presentaciones y hojas modernas se admiten PPTX y XLSX.")
            }
        }
        .tifloScreenSurface()
        .navigationTitle("Formatos de lectura")
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct NativeReaderDocumentAudioControls: View {
    let document: NativeReadingDocument
    @EnvironmentObject private var library: NativeReaderLibrary
    @AppStorage("native-reading-speed-index") private var defaultSpeed = 2
    @AppStorage("native-reading-pitch-index") private var defaultPitch = 2
    @AppStorage("native-reading-voice-id") private var defaultVoiceID = ""
    @AppStorage("native-reader-reading-engine") private var defaultReadingEngine = 0
    @AppStorage("native-reader-gemini-voice") private var defaultGeminiVoice = "Kore"
    @AppStorage("native-reader-phonon-voice") private var defaultPhononVoice = ""

    var body: some View {
        NativeReaderAudioControls(
            speedSelection: Binding(
                get: { library.latest(document).readerPreferences?.speedIndex ?? defaultSpeed },
                set: { value in library.updatePreferences(document) { $0.speedIndex = value } }
            ),
            pitchSelection: Binding(
                get: { library.latest(document).readerPreferences?.pitchIndex ?? defaultPitch },
                set: { value in library.updatePreferences(document) { $0.pitchIndex = value } }
            ),
            voiceSelection: Binding(
                get: { library.latest(document).readerPreferences?.voiceID ?? defaultVoiceID },
                set: { value in library.updatePreferences(document) { $0.voiceID = value } }
            ),
            readingEngineSelection: Binding(
                get: { library.latest(document).readerPreferences?.readingEngineIndex ?? defaultReadingEngine },
                set: { value in library.updatePreferences(document) { $0.readingEngineIndex = value } }
            ),
            geminiVoiceSelection: Binding(
                get: { library.latest(document).readerPreferences?.geminiVoiceID ?? defaultGeminiVoice },
                set: { value in library.updatePreferences(document) { $0.geminiVoiceID = value } }
            ),
            phononVoiceSelection: Binding(
                get: { library.latest(document).readerPreferences?.phononVoiceID ?? defaultPhononVoice },
                set: { value in library.updatePreferences(document) { $0.phononVoiceID = value } }
            ),
            allowVoiceDownloads: false, neuralBookID: document.id
        )
    }
}

struct NativeReaderDocumentVisualControls: View {
    let document: NativeReadingDocument
    @EnvironmentObject private var library: NativeReaderLibrary
    @AppStorage("native-reading-text-size") private var defaultTextSize = 20.0
    @AppStorage("native-reading-line-spacing-index") private var defaultSpacing = 0
    @AppStorage("native-reading-strong-text") private var defaultStrongText = false

    var body: some View {
        NativeReaderVisualControls(
            textSizeSelection: Binding(
                get: { library.latest(document).readerPreferences?.textSize ?? defaultTextSize },
                set: { value in library.updatePreferences(document) { $0.textSize = value } }
            ),
            spacingSelection: Binding(
                get: { library.latest(document).readerPreferences?.lineSpacingIndex ?? defaultSpacing },
                set: { value in library.updatePreferences(document) { $0.lineSpacingIndex = value } }
            ),
            strongTextSelection: Binding(
                get: { library.latest(document).readerPreferences?.strongText ?? defaultStrongText },
                set: { value in library.updatePreferences(document) { $0.strongText = value } }
            )
        )
    }
}

struct NativeReaderDocumentAudioSettingsScreen: View {
    let document: NativeReadingDocument
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List { Section("Audio de esta obra") {
                NativeReaderDocumentAudioControls(document: document)
            }}
            .tifloScreenSurface()
            .navigationTitle("Audio")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("Cerrar") { dismiss() } }
        }
    }
}

struct NativeReaderDocumentVisualSettingsScreen: View {
    let document: NativeReadingDocument
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List { Section("Presentación de esta obra") {
                NativeReaderDocumentVisualControls(document: document)
            }}
            .tifloScreenSurface()
            .navigationTitle("Visual")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("Cerrar") { dismiss() } }
        }
    }
}

struct NativeReaderDocumentSettingsScreen: View {
    let document: NativeReadingDocument
    @EnvironmentObject private var library: NativeReaderLibrary
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                NavigationLink("Audio y voz") {
                    List { Section("Audio de esta obra") {
                        NativeReaderDocumentAudioControls(document: document)
                    }}.tifloScreenSurface().navigationTitle("Audio")
                }
                NavigationLink("Ajustes visuales") {
                    List { Section("Presentación de esta obra") {
                        NativeReaderDocumentVisualControls(document: document)
                    }}.tifloScreenSurface().navigationTitle("Visual")
                }
                Text("Estos ajustes se guardan para esta obra. Las demás seguirán los ajustes generales.")
                    .font(.footnote)
                Button("Usar ajustes generales en esta obra") {
                    library.resetPreferences(document)
                }
                .accessibilityHint("Borra solamente las preferencias de audio y visuales de esta obra; conserva su contenido, posición y marcas.")
            }
            .tifloScreenSurface()
            .navigationTitle("Ajustes del documento")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("Cerrar") { dismiss() } }
        }
    }
}

struct NativeReaderBrailleControls: View {
    @AppStorage("native-reader-navigation-unit") private var navigationUnit = 0
    @AppStorage("native-reader-braille-initial-text-focus") private var brailleFocusText = true
    @State private var showManualBrailleSettingsHelp = false

    var body: some View {
        Text("Lectura braille continua activada")
            .font(.footnote)
        Toggle("Foco inicial en el texto", isOn: $brailleFocusText)
        NativeChoiceMenu(
            title: "Unidad de navegación en braille",
            choices: ["Bloque", "Párrafo", "Frase", "Página", "Encabezado"],
            selectedIndex: $navigationUnit
        )
        Button("Cómo configurar el braille") {
            showManualBrailleSettingsHelp = true
        }
        .accessibilityIdentifier("tiflo.reader.braille.help")
        .accessibilityHint("Muestra la ruta para llegar a los ajustes de braille.")
        .alert("Ajustes de braille de VoiceOver", isPresented: $showManualBrailleSettingsHelp) {
            Button("Cerrar", role: .cancel) {}
        } message: {
            Text("Abre Ajustes > Accesibilidad > VoiceOver > Braille.")
        }
    }
}

func nativePauseBookmarkText(_ key: Int) -> String {
    let code = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
    let index = ["es","en","fr","de","it","pt"].firstIndex(of: code) ?? 0
    return [
        ["Crear marca automática al pausar","Create automatic pause bookmark","Créer un signet automatique en pause","Automatisches Pausenlesezeichen erstellen","Crea segnalibro automatico in pausa","Criar marcador automático ao pausar"],
        ["La posición de lectura se guarda siempre, aunque desactives la marca.","Reading position is always saved, even when the bookmark is disabled.","La position de lecture reste enregistrée même sans signet.","Die Leseposition wird auch ohne Lesezeichen gespeichert.","La posizione di lettura viene sempre salvata, anche senza segnalibro.","A posição de leitura é sempre guardada, mesmo sem marcador."]
    ][key][index]
}

struct NativeReaderSettingsScreen: View {
    @AppStorage("native-reader-pause-bookmark-v1") private var pauseBookmark = true
    @AppStorage("native-reader-navigation-unit") private var navigationUnit = 0
    @AppStorage("native-reader-presentation-mode") private var presentationMode = 0


    var body: some View {
        List {
            NavigationLink("Modo de lectura") {
                List {
                        NativeChoiceMenu(
                            title: "Modo de lectura",
                            choices: ["Voz", "Visual", "Braille"],
                            selectedIndex: $presentationMode
                        )
                        .accessibilityIdentifier("tiflo.reader.presentation.mode")
                    if presentationMode == 0 {
                        NativeReaderAudioControls()
                    } else if presentationMode == 1 {
                        NativeReaderVisualControls()
                    } else {
                        NativeReaderBrailleControls()
                    }
                }
                .tifloScreenSurface()
                // The first adjustable row already identifies this screen.
                // Keep native back navigation, without duplicating its label
                // as either a navigation title or a custom toolbar element.
                .navigationTitle("")
                .navigationBarTitleDisplayMode(.inline)
            }
            .accessibilityIdentifier("tiflo.reader.presentation.settings")
            NativeReaderNeuralCatalogLink()
            NavigationLink("Motores externos") { NativeReaderExternalVoiceSettingsScreen() }
                .accessibilityHint("Prepara Gemini o Phonon antes de seleccionarlos para leer.")
            NavigationLink("Creación rápida de marcas") { NativeQuickBookmarkHelpScreen() }
            Toggle(nativePauseBookmarkText(0), isOn: $pauseBookmark)
            Text(nativePauseBookmarkText(1)).font(.footnote)
            NavigationLink("Sonidos y avisos") {
                List {
                    Section("Confirmaciones de TifloLector") {
                        NativeReaderFeedbackControls()
                    }
                }
                .tifloScreenSurface()
                .navigationTitle("Sonidos y avisos")
            }
            NavigationLink("OCR y reconocimiento") { NativeReaderOCRSettingsScreen() }
            NavigationLink("Navegación y avances") {
                List {
                    Section {
                        NativeChoiceMenu(
                            title: "Unidad de avance",
                            choices: ["Bloque", "Párrafo", "Frase", "Página", "Encabezado"],
                            selectedIndex: $navigationUnit
                        )
                    }
                }
                .tifloScreenSurface()
                .navigationTitle("Navegación y avances")
            }
            NavigationLink("Formatos de lectura") { NativeReaderSupportedFormatsScreen() }
        }
        .tifloScreenSurface()
        .navigationTitle("Ajustes de TifloLector")
        .navigationBarTitleDisplayMode(.inline)
    }
}
