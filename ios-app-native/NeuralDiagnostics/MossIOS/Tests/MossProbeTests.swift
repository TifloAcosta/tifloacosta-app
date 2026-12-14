import Foundation
import XCTest
@testable import MossProbe

final class MossProbeTests: XCTestCase {
    func testSevenLanguagesAndCancellation() throws {
        let root = try XCTUnwrap(Bundle.main.resourceURL).appendingPathComponent("Models")
        let pins = try XCTUnwrap(Bundle.main.url(forResource: "moss-pins", withExtension: "json"))
        let engine = try MossReaderProbe(root: root, pins: pins)
        let phrases = [
            "es":"Hoy continuamos leyendo el libro.",
            "en":"Today we continue reading the book.",
            "de":"Heute lesen wir das Buch weiter.",
            "fr":"Aujourd'hui, nous continuons à lire le livre.",
            "it":"Oggi continuiamo a leggere il libro.",
            "pt":"Hoje continuamos a ler o livro.",
            "zh":"今天我们继续读这本书。"
        ]
        for locale in phrases.keys.sorted() {
            let audio = try engine.wav(phrases[locale]!, cancelled: { false })
            XCTAssertGreaterThan(audio.count, 2444, locale)
            XCTAssertEqual(Array(audio.prefix(4)), Array("RIFF".utf8))
            XCTAssertEqual(Array(audio[24..<28]), [192,93,0,0], "24 kHz")
            var peak = 0
            for i in stride(from:44,to:audio.count-1,by:2) {
                peak = max(peak,abs(Int(Int16(bitPattern:UInt16(audio[i]) | UInt16(audio[i+1])<<8))))
            }
            XCTAssertGreaterThan(peak, 3, locale)
            XCTAssertLessThanOrEqual(peak, 31130, locale)
            print("MOSS_IOS_WAV \(locale) bytes=\(audio.count) peak=\(peak)")
        }
        XCTAssertThrowsError(try engine.wav("Cancel.", cancelled: { true }))
        XCTAssertGreaterThan(try engine.wav("Continue reading.", cancelled: {false}).count, 2444)
    }
}
