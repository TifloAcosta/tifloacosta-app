import Foundation
import AVFoundation

private final class NativeGeminiNoRedirect: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(_ session:URLSession,task:URLSessionTask,willPerformHTTPRedirection response:HTTPURLResponse,
                    newRequest request:URLRequest,completionHandler:@escaping @Sendable (URLRequest?)->Void) {
        completionHandler(nil)
    }
}

/// Google AI Studio Gemini TTS output. Credentials never enter request URLs or logs.
enum NativeGeminiSpeech {
    static let model = NativeGeminiInteraction.model
    static let voices = ["Kore", "Puck", "Aoede", "Charon", "Fenrir", "Leda", "Orus", "Zephyr"]

    enum Error: LocalizedError {
        case missingKey, invalidResponse, emptyAudio, invalidPCM, refused, quota, unavailable
        var errorDescription: String? {
            switch self {
            case .missingKey: return MusicLocalized.message("Configura la clave Gemini en Motores externos.")
            case .invalidResponse: return MusicLocalized.message("Gemini no devolvió audio válido.")
            case .emptyAudio: return MusicLocalized.message("Gemini no generó audio.")
            case .invalidPCM: return MusicLocalized.message("El formato de audio no es compatible.")
            case .refused: return MusicLocalized.message("Google rechazó la clave o sus permisos.")
            case .quota: return MusicLocalized.message("Se ha alcanzado el límite de uso de Gemini.")
            case .unavailable: return MusicLocalized.message("No se pudo utilizar el servicio Gemini.")
            }
        }
    }

    static func generate(_ text: String, voice: String = "Kore") async throws -> Data {
        guard let key = try NativeVoiceCredentialStore.get("gemini"), !key.isEmpty else {
            throw Error.missingKey
        }
        let fragment = String(text.prefix(1600)).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !fragment.isEmpty else { throw Error.emptyAudio }
        let chosenVoice = voices.contains(voice) ? voice : "Kore"
        let payload = NativeGeminiInteraction.payload(text:fragment,voice:chosenVoice)
        let endpoint = URL(string:NativeGeminiInteraction.endpoint)!
        var request = URLRequest(url: endpoint)
        request.httpMethod = "POST"
        request.timeoutInterval = 90
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue(key, forHTTPHeaderField: "x-goog-api-key")
        request.httpBody = try JSONSerialization.data(withJSONObject: payload)
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies=false
        config.httpCookieStorage=nil
        config.urlCredentialStorage=nil
        config.urlCache=nil
        config.timeoutIntervalForRequest=90
        config.timeoutIntervalForResource=120
        let session=URLSession(configuration:config,delegate:NativeGeminiNoRedirect(),delegateQueue:nil)
        defer {session.invalidateAndCancel()}
        let (stream,response)=try await session.bytes(for:request)
        guard let http=response as? HTTPURLResponse,http.url==endpoint else{throw Error.invalidResponse}
        if let failure=NativeGeminiInteraction.status(http.statusCode){
            switch failure {
            case .refused:throw Error.refused
            case .quota:throw Error.quota
            case .timeout:throw URLError(.timedOut)
            default:throw failure
            }
        }
        var body=Data()
        for try await byte in stream {
            try Task.checkCancellation()
            guard body.count<NativeGeminiInteraction.maxResponseBytes else{throw Error.invalidResponse}
            body.append(byte)
        }
        guard let root=try JSONSerialization.jsonObject(with:body) as? [String:Any],
              let audio=Data(base64Encoded:try NativeGeminiInteraction.encodedAudio(root)),
              NativeGeminiInteraction.validWav(audio) else{throw Error.invalidResponse}
        return audio
    }

    static func wav(pcm: Data, sampleRate: UInt32 = 24000) -> Data {
        // Gemini legacy generateContent returns 16-bit mono 24kHz PCM.
        var output = Data()
        func word(_ value: UInt32) {
            let v = value.littleEndian
            withUnsafeBytes(of: v) { output.append(contentsOf: $0) }
        }
        func half(_ value: UInt16) {
            let v = value.littleEndian
            withUnsafeBytes(of: v) { output.append(contentsOf: $0) }
        }
        output.append(contentsOf: "RIFF".utf8)
        word(UInt32(pcm.count) + 36)
        output.append(contentsOf: "WAVEfmt ".utf8)
        word(16); half(1); half(1)
        word(sampleRate); word(sampleRate * 2)
        half(2); half(16)
        output.append(contentsOf: "data".utf8)
        word(UInt32(pcm.count))
        output.append(pcm)
        return output
    }
}

@MainActor
final class NativeGeminiPreview: ObservableObject {
    @Published private(set) var busy = false
    @Published private(set) var playing = false
    @Published var message = ""
    private var player: AVAudioPlayer?

    func listen(_ text: String, voice: String) {
        stop()
        busy = true
        message = MusicLocalized.message("Generando audio. Se aplicarán las cuotas de tu cuenta.")
        Task {
            do {
                let audio = try await NativeGeminiSpeech.generate(text, voice: voice)
                try AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
                try AVAudioSession.sharedInstance().setActive(true)
                player = try AVAudioPlayer(data: audio)
                player?.prepareToPlay()
                playing = player?.play() ?? false
                message = playing ? "Reproduciendo con Gemini." : "No se pudo reproducir el audio."
            } catch {
                message = error.localizedDescription
            }
            busy = false
        }
    }
    func stop() {
        player?.stop()
        player = nil
        playing = false
    }
}
