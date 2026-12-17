import Darwin
import Foundation
import XCTest

private final class ResultBox {
    let expectation: XCTestExpectation
    var result: Int32 = -1
    init(_ expectation: XCTestExpectation) { self.expectation = expectation }
}
private typealias Completion = @convention(c) (UnsafeMutableRawPointer?, Int32) -> Void
private typealias Probe = @convention(c) (UnsafePointer<CChar>?, UnsafeMutableRawPointer?, Completion) -> Void

final class OptionalPhononTests: XCTestCase {
    func testCompatibleHostAndFiveVoices() throws {
        XCTAssertEqual(Bundle.main.bundleIdentifier, "com.tifloacosta.diagnostic.phononoptional")
        guard #available(iOS 18, *) else {
            // No dlopen of the newer framework on older devices.
            print("PHONON_OPTIONAL_LEGACY_HOST: no load attempted")
            return
        }
        let folder = try XCTUnwrap(Bundle.main.privateFrameworksURL)
        let binary = folder.appendingPathComponent("OptionalPhononRuntime.framework/OptionalPhononRuntime")
        XCTAssertTrue(FileManager.default.fileExists(atPath: binary.path))
        let handle = try XCTUnwrap(dlopen(binary.path, RTLD_NOW | RTLD_LOCAL), "Embedded runtime could not load")
        // Intentionally do not dlclose: asynchronous SDK code may remain alive.
        let symbol = try XCTUnwrap(dlsym(handle, "tiflo_phonon_optional_probe"))
        let run = unsafeBitCast(symbol, to: Probe.self)
        let models = try XCTUnwrap(Bundle.main.url(forResource: "ModelBundle", withExtension: nil))
        let finished = expectation(description: "All five real voices generated finite non-silent audio")
        let box = ResultBox(finished)
        let retained = Unmanaged.passRetained(box).toOpaque()
        models.path.withCString { path in
            run(path, retained) { context, status in
                guard let context = context else { return }
                let box = Unmanaged<ResultBox>.fromOpaque(context).takeRetainedValue()
                box.result = status
                box.expectation.fulfill()
            }
        }
        wait(for: [finished], timeout: 900)
        XCTAssertEqual(box.result, 0)
    }
}
