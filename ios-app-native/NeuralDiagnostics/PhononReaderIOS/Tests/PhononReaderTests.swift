import XCTest
@testable import PhononReaderProbe

final class PhononReaderTests: XCTestCase {
    private func check(_ wav: Data) {
        XCTAssertGreaterThan(wav.count, 2444)
        XCTAssertLessThanOrEqual(wav.count, 1_440_044)
        XCTAssertEqual(Array(wav.prefix(4)), Array("RIFF".utf8))
        XCTAssertEqual(Array(wav[24..<28]), [192,93,0,0])
        XCTAssertTrue(wav.dropFirst(44).contains(where:{$0 != 0}))
    }
    func testFiveReaderVoices() throws {
        let model = try XCTUnwrap(Bundle(for:Self.self).url(forResource:"phonon_int8",withExtension:"litertlm"))
        let engine = try ReaderNeuralPhononLiteRTEngine(model:model)
        XCTAssertEqual(ReaderNeuralPhononLiteRTEngine.voices,["freya","claire","lukas","sofia","lucas"])
        for voice in ReaderNeuralPhononLiteRTEngine.voices.sorted() {
            check(try engine.wav("Today we continue reading the book.",voice:voice,cancelled:{false}))
            XCTAssertThrowsError(try engine.wav("Cancelled.",voice:voice,cancelled:{true}))
            var checks = 0
            XCTAssertThrowsError(try engine.wav("Discard this result.",voice:voice,cancelled:{ checks += 1; return checks > 1 }))
            check(try engine.wav("Reading resumes now.",voice:voice,cancelled:{false}))
            print("PHONON_READER_WAV_OK " + voice)
        }
        XCTAssertThrowsError(try engine.wav("Hello.",voice:"unknown",cancelled:{false}))
        try engine.close()
        XCTAssertThrowsError(try engine.wav("Hello.",voice:"freya",cancelled:{false}))
        XCTAssertThrowsError(try ReaderNeuralPhononLiteRTEngine(model:model.deletingLastPathComponent().appendingPathComponent("missing.litertlm")))
    }
}
