import Foundation

/// Runs the actual DAISY 2.02 XML layout from the app, not a copied template.
@main
struct Daisy202LayoutSmoke {
    static func main() throws {
        let chapters = [
            NativeDaisy202AudioLayout.Chapter(
                title: "Capítulo & Prólogo",
                clips: [.init(file: "audio0001.mp3", duration: 9.25),
                        .init(file: "audio0002.mp3", duration: 2.5)]),
            NativeDaisy202AudioLayout.Chapter(
                title: "Capítulo 2: Final",
                clips: [.init(file: "audio0003.mp3", duration: 5.125)])
        ]
        guard let package = NativeDaisy202AudioLayout.render(
            title: "Novela <Íntegra>\u{0}", identifier: "urn:uuid:123",
            language: "es", chapters: chapters, date: "2026-11-23")
        else { fatalError("Layout returned no DAISY documents") }
        precondition(package.files == [
            "audio0001.mp3", "audio0002.mp3", "audio0003.mp3"
        ], "DAISY 2.02 MP3 sequence changed")

        for xml in [package.ncc] + Array(package.smils.values) {
            let clean = xml.replacingOccurrences(
                of: #"(?is)<!DOCTYPE[^>]*>"#, with: "", options: .regularExpression)
            let parser = XMLParser(data: Data(clean.utf8))
            parser.shouldResolveExternalEntities = false
            precondition(parser.parse(), "DAISY 2.02 XML malformed: " +
                         (parser.parserError?.localizedDescription ?? "unknown"))
        }
        precondition(!package.ncc.contains("\u{0}"), "Invalid XML control character preserved")
        precondition(package.ncc.contains("Novela &lt;Íntegra&gt;"),
                     "XML-escaped title lost")
        precondition(package.ncc.contains("Capítulo &amp; Prólogo"),
                     "Real chapter title lost")
        precondition(package.ncc.contains("section0001.smil#text1") &&
                     package.ncc.contains("section0002.smil#text2"),
                     "NCC must link to the chapter's text ID")
        precondition(package.ncc.contains("name=\"ncc:multimediaType\" content=\"audioNcc\""),
                     "The package is not audio-only")
        precondition(package.ncc.contains("<h1 class=\"title\" id=\"nav1\""), "First NCC heading requires title class")
        precondition(package.ncc.contains("name=\"ncc:tocItems\" content=\"2\""), "Incorrect chapter count")
        precondition(package.ncc.contains("name=\"ncc:files\" content=\"6\""), "Incorrect ZIP member count")
        precondition(package.ncc.contains("name=\"ncc:totalTime\" content=\"00:00:17\""), "Incorrect rounded duration")
        guard let first = package.smils["section0001.smil"],
              let second = package.smils["section0002.smil"],
              package.smils.count == 2 else { fatalError("Missing SMIL per heading") }
        precondition(first.contains("name=\"ncc:totalElapsedTime\" content=\"00:00:00\""))
        precondition(second.contains("name=\"ncc:totalElapsedTime\" content=\"00:00:12\""))
        precondition(first.contains("dur=\"11.750s\"") && second.contains("dur=\"5.125s\""))
        precondition(first.contains("<text id=\"text1\" src=\"ncc.html#nav1\""))
        precondition(second.contains("<text id=\"text2\" src=\"ncc.html#nav2\""))
        precondition(first.contains("audio0001.mp3") && first.contains("audio0002.mp3") &&
                     !first.contains("audio0003.mp3") && second.contains("audio0003.mp3"))
        precondition(first.contains("clip-end=\"npt=9.250s\"") &&
                     first.contains("clip-end=\"npt=2.500s\"") &&
                     second.contains("clip-end=\"npt=5.125s\""))
        let single = NativeDaisy202AudioLayout.render(
            title: "Una pista", identifier: "urn:uuid:single", language: "en",
            chapters: [.init(title: "Sección única",
                clips: [.init(file: "audio0001.mp3", duration: 1.25)])],
            date: "2026-11-23")
        precondition(single?.smils["section0001.smil"]?.contains("id=\"text1\"") == true &&
                     single?.ncc.contains("section0001.smil#text1") == true &&
                     single?.ncc.contains("name=\"ncc:files\" content=\"3\"") == true,
                     "Single-track DAISY has missing navigation")

        let unsafe = NativeDaisy202AudioLayout.render(
            title: "No válido", identifier: "urn:uuid:unsafe", language: "es",
            chapters: [.init(title: "Capítulo", clips: [
                .init(file: "../audio.mp3", duration: 2)])], date: "2026-11-23")
        precondition(unsafe == nil, "The layout accepted an unsafe file path")
        let duplicate = NativeDaisy202AudioLayout.render(
            title: "Duplicado", identifier: "urn:uuid:dup", language: "es",
            chapters: [.init(title: "Capítulo", clips: [
                .init(file: "audio.mp3", duration: 2),
                .init(file: "audio.mp3", duration: 3)])], date: "2026-11-23")
        precondition(duplicate == nil, "Duplicate ZIP member paths accepted")
        print("DAISY 2.02 XML layout: multi-chapter, single-track and unsafe cases passed.")
    }
}
