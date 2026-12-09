import Foundation
@main struct Smoke {
    static func main() {
        typealias G = ReaderNeuralReadingGate
        let a = G.Choice(voice: "fixture:voice", packages: ["p1", "p2"])
        let old = G.Choice(voice: a.voice, packages: ["p1"])
        let approved = [a.voice: a.packages]
        let runtime = G.Runtime(choice: a, uses: [.reading, .audio, .daisy], offline: true)
        func resolve(_ c: G.Choice? = a, _ use: G.Use = .reading,
                     _ manifest: [String: Set<String>] = approved,
                     _ installed: Set<String> = a.packages, _ runtimes: [G.Runtime] = [runtime]) -> G.Decision {
            G.resolve(c, use: use, approved: manifest, installed: installed, runtimes: runtimes)
        }
        precondition(resolve(nil) == .existingEngine)
        precondition(resolve(a, .reading, [:]) == .denied)
        precondition(resolve(old) == .needsReselection)
        precondition(resolve(a, .reading, approved, ["p1"]) == .needsInstall)
        precondition(resolve(a, .preview) == .unsupported)
        precondition(resolve(a, .reading, approved, a.packages, []) == .unsupported)
        precondition(resolve(a, .reading, approved, a.packages, [runtime, runtime]) == .unsupported)
        precondition(resolve(a, .reading, approved, a.packages, [.init(choice: a, uses: [.reading], offline: false)]) == .unsupported)
        for use in [G.Use.reading, .audio, .daisy] { precondition(resolve(a, use) == .ready(a)) }
        var playback = G.Playback(position: 10)
        precondition(playback.begin(until: 9) == nil)
        let first = playback.begin(until: 20)!
        precondition(playback.position == 10)
        playback.stop(); precondition(!playback.completed(first) && playback.position == 10)
        let second = playback.begin(until: 20)!
        playback.seek(40); precondition(!playback.completed(second) && playback.position == 40)
        let third = playback.begin(until: 50)!
        let fourth = playback.begin(until: 60)!
        precondition(!playback.completed(third) && playback.position == 40)
        precondition(playback.completed(fourth) && playback.position == 60)
        precondition(!playback.completed(fourth))
        print("Reader neural reading gate: 18 checks passed")
    }
}
