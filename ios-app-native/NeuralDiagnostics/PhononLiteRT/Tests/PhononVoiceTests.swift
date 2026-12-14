import XCTest
@testable import PhononProbe

final class PhononVoiceTests: XCTestCase {
    private struct Catalog: Decodable {
        struct Voice: Decodable { let engine: String; let providerVoice: String; let locale: String }
        let voices: [Voice]
    }
    private func voices(_ engine: String, count: Int) throws -> [Catalog.Voice] {
        let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "reader-neural-voice-catalog", withExtension: "json"))
        let entries = try JSONDecoder().decode(Catalog.self, from: Data(contentsOf: url)).voices.filter { $0.engine == engine }
        XCTAssertEqual(entries.count, count)
        XCTAssertEqual(Set(entries.map(\.providerVoice)).count, count)
        return entries
    }
    private func verify(file: String, identity: PhononLiteRTProbe.Model, entries: [Catalog.Voice], forceEnglish: Bool) throws {
        let model = try XCTUnwrap(Bundle(for: Self.self).url(forResource: file, withExtension: "litertlm"))
        let engine = try PhononLiteRTProbe(model: model, identity: identity, expected: Set(entries.map(\.providerVoice)))
        let phrases = [
            "en-US":"Today we continue reading the book.",
            "en-GB":"Today we continue reading the book.",
            "en":"Today we continue reading the book.",
            "es":"Hoy continuamos leyendo el libro.",
            "es-ES":"Hoy continuamos leyendo el libro.",
            "fr":"Aujourd'hui, nous continuons à lire le livre.",
            "fr-FR":"Aujourd'hui, nous continuons à lire le livre.",
            "it":"Oggi continuiamo a leggere il libro.",
            "it-IT":"Oggi continuiamo a leggere il libro.",
            "pt-BR":"Hoje continuamos a ler o livro.",
            "pt":"Hoje continuamos a ler o livro.",
            "hi":"आज हम किताब पढ़ना जारी रखते हैं।",
            "hi-IN":"आज हम किताब पढ़ना जारी रखते हैं।",
            "ja":"今日は本の続きを読みます。",
            "ja-JP":"今日は本の続きを読みます。",
            "zh":"今天我们继续读这本书。",
            "zh-CN":"今天我们继续读这本书。"
        ]
        for voice in entries {
            let language = forceEnglish ? "en-US" : voice.locale
            let text = try XCTUnwrap(phrases[language], "Unsupported catalog locale " + language)
            let samples = try engine.render(text, voice: voice.providerVoice)
            XCTAssertGreaterThan(samples.count, 2400, voice.providerVoice)
            XCTAssertLessThanOrEqual(samples.map { abs($0) }.max() ?? 0, 0.951)
            print("LITERT_IOS_VOICE \(voice.providerVoice) locale=\(language) samples=\(samples.count)")
        }
        XCTAssertThrowsError(try engine.render("Hello.", voice: "not-an-approved-voice"))
    }
    func testExactFivePhononVoices() throws {
        try verify(file: "phonon_int8", identity: .phonon, entries: voices("phonon-en", count: 5), forceEnglish: true)
    }
    func testExact54KokoroVoices() throws {
        try verify(file: "kokoro_int8_fp16", identity: .kokoro, entries: voices("kokoro", count: 54), forceEnglish: false)
    }
}
