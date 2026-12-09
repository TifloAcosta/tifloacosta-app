import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

// Block 3: a read-only diagnostic catalog. It never downloads a model,
// registers a reading engine or sends book content to an external service.
struct ReaderNeuralCatalog: Decodable {
    struct Route: Decodable { let iosMin: Int?; let androidMinApi: Int? }
    struct Model: Decodable { let bytes: Int64; let scope: String }
    struct Engine: Decodable, Identifiable {
        let id: String; let name: String; let locales: [String]
        let availability: String; let distributionApproved: Bool; let localRuntimeValidated: Bool
        let route: Route?; let model: Model?; let notes: [String]; let evidenceRuns: [Int64]
    }
    struct Preview: Decodable {
        let rightsApproved: Bool; let voiceId: String; let locale: String
        let url: String; let sha256: String; let bytes: Int; let mimeType: String
        let durationSeconds: Double
    }
    struct Voice: Decodable, Identifiable {
        let id: String; let engine: String; let providerVoice: String
        let locale: String; let providerLocale: String; let evidenceRun: Int64
        let preview: Preview?
    }
    struct MinimumApp: Decodable { let ios: Int; let androidApi: Int; let androidPrototypeApi: Int }
    struct Policy: Decodable {
        let allowOnlyApprovedSamples: Bool; let allowUserText: Bool
        let downloadModelForPreview: Bool; let allowRemoteSynthesis: Bool
        let allowPaidServices: Bool; let requireHashAndSize: Bool; let requireHttps: Bool
        let trustedHosts: [String]
    }
    enum Failure: Error { case invalidCatalog }
    enum Compatibility: Equatable { case unknown, incompatibleRoute(Int), evaluation }
    let schemaVersion: Int; let purpose: String; let minimumApp: MinimumApp
    let engines: [Engine]; let voices: [Voice]; let previewPolicy: Policy
    static let maxPreviewBytes = 4 * 1024 * 1024
    static let maxPreviewSeconds: Double = 30
    static let hosts: Set<String> = ["tifloacosta.com", "www.tifloacosta.com", "raw.githubusercontent.com"]
    private static let evaluationPins: [String:String] = [
        "kokoro:af_alloy":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_alloy.wav|3da6995e5de941e6311a73a7198576cb81331a8390086f0c69644048c11a0ecc|331244|6.9|en-US",
        "kokoro:af_aoede":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_aoede.wav|0dbd1844351eb5b7343d359fb41dd8fb4483d3404ae890e07634a8da187cd982|289244|6.025|en-US",
        "kokoro:af_bella":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_bella.wav|17520414019eb3d5026b41038035aaecd0ede2ca32b52a6d0188f1131d079b94|310844|6.475|en-US",
        "kokoro:af_heart":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_heart.wav|7a70e197a916e188c41a66e54ccaf7a939d0f7171dff6d0f26f45f2b4a3674c8|280844|5.85|en-US",
        "kokoro:af_jessica":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_jessica.wav|9d194e920b9476148454193ab1874df14941f369534a6a392c8bc7a78d4468c4|290444|6.05|en-US",
        "kokoro:af_kore":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_kore.wav|4d3fd3ac2f70cf44cb1a456f1be8153f5f650eb9f7c27fdc3ae58d9ae2b7b225|286844|5.975|en-US",
        "kokoro:af_nicole":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_nicole.wav|dfff65939ff97216f88e93467e27f257e4cb3af250d6cd827abab142fdfeabab|400844|8.35|en-US",
        "kokoro:af_nova":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_nova.wav|9975fe4a4e939b83297ca7a7eba4b5b1bc68d0be0b138ef248736b5056c8febd|319244|6.65|en-US",
        "kokoro:af_river":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_river.wav|5149c2b4c56de5f181e0d142e6c7485f42b05e87e8bbec9324179d5dac2703a8|283244|5.9|en-US",
        "kokoro:af_sarah":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_sarah.wav|6279d3cbf233a4717967826a5a79c11c3374db36350b0e63de1007e6de6666f1|327644|6.825|en-US",
        "kokoro:af_sky":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/af_sky.wav|a02d9d02d591cc1add77ffbf18774ee5ff3021c451aeb40ed287fa8351dfdcf0|314444|6.55|en-US",
        "kokoro:am_adam":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/am_adam.wav|c4b39da12573e65b046f3f89c35c021a81bd98a1f0d1dfce429d30e3f3790c80|297644|6.2|en-US",
        "kokoro:am_echo":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/am_echo.wav|e19bb1b52aa3f3f539cad35b65d7512ab3899adf7a136acd507b8fb400a3562d|319244|6.65|en-US",
        "kokoro:am_eric":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/am_eric.wav|7756b121d0eed00faaab67d114104fb7e20b53c91815c42d2c5bacfc8ee57c94|286844|5.975|en-US",
        "kokoro:am_fenrir":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/am_fenrir.wav|c98680173003ef4a0e227c6aeaf935576dfc6818673ed0b09da0ac0ff84c38e5|273644|5.7|en-US",
        "kokoro:am_liam":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/am_liam.wav|8e57372a8d667a5aa70656e986589233aa748256fd56d32883d9d87ca7750e0f|291644|6.075|en-US",
        "kokoro:am_michael":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/am_michael.wav|d7ef5932998ca27c6b92c8867464aadf52c011c0987de3f2532080c60ed1203e|333644|6.95|en-US",
        "kokoro:am_onyx":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/am_onyx.wav|c3b3b162e7515e57480b357fcbeefa7e1655247632a0ac73c4004cd81a74316a|318044|6.625|en-US",
        "kokoro:am_puck":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/am_puck.wav|32c0dd2b03f3d9b26f91279ff83c39150183959deee528bff330ee7bc08a3d48|277244|5.775|en-US",
        "kokoro:am_santa":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/am_santa.wav|d84c585ef35a9987c4b429cb345faeff44065427a1457612380bbd366640f049|296444|6.175|en-US",
        "kokoro:bf_alice":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/bf_alice.wav|326f2349a725cbb52e711a8364c79e30f358bc7084263e924cb5c0b8e35d2c00|308444|6.425|en-GB",
        "kokoro:bf_emma":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/bf_emma.wav|87139ed2b228a456a7f17f2f10508093d73b4d34c2fdcd7a1fe197094847b8f4|302444|6.3|en-GB",
        "kokoro:bf_isabella":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/bf_isabella.wav|59ce5ce75f4d21eabd385dcbccdec6bb0628cb8bbe190a366db760066054c03c|309644|6.45|en-GB",
        "kokoro:bf_lily":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/bf_lily.wav|4e5f01e42dd606ae7200552c4f4756dc11db3dfa6873bb09098f64896b2d6f12|314444|6.55|en-GB",
        "kokoro:bm_daniel":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/bm_daniel.wav|2e9fe4848065b7ab9d5cbe77d79b8ffa0c7ead3a7ef3b3d4d1998b93351665cf|300044|6.25|en-GB",
        "kokoro:bm_fable":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/bm_fable.wav|e1f66d6ca64b4823bc7568fcbaae477e8014f10a2a0718454cac24ac0b4d6f75|322844|6.725|en-GB",
        "kokoro:bm_george":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/bm_george.wav|bd336f33e67b829cb8c997a4fe991410ee711786e6e37148129f32e64de4dfc9|337244|7.025|en-GB",
        "kokoro:bm_lewis":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/bm_lewis.wav|284df96974957c24611c52e44aa9c5005b30e82d2ab0d600b3a5499ce82afb42|330044|6.875|en-GB",
        "kokoro:if_sara":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/if_sara.wav|565d65873dbe1b644099c55a1187d44b7cf591b9daedb71d7b4371f34fc66c3f|308444|6.425|it",
        "kokoro:im_nicola":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/im_nicola.wav|118c6a505e4faa5dac7bd6d3c802db032692c0fd75790fbe4263d0debe2c7317|322844|6.725|it",
        "kokoro:pf_dora":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/pf_dora.wav|6158afa35cecd9e4fbfb10b15bdfd9368bbf10f0124c7faba77988388f4fc899|254444|5.3|pt-BR",
        "kokoro:pm_alex":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/kokoro/pm_alex.wav|fb0133428c6eb5321ec494ee55e8f9325bed9f8c6cb1198adc4fe2cfb6693e73|258044|5.375|pt-BR",
        "phonon-en:freya":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/phonon/freya.wav|dedb444f216f661faf3d5299a1e0dab99de1665fcd3f47862a7a57f20e6d41fd|276524|5.76|en-US",
        "phonon-en:claire":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/phonon/claire.wav|9540b572c50694cec62ae227ba30684888863842d4e91759a405f3c8dbbeef8e|272684|5.68|en-US",
        "phonon-en:lukas":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/phonon/lukas.wav|26742106ae0315255d329f0b790b4e1cc5a19d06c18e9a0ec3cbbcb38702aac0|280364|5.84|en-US",
        "phonon-en:sofia":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/phonon/sofia.wav|89a5d06092ea6a8b255b270cc58e041eab2e646204657b8ba18b247f0058a80d|276524|5.76|en-US",
        "phonon-en:lucas":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/phonon/lucas.wav|a83bf535983e5e1b6a6d27fb54c38b06904cdf5928cd1f8edcb03534dd559652|276524|5.76|en-US",
        "kokoro:ef_dora":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/8b673bb8016542bed8d603cefe58573d5a1f8658/research/reader-previews/v2-es/kokoro/ef_dora.wav|f6666ed6da467da2df8b9ad731d218ce69dec54f549dbdf91398674d28951623|134444|2.8|es",
        "kokoro:em_alex":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/8b673bb8016542bed8d603cefe58573d5a1f8658/research/reader-previews/v2-es/kokoro/em_alex.wav|5864d66055cf6437a29f7dbe3e4edc1deb72b8d03ac3f4a16b32221683f9f411|138044|2.875|es",
        "kokoro:em_santa":"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/8b673bb8016542bed8d603cefe58573d5a1f8658/research/reader-previews/v2-es/kokoro/em_santa.wav|51ef1134466bf342c47b01b9199e04580271a2c7d03570f11073d9c18cf341a4|135644|2.825|es"
    ]

    static func decode(_ data: Data) throws -> Self {
        guard data.count <= 512 * 1024 else { throw Failure.invalidCatalog }
        let c = try JSONDecoder().decode(Self.self, from: data)
        let p = c.previewPolicy
        guard c.schemaVersion == 1, c.purpose == "research-inventory-not-download-catalog",
              c.minimumApp.ios == 17, c.minimumApp.androidApi == 24, c.minimumApp.androidPrototypeApi == 26,
              p.allowOnlyApprovedSamples, !p.allowUserText, !p.downloadModelForPreview,
              !p.allowRemoteSynthesis, !p.allowPaidServices, p.requireHashAndSize, p.requireHttps,
              Set(p.trustedHosts).isSubset(of: hosts) else { throw Failure.invalidCatalog }
        var engineMap: [String: Engine] = [:]
        for engine in c.engines {
            guard !engine.id.isEmpty, engineMap[engine.id] == nil,
                  !engine.name.isEmpty, engine.availability == "evaluation",
                  !engine.distributionApproved, !engine.localRuntimeValidated,
                  !engine.notes.isEmpty, !engine.evidenceRuns.isEmpty,
                  engine.locales.allSatisfy(validLocale),
                  engine.model.map({ $0.bytes > 0 && !$0.scope.isEmpty }) ?? true
            else { throw Failure.invalidCatalog }
            engineMap[engine.id] = engine
        }
        var ids = Set<String>(), pairs = Set<[String]>()
        for v in c.voices {
            guard !v.id.isEmpty, !v.providerVoice.isEmpty, !v.providerLocale.isEmpty,
                  ids.insert(v.id).inserted, pairs.insert([v.engine,v.providerVoice,v.providerLocale]).inserted,
                  let e = engineMap[v.engine], e.locales.contains(v.locale),
                  e.evidenceRuns.contains(v.evidenceRun),
                  v.preview == nil || c.approvedPreview(v) != nil
            else { throw Failure.invalidCatalog }
        }
        return c
    }
    static func validLocale(_ value: String) -> Bool {
        value.range(of: "^[a-z]{2,3}(-[A-Z][a-z]{3})?(-([A-Z]{2}|[0-9]{3}))?$", options: .regularExpression) != nil
    }
    func filtered(_ locale: String?) -> [Voice] {
        guard let locale, !locale.isEmpty else { return voices }
        guard Self.validLocale(locale) else { return [] }
        return voices.filter { locale.contains("-") ? $0.locale == locale : $0.locale.split(separator: "-").first.map(String.init) == locale }
    }
    func compatibility(_ engine: Engine, iosMajor: Int?) -> Compatibility {
        guard let iosMajor, iosMajor > 0 else { return .unknown }
        if let minimum = engine.route?.iosMin, iosMajor < minimum { return .incompatibleRoute(minimum) }
        return .evaluation
    }
    func approvedPreview(_ voice: Voice) -> Preview? {
        guard let p = voice.preview, p.rightsApproved, p.voiceId == voice.id, p.locale == voice.locale,
              p.bytes > 0, p.bytes <= Self.maxPreviewBytes,
              p.durationSeconds.isFinite, p.durationSeconds > 0, p.durationSeconds <= Self.maxPreviewSeconds,
              ["audio/wav","audio/mpeg","audio/mp4"].contains(p.mimeType),
              p.sha256.range(of: "^[a-f0-9]{64}$", options: .regularExpression) != nil,
              let url = URLComponents(string: p.url), url.scheme == "https",
              let host = url.host, Self.hosts.contains(host), previewPolicy.trustedHosts.contains(host),
              url.user == nil, url.password == nil, url.port == nil,
              url.query == nil, url.fragment == nil, !url.path.isEmpty, url.path != "/"
        else { return nil }
        if host == "raw.githubusercontent.com" {
            let seconds = p.durationSeconds.rounded() == p.durationSeconds ? String(Int(p.durationSeconds)) : String(p.durationSeconds)
            guard p.mimeType == "audio/wav", Self.evaluationPins[voice.id] == [p.url,p.sha256,String(p.bytes),seconds,p.locale].joined(separator: "|") else { return nil }
        }
        return p
    }
    func verifySample(_ data: Data, for voice: Voice) -> Bool {
        guard let p = approvedPreview(voice), data.count == p.bytes else { return false }
        #if canImport(CryptoKit)
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined() == p.sha256
        #else
        return false // Never treat missing cryptography as successful verification.
        #endif
    }
    // Reading integration is intentionally a separate block.
    func canDownload(_ voice: Voice) -> Bool { false }
    func canSelectForReading(_ voice: Voice) -> Bool { false }
}
