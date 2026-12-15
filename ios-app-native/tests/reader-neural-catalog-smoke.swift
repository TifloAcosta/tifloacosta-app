import Foundation
@main struct ReaderNeuralCatalogSmoke {
    static func main() throws {
        let original = try Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[1]))
        let catalog = try ReaderNeuralCatalog.decode(original)
        precondition(catalog.engines.count == 6 && catalog.voices.count == 98)
        precondition(catalog.voices.filter { $0.engine == "kokoro" }.count == 50)
        precondition(!catalog.filtered("hi").contains { $0.engine == "kokoro" })
        precondition(catalog.filtered("hi").contains { $0.engine != "kokoro" })
        precondition(catalog.filtered("en-GB").count == 8)
        precondition(catalog.filtered("en").count > 28)
        precondition(catalog.filtered("es-ES").isEmpty)
        precondition(catalog.filtered("ar").contains { $0.providerLocale == "ar-MSA" })
        precondition(catalog.filtered("ar-MSA").isEmpty)
        precondition(catalog.voices.allSatisfy { !catalog.canDownload($0) && !catalog.canSelectForReading($0) })
        let evaluationVoices = catalog.voices.filter { catalog.approvedPreview($0) != nil }
        precondition(evaluationVoices.count == 40)
        precondition(evaluationVoices.filter { $0.engine == "kokoro" }.count == 35)
        precondition(evaluationVoices.filter { $0.engine == "phonon-en" }.count == 5)
        precondition(catalog.voices.filter { $0.preview == nil }.count == 58)
        precondition(evaluationVoices.allSatisfy {
            guard let p = catalog.approvedPreview($0) else { return false }
            return (p.url.hasPrefix("https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/6afaec89ed15fea317bc638e614f5042afca5bea/research/reader-previews/v1/") || p.url.hasPrefix("https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/8b673bb8016542bed8d603cefe58573d5a1f8658/research/reader-previews/v2-es/"))
                && p.mimeType == "audio/wav"
        })
        precondition(catalog.compatibility(catalog.engines[0], iosMajor: 14) == .incompatibleRoute(15))
        precondition(catalog.compatibility(catalog.engines[0], iosMajor: 17) == .evaluation)
        precondition(catalog.compatibility(catalog.engines[0], iosMajor: nil) == .unknown)
        var object = try JSONSerialization.jsonObject(with: original) as! [String: Any]
        var voices = object["voices"] as! [[String: Any]]
        let pinnedIndex = voices.firstIndex { ($0["preview"] as? [String: Any]) != nil }!
        let pinnedPreview = voices[pinnedIndex]["preview"] as! [String: Any]
        for patch: [String: Any] in [["url": (pinnedPreview["url"] as! String) + "?tampered=1"], ["sha256": String(repeating: "0", count: 64)], ["bytes": (pinnedPreview["bytes"] as! Int) + 1], ["durationSeconds": (pinnedPreview["durationSeconds"] as! Double) + 0.1], ["mimeType": "audio/mpeg"]] {
            var altered = voices
            altered[pinnedIndex]["preview"] = pinnedPreview.merging(patch) { _, new in new }
            var tampered = object
            tampered["voices"] = altered
            let raw = try JSONSerialization.data(withJSONObject: tampered)
            precondition((try? ReaderNeuralCatalog.decode(raw)) == nil)
        }
        let fixture = Data("abc".utf8)
        let preview: [String: Any] = ["rightsApproved": true, "voiceId": voices[0]["id"]!, "locale": voices[0]["locale"]!,
            "url":"https://tifloacosta.com/voices/example.wav", "sha256":"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            "bytes":3,"durationSeconds":1,"mimeType":"audio/wav"]
        voices[0]["preview"] = preview
        object["voices"] = voices
        let sample = try ReaderNeuralCatalog.decode(JSONSerialization.data(withJSONObject: object))
        precondition(sample.approvedPreview(sample.voices[0]) != nil)
        #if canImport(CryptoKit)
        precondition(sample.verifySample(fixture, for: sample.voices[0]))
        #else
        precondition(!sample.verifySample(fixture, for: sample.voices[0]))
        #endif
        precondition(!sample.verifySample(Data("abd".utf8), for: sample.voices[0]))
        for patch: [String: Any] in [["rightsApproved": false],["voiceId":"wrong"],["locale":"es"],
                                    ["url":"https://tifloacosta.com.evil.example/a.wav"],
                                    ["url":"https://evil.example@tifloacosta.com/a.wav"],
                                    ["bytes":4194305],["durationSeconds":31]] {
            voices[0]["preview"] = preview.merging(patch) { _, new in new }
            object["voices"] = voices
            let raw = try JSONSerialization.data(withJSONObject: object)
            precondition((try? ReaderNeuralCatalog.decode(raw)) == nil)
        }
        print("NEURAL_CATALOG_SWIFT_OK engines=6 voice_locale_pairs=98; preview gates and corruption checks passed")
    }
}
