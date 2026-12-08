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
    static let hosts: Set<String> = ["tifloacosta.com", "www.tifloacosta.com"]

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
