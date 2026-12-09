import Foundation
@main struct RuntimeOwnerSmoke {
    static func main() throws {
        typealias O = ReaderNeuralRuntimeOwner<Int, String>
        typealias G = ReaderNeuralReadingGate
        let c = G.Choice(voice: "fixture:voice", packages: ["p"])
        let stored = ReaderNeuralSelection.Stored.neural(c)
        var events: [String] = [], present = true, partial = false, closeFails = false
        let a = O.Adapter(runtime: .init(choice: c, uses: [.reading, .audio, .daisy], offline: true), fragmentLimit: 12,
            open: { _ in events.append("open"); return partial ? .failedPartial("h") : .opened("h") },
            render: { h, text, _ in
                precondition(h == "h" && text == "Hola 😀")
                events.append("render")
                var pcm = ReaderLocalPCM(limit: 100); try pcm.append([0.25, -0.25], cancelled: { false }); return try pcm.finish(cancelled: { false })
            }, close: { _ in events.append("close"); if closeFails { throw CocoaError(.fileWriteUnknown) } })
        let o = O(approved: [c.voice: c.packages], adapters: [a], installed: { _ in present },
            acquire: { _ in events.append("acquire"); return 1 }, release: { _ in events.append("release") })
        precondition(o.choices(use: .preview).isEmpty && o.choices(use: .reading) == [c])
        precondition(o.start(.invalid, use: .reading) == .blocked(.denied))
        precondition(o.start(.existingEngine, use: .reading) == .blocked(.existingEngine))
        precondition(o.start(stored, use: .preview) == .blocked(.unsupported))
        present = false; precondition(o.start(stored, use: .reading) == .blocked(.needsInstall)); present = true
        precondition(events.isEmpty)
        for use: G.Use in [.reading, .audio, .daisy] {
            guard case .started(let id, let limit) = o.start(stored, use: use) else { fatalError() }
            precondition(limit == 12 && o.start(stored, use: use) == .busy)
            do { _ = try o.render(UUID(), text: "Hola 😀", cancelled: {false}); fatalError() } catch O.Failure.stale {}
            do { _ = try o.render(id, text: String(repeating: "a", count: 13), cancelled: {false}); fatalError() } catch O.Failure.fragmentTooLong {}
            let audio = try o.render(id, text: "Hola 😀", cancelled: {false}); precondition(ReaderNeuralAudioContract.validate(audio)?.frames == 2)
            let closed = try o.close(id); precondition(closed)
            let duplicate = try o.close(id); precondition(!duplicate)
        }
        precondition(events == Array(repeating: ["acquire", "open", "render", "close", "release"], count: 3).flatMap{$0})
        events = []; partial = true; closeFails = true
        guard case .cleanupRequired(let id) = o.start(stored, use: .reading) else { fatalError() }
        precondition(events == ["acquire", "open", "close"] && o.start(stored, use: .reading) == .busy)
        do { _ = try o.render(id, text: "Hola 😀", cancelled: {false}); fatalError() } catch O.Failure.stale {}
        closeFails = false; let closed = try o.close(id); precondition(closed)
        precondition(events == ["acquire", "open", "close", "close", "release"])
        let duplicate = O(approved: [c.voice:c.packages], adapters: [a,a], installed: {_ in true}, acquire: {_ in fatalError()}, release: {_ in fatalError()})
        precondition(duplicate.choices(use: .reading).isEmpty && duplicate.start(stored, use: .reading) == .blocked(.unsupported))
        print("Neural runtime owner smoke passed")
    }
}
