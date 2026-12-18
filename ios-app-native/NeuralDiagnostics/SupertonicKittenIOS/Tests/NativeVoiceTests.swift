import Foundation
import XCTest
@testable import NeuralProbe

final class NativeVoiceTests: XCTestCase {
    private struct Catalog: Decodable {
        struct Voice: Decodable {
            let id: String
            let engine: String
            let providerVoice: String
            let providerLocale: String?
        }
        let voices: [Voice]
    }
    private func root() throws -> URL {
        try XCTUnwrap(Bundle.main.resourceURL).appendingPathComponent("Assets", isDirectory: true)
    }
    private func voices(_ engine: String) throws -> [Catalog.Voice] {
        let url = try XCTUnwrap(Bundle.main.url(forResource: "reader-neural-voice-catalog", withExtension: "json"))
        return try JSONDecoder().decode(Catalog.self, from: Data(contentsOf: url)).voices.filter { $0.engine == engine }
    }
    private func verify(_ data: Data, _ id: String) {
        XCTAssertGreaterThan(data.count, 2444, id)
        guard data.count >= 44 else { return }
        XCTAssertEqual(Array(data.prefix(4)), Array("RIFF".utf8), id)
        XCTAssertEqual(Array(data[24..<28]), [192,93,0,0], id)
        XCTAssertEqual((data.count - 44) % 2, 0, id)
        var peak = 0
        for offset in stride(from: 44, to: data.count - 1, by: 2) {
            let value = Int16(bitPattern: UInt16(data[offset]) | UInt16(data[offset+1]) << 8)
            peak = max(peak, abs(Int(value)))
        }
        XCTAssertGreaterThan(peak, 3, id)
        print("IOS_NEURAL_WAV \(id) bytes=\(data.count) peak=\(peak)")
    }
    func testSupertonic19() throws {
        let entries = try voices("supertonic3")
        XCTAssertEqual(entries.count, 19)
        XCTAssertEqual(Set(entries.map(\.id)).count, 19)
        let names = ["F1","F2","F3","F4","F5","M1","M2","M3","M4","M5"]
        let phrases = ["es":"Hola, esta es una prueba de lectura.","en":"This is a reading test.","de":"Dies ist ein Lesetest.","fr":"Ceci est un test de lecture.","it":"Questa è una prova di lettura.","pt":"Este é um teste de leitura.","ko":"이것은 읽기 테스트입니다.","ja":"これは読み上げのテストです。","hi":"यह पढ़ने का परीक्षण है।","ar":"هذا اختبار للقراءة."]
        let model = try root().appendingPathComponent("Supertonic")
        for voice in entries {
            let locale = try XCTUnwrap(voice.providerLocale)
            let sid = try XCTUnwrap(names.firstIndex(of: voice.providerVoice))
            let phrase = try XCTUnwrap(phrases[locale])
            let engine = try ReaderNeuralSupertonicEngine(root: model, language: locale, speaker: sid)
            defer { engine.close() }
            verify(try engine.renderWAV(phrase, cancelled: { false }), voice.id)
            XCTAssertThrowsError(try engine.renderWAV(phrase, cancelled: { true }), voice.id)
            verify(try engine.renderWAV(phrase, cancelled: { false }), voice.id + ":recovery")
        }
    }
    func testKitten4() throws {
        let assets = try root()
        let model = assets.appendingPathComponent("Kitten")
        let frontend = try ReaderNeuralLocalG2P(root: assets.appendingPathComponent("G2P"))
        let vocabulary = try JSONDecoder().decode([String:Int64].self, from: Data(contentsOf: model.appendingPathComponent("vocab.json")))
        let names = try voices("kitten-pico-es").map(\.providerVoice)
        XCTAssertEqual(names.count, 4)
        XCTAssertEqual(Set(names), Set(["elena","mateo","pablo","sofia"]))
        XCTAssertThrowsError(try ReaderNeuralKittenArchive.matrix("unknown", in:model.appendingPathComponent("voices.npz")))
        XCTAssertThrowsError(try ReaderNeuralKittenArchive.matrix("elena", in:model.appendingPathComponent("missing.npz")))
        for name in names {
            let data = try ReaderNeuralKittenArchive.matrix(name, in: model.appendingPathComponent("voices.npz"))
            let reference = try Data(contentsOf: model.appendingPathComponent("Matrices").appendingPathComponent(name + ".f32"))
            XCTAssertEqual(data,reference, "Native importer differs from independently verified matrix: " + name)
            XCTAssertEqual(data.count, 510 * 256 * MemoryLayout<Float>.stride)
            guard data.count == 510 * 256 * MemoryLayout<Float>.stride else { continue }
            var matrix = [Float](repeating: 0, count: 510 * 256)
            _ = matrix.withUnsafeMutableBytes { data.copyBytes(to: $0) }
            let engine = try ReaderNeuralKittenSession(model: model.appendingPathComponent("model.onnx"), vocabulary: vocabulary, voiceEmbedding: matrix)
            func render() throws -> Data {
                let samples = try engine.render(spanish: "Hoy continuamos leyendo el libro.", frontend: frontend, cancelled: { false })
                var pcm = ReaderLocalPCM(limit: 1_440_044)
                try pcm.append(samples, cancelled: { false })
                return try pcm.finish(cancelled: { false })
            }
            verify(try render(), name)
            XCTAssertThrowsError(try engine.render(spanish: "Hola.", frontend: frontend, cancelled: { true }))
            verify(try render(), name + ":recovery")
        }
    }
    // Synthetic reader corpus, no user text and no network during rendering.
    func testKittenBeta500204ReaderCorpus() throws {
        let assets = try root()
        let model = assets.appendingPathComponent("Kitten")
        let frontend = try ReaderNeuralLocalG2P(root: assets.appendingPathComponent("G2P"))
        let vocabulary = try JSONDecoder().decode([String:Int64].self, from: Data(contentsOf: model.appendingPathComponent("vocab.json")))
        let names = try voices("kitten-pico-es").map(\.providerVoice)
        XCTAssertEqual(Set(names), Set(["elena","mateo","pablo","sofia"]))
        let cases: [(String,String)] = [
            ("baseline", "Hoy continuamos leyendo el libro."),
            ("multiline", "Capítulo primero.\nLa mañana era clara y los vecinos se saludaban al pasar por la plaza.\nElla abrió su cuaderno."),
            ("quotes", "«Buenos días», dijo Ana. “Hoy es 18 de diciembre”, respondió él."),
            ("numbers", "El precio es 12,45 euros. Las reservas alcanzaron el 30 % y el barco llegó a las 9."),
            ("dialogue", "—¿Quieres venir conmigo? —preguntó. ¡Claro que sí! [Capítulo 2]"),
            ("apostrophe", "La palabra d’Artagnan y la edición de 2026 aparecen en el índice."),
            ("long", "La lectura empezó despacio y después siguió sin interrupciones. Era un día tranquilo y las ventanas estaban abiertas.")
        ]
        for name in names {
            let data = try ReaderNeuralKittenArchive.matrix(name, in: model.appendingPathComponent("voices.npz"))
            var matrix = [Float](repeating: 0, count: 510 * 256)
            XCTAssertEqual(data.count, matrix.count * MemoryLayout<Float>.stride)
            _ = matrix.withUnsafeMutableBytes { data.copyBytes(to: $0) }
            let start = Date()
            let engine = try ReaderNeuralKittenSession(model: model.appendingPathComponent("model.onnx"), vocabulary: vocabulary, voiceEmbedding: matrix)
            print("BETA_KITTEN_OPEN \(name) ms=\(Int(Date().timeIntervalSince(start)*1000))")
            for (id, phrase) in cases {
                XCTAssertLessThanOrEqual(phrase.utf16.count, 120)
                do {
                    let started = Date()
                    let samples = try engine.render(spanish: phrase, frontend: frontend, cancelled: { false })
                    var pcm = ReaderLocalPCM(limit: 1_440_044)
                    try pcm.append(samples, cancelled: { false })
                    let data = try pcm.finish(cancelled: { false })
                    verify(data, name + ":" + id)
                    print("BETA_KITTEN_PASS \(name) \(id) ms=\(Int(Date().timeIntervalSince(started)*1000)) duration=\(Double(samples.count)/24000)")
                } catch {
                    print("BETA_KITTEN_FAIL \(name) \(id) \(String(reflecting: error))")
                    XCTFail("Kitten \(name), corpus \(id): \(String(reflecting: error))")
                }
            }
        }
    }
}
