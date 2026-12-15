import SwiftUI
@main struct KokoroProbeApp: App {
    var body: some Scene { WindowGroup { Text("Kokoro diagnostics only") } }
}
// Exact engine interface only; not a substitute for testing installer leases
// or the complete application runtime owner.
enum ReaderNeuralSpanishAdapter {
    struct Variant { let voice: String; let sid: Int }
    struct ModelFiles {
        let model: URL; let voices: URL; let tokens: URL
        let encoder: URL; let decoder: URL; let tokenizer: URL
    }
    protocol Engine: AnyObject {
        func render(_ text: String, sid: Int, cancelled: () -> Bool) throws -> [Float]
        func close() throws
    }
    enum Open {
        case ready(any Engine)
        case cleanFailure(Error)
        case partialFailure(any Engine)
    }
}
