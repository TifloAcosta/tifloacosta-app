import Foundation
import PhononTTS

// Diagnostic C ABI: no SDK types or symbols in the iOS 17 host.
// The framework remains loaded for the life of this test process.
@_cdecl("tiflo_phonon_optional_probe")
public func tifloPhononOptionalProbe(
    _ modelPath: UnsafePointer<CChar>?,
    _ context: UnsafeMutableRawPointer?,
    _ complete: @escaping @convention(c) (UnsafeMutableRawPointer?, Int32) -> Void
) {
    guard let modelPath = modelPath else { complete(context, 1); return }
    let source = URL(fileURLWithPath: String(cString: modelPath), isDirectory: true)
    let root = FileManager.default.temporaryDirectory.appendingPathComponent("phonon-optional-" + UUID().uuidString)
    Task {
        defer { try? FileManager.default.removeItem(at: root) }
        do {
            let installed = try PhononModels.install(bundled: source, to: root)
            let engine = try await Phonon.load(models: installed, language: .english, computeUnit: .cpu)
            let expected = ["freya", "claire", "lukas", "sofia", "lucas"]
            guard Set(expected).isSubset(of: Set(engine.voices)), Set(engine.languages) == ["en"] else {
                print("PHONON_OPTIONAL_BAD_CATALOG", engine.voices, engine.languages)
                complete(context, 2); return
            }
            for voice in expected {
                try await engine.setVoice(voice)
                let samples = try await engine.synthesize("Hello. This is a local voice test.")
                guard samples.count > 2400, samples.allSatisfy({ $0.isFinite }),
                      samples.contains(where: { abs($0) > 0.00001 }) else {
                    print("PHONON_OPTIONAL_BAD_AUDIO", voice)
                    complete(context, 3); return
                }
                print("PHONON_OPTIONAL_AUDIO", voice, samples.count)
            }
            print("PHONON_OPTIONAL_PASS: five actual voices on CPU")
            complete(context, 0)
        } catch {
            print("PHONON_OPTIONAL_ERROR", error)
            complete(context, 4)
        }
    }
}
