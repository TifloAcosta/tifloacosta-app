import Foundation
import AVFoundation
import Combine

#if canImport(PhononTTS)
import PhononTTS

/// Optional iOS 18+ native Phonon adapter, linked only by the dedicated
/// Phonon development project. Existing iOS 17 users keep the ordinary build.
@available(iOS 18.0, *)
@MainActor
final class NativePhononDriver {
    static let shared = NativePhononDriver()
    private var model: Phonon?
    private var loadedLanguage: String?
    private var loadedRevision: String?
    // MainActor serializes synchronous work, not the intervals across await.
    // Keep ownership until native synthesis actually returns.
    private var busy = false
    private var unloadPending = false

    private func acquire() throws {
        try Task.checkCancellation()
        guard !busy else { throw NativePhononRuntime.RuntimeError.busy }
        busy = true
    }

    private func release() {
        busy = false
        if unloadPending { unloadPending = false; unload() }
    }

    private func load(language explicitLanguage: Language? = nil) async throws -> Phonon {
        guard NativePhononModelStore.isInstalled else {
            throw NativePhononRuntime.RuntimeError.modelMissing
        }
        let language = explicitLanguage ?? NativePhononRuntime.selectedLanguage
        let revision = NativePhononModelStore.resumeRevision
        if let model, loadedLanguage == language.rawValue, loadedRevision == revision { return model }
        // A language change must not silently keep the previously loaded normalizer.
        model = nil
        loadedLanguage = nil
        let loaded = try await Phonon.load(
            models: NativePhononModelStore.directory, language: language)
        guard loaded.languages.contains(language.rawValue) else {
            throw NativePhononRuntime.RuntimeError.unsupportedLanguage
        }
        guard revision == NativePhononModelStore.resumeRevision else {
            throw NativePhononRuntime.RuntimeError.modelMissing
        }
        model = loaded
        loadedLanguage = language.rawValue
        loadedRevision = revision
        return loaded
    }

    func voiceNames() async throws -> [String] {
        try acquire(); defer { release() }
        return try await load().voices
    }

    func generate(text: String, voice: String) async throws -> Data {
        try acquire(); defer { release() }
        let tts = try await load()
        try Task.checkCancellation()
        if !voice.isEmpty && voice != tts.voice {
            try await tts.setVoice(voice)
        }
        let samples = try await tts.synthesize(text)
        try Task.checkCancellation()
        guard !samples.isEmpty else {
            throw NativePhononRuntime.RuntimeError.empty
        }
        var pcm = Data(capacity: samples.count * 2)
        for (index, sample) in samples.enumerated() {
            if index % 1024 == 0 { try Task.checkCancellation() }
            guard sample.isFinite else { throw NativePhononRuntime.RuntimeError.empty }
            let bounded = min(1.0, max(-1.0, sample))
            let value = Int16((bounded * 32767.0).rounded())
            let bits = UInt16(bitPattern: value).littleEndian
            pcm.append(UInt8(bits & 0xff))
            pcm.append(UInt8(bits >> 8))
        }
        return NativeGeminiSpeech.wav(pcm: pcm)
    }

    /// Local synthesis for the future reserve. The SDK returns all samples
    /// at once; the budget limits WAV conversion, not the native allocation.
    func generateBuffered(text: String, voice: String, language: Language, budget: Int) async throws -> Data {
        try acquire(); defer { release() }
        let tts = try await load(language: language)
        try Task.checkCancellation()
        let chosen = voice.isEmpty ? (tts.voices.first ?? "") : voice
        guard !chosen.isEmpty, tts.voices.contains(chosen) else {
            throw NativePhononRuntime.RuntimeError.unsupportedVoice
        }
        if chosen != tts.voice { try await tts.setVoice(chosen) }
        try Task.checkCancellation()
        let samples = try await tts.synthesize(text)
        try Task.checkCancellation()
        var pcm = ReaderLocalPCM(limit: budget)
        try pcm.append(samples, cancelled: { Task.isCancelled })
        return try pcm.finish(cancelled: { Task.isCancelled })
    }

    func unload() {
        if busy { unloadPending = true; return }
        model = nil
        loadedLanguage = nil
        loadedRevision = nil
    }
}
#endif

enum NativePhononRuntime {
    enum RuntimeError: LocalizedError {
        case engineUnavailable, modelMissing, unsupportedLanguage, empty, busy, unsupportedVoice
        var errorDescription: String? {
            switch self {
            case .engineUnavailable:
                return MusicLocalized.message("El motor Phonon nativo no está incluido en esta compilación.")
            case .modelMissing:
                return MusicLocalized.message("Instala primero el modelo Phonon desde Motores externos.")
            case .unsupportedLanguage:
                return MusicLocalized.message("El modelo Phonon instalado no admite ese idioma.")
            case .busy, .unsupportedVoice:
                return MusicLocalized.message("No se pudo completar el fragmento de voz.")
            case .empty:
                return MusicLocalized.message("Phonon no ha generado sonido.")
            }
        }
    }

    #if canImport(PhononTTS)
    @available(iOS 18.0, *)
    static var selectedLanguage: Language {
        switch UserDefaults.standard.string(forKey: "native-reader-phonon-language") ?? "en" {
        case "es": return .spanish
        case "fr": return .french
        case "de": return .german
        case "pt": return .portuguese
        default: return .english
        }
    }
    #endif

    static var previewText: String {
        switch UserDefaults.standard.string(forKey: "native-reader-phonon-language") ?? "en" {
        case "es": return "Hola. Esta es una muestra de la voz Phonon."
        case "fr": return "Bonjour. Voici un exemple de la voix Phonon."
        case "de": return "Hallo. Dies ist eine Hörprobe der Phonon-Stimme."
        case "pt": return "Olá. Esta é uma amostra da voz Phonon."
        default: return "Hello. This is a sample of the Phonon voice."
        }
    }

    static var isUsable: Bool {
        #if canImport(PhononTTS)
        if #available(iOS 18, *) { return NativePhononModelStore.isInstalled }
        #endif
        return false
    }

    @MainActor
    static func voices() async throws -> [String] {
        #if canImport(PhononTTS)
        if #available(iOS 18, *) { return try await NativePhononDriver.shared.voiceNames() }
        #endif
        throw RuntimeError.engineUnavailable
    }

    /// Explicit settings must not be re-read halfway through a buffered session.
    @MainActor
    static func generateBuffered(text: String, voice: String, languageCode: String,
                                 budget: Int) async throws -> Data {
        #if canImport(PhononTTS)
        if #available(iOS 18, *) {
            let language: Language
            switch languageCode {
            case "en": language = .english
            case "es": language = .spanish
            case "fr": language = .french
            case "de": language = .german
            case "pt": language = .portuguese
            default: throw RuntimeError.unsupportedLanguage
            }
            return try await NativePhononDriver.shared.generateBuffered(
                text: text, voice: voice, language: language, budget: budget)
        }
        #endif
        throw RuntimeError.engineUnavailable
    }

    @MainActor
    static func unload() {
        #if canImport(PhononTTS)
        if #available(iOS 18, *) { NativePhononDriver.shared.unload() }
        #endif
    }

    @MainActor
    static func generate(text: String, voice: String) async throws -> Data {
        #if canImport(PhononTTS)
        if #available(iOS 18, *) {
            return try await NativePhononDriver.shared.generate(text: text, voice: voice)
        }
        #endif
        throw RuntimeError.engineUnavailable
    }
}

@MainActor
final class NativePhononPreview: ObservableObject {
    @Published private(set) var busy = false
    @Published private(set) var playing = false
    @Published var message = ""
    private var task: Task<Void, Never>?
    private var player: AVAudioPlayer?
    private var generation = 0

    func listen(voice: String) {
        stop()
        busy = true
        message = MusicLocalized.message("Preparando muestra Phonon.")
        let token = generation
        task = Task {
            do {
                let sound = try await NativePhononRuntime.generate(
                    text: NativePhononRuntime.previewText,
                    voice: voice)
                try Task.checkCancellation()
                guard token == generation else { return }
                try AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
                try AVAudioSession.sharedInstance().setActive(true)
                player = try AVAudioPlayer(data: sound)
                // Phonon preview follows the same per-voice gain as the reader.
                player?.volume = NativeReaderGeneratedVoiceVolume.gain(
                    engine: 2, voice: voice)
                player?.prepareToPlay()
                playing = player?.play() ?? false
                message = playing ? "Reproduciendo muestra Phonon." :
                    "No se ha podido reproducir la muestra."
            } catch is CancellationError {
                // Stop invalidates outstanding synthesis and playback.
            } catch {
                guard token == generation else { return }
                message = error.localizedDescription
            }
            if token == generation { busy = false }
        }
    }

    func stop() {
        generation += 1
        task?.cancel()
        task = nil
        player?.stop()
        player = nil
        playing = false
        busy = false
    }
}
