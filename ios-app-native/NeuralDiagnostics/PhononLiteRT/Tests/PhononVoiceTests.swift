import XCTest
@testable import PhononProbe

final class PhononVoiceTests: XCTestCase {
    func testExactFiveVoices() throws {
        let model = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "phonon_int8", withExtension: "litertlm"))
        let engine = try PhononLiteRTProbe(model: model)
        for voice in PhononLiteRTProbe.expected {
            let samples = try engine.render("This is a sample of a neural voice.", voice: voice)
            XCTAssertGreaterThan(samples.count, 2400, voice)
            print("PHONON_IOS_VOICE \(voice) samples=\(samples.count)")
        }
        XCTAssertThrowsError(try engine.render("Hello.", voice: "not-an-approved-voice"))
    }
}
