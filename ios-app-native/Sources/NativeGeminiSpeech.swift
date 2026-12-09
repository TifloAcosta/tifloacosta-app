import Foundation
import AVFoundation

private final class NativeGeminiNoRedirect: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(_ session:URLSession,task:URLSessionTask,willPerformHTTPRedirection response:HTTPURLResponse,
                    newRequest request:URLRequest,completionHandler:@escaping @Sendable (URLRequest?)->Void) {
        completionHandler(nil)
    }
}

enum NativeGeminiStatusCopy {
    static func text(_ index:Int)->String {
        let language=NativeAppLanguage.code(for:UserDefaults.standard.integer(forKey:NativeAppLanguage.storageKey))
        let rows:[String:[String]]=[
            "es": ["Clave guardada; prueba de voz pendiente.","Motor Gemini preparado para utilizar.","Google no respondió a tiempo. Inténtalo más tarde.","No se pudo conectar con Google.","El modelo de voz no está disponible.","Google rechazó la petición de voz.","Google no está disponible en este momento.","Google devolvió audio no válido.","Prueba cancelada.","Configurar Gemini","Google rechazó la clave o sus permisos.","Cuota Gemini agotada.","Sin clave Gemini."],
            "en": ["Key saved; voice test pending.","Gemini engine ready.","Google did not respond in time. Try again later.","Could not connect to Google.","The voice model is unavailable.","Google rejected the speech request.","Google is temporarily unavailable.","Google returned invalid audio.","Test cancelled.","Configure Gemini","Google rejected the key or its permissions.","Gemini quota exhausted.","No Gemini key."],
            "pt": ["Chave guardada; teste de voz pendente.","Motor Gemini pronto a utilizar.","O Google não respondeu a tempo. Tenta mais tarde.","Não foi possível ligar ao Google.","O modelo de voz não está disponível.","O Google rejeitou o pedido de voz.","O Google está temporariamente indisponível.","O Google devolveu áudio inválido.","Teste cancelado.","Configurar Gemini","O Google rejeitou a chave ou as permissões.","Quota Gemini esgotada.","Sem chave Gemini."],
            "fr": ["Clé enregistrée ; test vocal en attente.","Moteur Gemini prêt.","Google n’a pas répondu à temps. Réessaie plus tard.","Impossible de se connecter à Google.","Le modèle vocal est indisponible.","Google a rejeté la demande vocale.","Google est temporairement indisponible.","Google a renvoyé un audio invalide.","Test annulé.","Configurer Gemini","Google a rejeté la clé ou ses autorisations.","Quota Gemini épuisé.","Aucune clé Gemini."],
            "de": ["Schlüssel gespeichert; Stimmtest ausstehend.","Gemini ist einsatzbereit.","Google hat nicht rechtzeitig geantwortet. Versuche es später erneut.","Verbindung zu Google fehlgeschlagen.","Das Stimmmodell ist nicht verfügbar.","Google hat die Sprachanfrage abgelehnt.","Google ist vorübergehend nicht verfügbar.","Google hat ungültige Audiodaten zurückgegeben.","Test abgebrochen.","Gemini konfigurieren","Google hat den Schlüssel oder dessen Berechtigungen abgelehnt.","Gemini-Kontingent erschöpft.","Kein Gemini-Schlüssel."],
            "it": ["Chiave salvata; prova vocale in attesa.","Motore Gemini pronto.","Google non ha risposto in tempo. Riprova più tardi.","Impossibile connettersi a Google.","Il modello vocale non è disponibile.","Google ha rifiutato la richiesta vocale.","Google non è temporaneamente disponibile.","Google ha restituito audio non valido.","Prova annullata.","Configura Gemini","Google ha rifiutato la chiave o le autorizzazioni.","Quota Gemini esaurita.","Nessuna chiave Gemini."]
        ]
        return (rows[language] ?? rows["es"]!)[index]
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
            case .missingKey: return NativeGeminiStatusCopy.text(12)
            case .invalidResponse: return NativeGeminiStatusCopy.text(7)
            case .emptyAudio: return MusicLocalized.message("Gemini no generó audio.")
            case .invalidPCM: return MusicLocalized.message("El formato de audio no es compatible.")
            case .refused: return NativeGeminiStatusCopy.text(10)
            case .quota: return NativeGeminiStatusCopy.text(11)
            case .unavailable: return NativeGeminiStatusCopy.text(6)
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
    private var task:Task<Void,Never>?
    private var generation=UUID()

    func listen(_ text:String,voice:String,onValidated:@escaping ()->Void = {},onRefused:@escaping ()->Void = {}) {
        stop()
        guard let credential=try? NativeVoiceCredentialStore.get("gemini"),!credential.isEmpty else {message=NativeGeminiStatusCopy.text(12);return}
        let current=generation
        busy=true
        message=MusicLocalized.message("Generando audio. Se aplicarán las cuotas de tu cuenta.")
        task=Task {
            defer {if generation==current{busy=false;task=nil}}
            do {
                let audio=try await NativeGeminiSpeech.generate(text,voice:voice)
                try Task.checkCancellation()
                guard generation==current,(try? NativeVoiceCredentialStore.get("gemini"))==credential else{return}
                try AVAudioSession.sharedInstance().setCategory(.playback,mode:.spokenAudio)
                try AVAudioSession.sharedInstance().setActive(true)
                let candidate=try AVAudioPlayer(data:audio)
                guard candidate.duration>0,candidate.prepareToPlay(),candidate.play() else{throw NativeGeminiSpeech.Error.invalidResponse}
                player=candidate;playing=true;busy=false
                onValidated()
                message=NativeGeminiStatusCopy.text(1)
                while candidate.isPlaying {try await Task.sleep(for:.milliseconds(150))}
                if generation==current {playing=false;player=nil}
            } catch {
                guard generation==current,!Task.isCancelled,(try? NativeVoiceCredentialStore.get("gemini"))==credential else{return}
                if let speechError=error as? NativeGeminiSpeech.Error, case .refused=speechError {onRefused()}
                if let urlError=error as? URLError {
                    message=NativeGeminiStatusCopy.text(urlError.code == .timedOut ? 2 : 3)
                } else if let failure=error as? NativeGeminiInteraction.Failure {
                    let index:Int
                    switch failure {
                    case .badRequest:index=5
                    case .modelUnavailable:index=4
                    case .invalidAudio:index=7
                    default:index=6
                    }
                    message=NativeGeminiStatusCopy.text(index)
                } else {message=error.localizedDescription}
                player?.stop();player=nil;playing=false
            }
        }
    }
    func stop() {
        generation=UUID()
        task?.cancel();task=nil
        player?.stop();player=nil
        busy=false;playing=false
    }
}
