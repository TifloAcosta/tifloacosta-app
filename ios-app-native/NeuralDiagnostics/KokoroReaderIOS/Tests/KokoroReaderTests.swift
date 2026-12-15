import Foundation
import XCTest
@testable import KokoroProbe

final class KokoroReaderTests: XCTestCase {
    func test18RetainedInternationalVoices() throws {
        let root = try XCTUnwrap(Bundle.main.resourceURL).appendingPathComponent("Assets")
        let files = ReaderNeuralSpanishAdapter.ModelFiles(
            model: root.appendingPathComponent("model_int8.onnx"),
            voices: root.appendingPathComponent("voices.bin"),
            tokens: root.appendingPathComponent("tokens.txt"),
            encoder: root.appendingPathComponent("g2p_encoder_int8.onnx"),
            decoder: root.appendingPathComponent("g2p_decoder_int8.onnx"),
            tokenizer: root.appendingPathComponent("g2p_tokenizer.json"))
        let engine: any ReaderNeuralSpanishAdapter.Engine
        switch ReaderNeuralKokoroEngine.open(files) {
        case .ready(let e): engine = e
        case .cleanFailure(let error): throw error
        case .partialFailure(let e): try e.close(); throw NSError(domain:"KokoroProbe",code:1)
        }
        defer { try? engine.close() }
        let samples = [
            "it": ["Oggi continuiamo a leggere il libro.", "Questa è una nuova voce."],
            "ja": ["今日は本の続きを読みます。", "これは新しい声です。"],
            "pt-BR": ["Hoje continuamos a ler o livro.", "Esta é uma nova voz."],
            "zh-CN": ["今天我们继续读这本书。", "这是一个新的声音。"]
        ]
        let all = ReaderNeuralKokoroInventory.diagnosticVariants
        XCTAssertEqual(all.count,50)
        let entries = ReaderNeuralKokoroInventory.releaseEntries.filter { (35...52).contains($0.sid) }
        XCTAssertEqual(entries.map(\.sid),Array(35...52))
        for sid in 31...34 {
            XCTAssertNil(ReaderNeuralKokoroInventory.diagnosticLanguage(sid:sid))
            XCTAssertThrowsError(try engine.render("Hello.",sid:sid,cancelled:{false}))
        }
        func verify(_ text: String, _ sid: Int) throws {
            let pcm = try engine.render(text,sid:sid,cancelled:{false})
            XCTAssertGreaterThan(pcm.count,1200)
            XCTAssertTrue(pcm.allSatisfy(\.isFinite))
            XCTAssertGreaterThan(pcm.map{abs($0)}.max() ?? 0,0.0001)
            var wave = ReaderLocalPCM(limit:1_440_044)
            try wave.append(pcm,cancelled:{false})
            let data = try wave.finish(cancelled:{false})
            XCTAssertGreaterThan(data.count,2444)
            XCTAssertEqual(Array(data.prefix(4)),Array("RIFF".utf8))
            XCTAssertEqual(Array(data[24..<28]),[192,93,0,0])
            print("KOKORO_IOS_WAV sid=\(sid) bytes=\(data.count)")
        }
        for entry in entries {
            for phrase in try XCTUnwrap(samples[entry.locale]) {
                try verify(phrase,entry.sid)
            }
        }
        XCTAssertThrowsError(try engine.render("Questa è una nuova voce.",sid:35,cancelled:{true}))
        try verify("Questa è una nuova voce.",35)
        XCTAssertThrowsError(try engine.render("123",sid:35,cancelled:{false}))
    }
}
