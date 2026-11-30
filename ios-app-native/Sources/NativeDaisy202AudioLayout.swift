import Foundation

/// Produces the NCC and SMIL 1.0 documents of a DAISY 2.02 audioNCC book.
/// One SMIL per NCC heading, with the heading's text ID linked to the
/// original recorded clips in reading order.
enum NativeDaisy202AudioLayout {
    struct Clip {
        let file: String
        let duration: TimeInterval
    }
    struct Chapter {
        let title: String
        let clips: [Clip]
        let level: Int?

        init(title: String, clips: [Clip], level: Int? = nil) {
            self.title = title
            self.clips = clips
            self.level = level
        }
    }
    struct Documents {
        let ncc: String
        let smils: [String: String]
        let files: [String]
    }

    private static func xml(_ value: String) -> String {
        let valid = value.unicodeScalars.filter { scalar in
            switch scalar.value {
            case 0x9, 0xA, 0xD, 0x20...0xD7FF, 0xE000...0xFFFD, 0x10000...0x10FFFF:
                return true
            default:
                return false
            }
        }
        return String(String.UnicodeScalarView(valid)).replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;")
            .replacingOccurrences(of: "\"", with: "&quot;")
            .replacingOccurrences(of: "'", with: "&apos;")
    }

    static func render(title: String, identifier: String, language: String,
                       chapters: [Chapter], date: String) -> Documents? {
        // Use the same millisecond precision for metadata and serialized SMIL
        // so elapsed time cannot drift across multiple chapters.
        let chapters = chapters.filter { !$0.clips.isEmpty }.map { chapter in
            Chapter(title: chapter.title, clips: chapter.clips.map {
                Clip(file: $0.file, duration: ($0.duration * 1000).rounded() / 1000)
            }, level: chapter.level)
        }
        let clips = chapters.flatMap(\.clips)
        guard !chapters.isEmpty, !clips.isEmpty,
              clips.allSatisfy({ $0.duration.isFinite && $0.duration > 0 &&
                  !$0.file.isEmpty && !$0.file.contains("/") &&
                  !$0.file.contains("\\") && !$0.file.contains("..") }),
              Set(clips.map(\.file)).count == clips.count else { return nil }
        let supported: Set<String> = ["es", "en", "pt", "fr", "de", "it"]
        let lang = supported.contains(language) ? language : "es"
        let totalSeconds = clips.reduce(0.0) { $0 + $1.duration }
        guard totalSeconds.isFinite, totalSeconds > 0,
              totalSeconds < Double(Int.max / 2) else { return nil }
        let fixedLocale = Locale(identifier: "en_US_POSIX")
        func duration(_ seconds: Double) -> String {
            String(format: "%.3fs", locale: fixedLocale, seconds)
        }
        func clock(_ seconds: Double) -> String {
            let rounded = Int(ceil((seconds * 1000).rounded() / 1000))
            return String(format: "%02d:%02d:%02d",
                          rounded / 3600, (rounded / 60) % 60, rounded % 60)
        }
        let whole = clock(totalSeconds)
        func smilName(_ chapter: Int) -> String {
            String(format: "section%04d.smil", chapter + 1)
        }
        let titleXML = xml(title)
        let levels = chapters.enumerated().map { index, item in
            index == 0 ? 1 : max(1, min(6, item.level ?? 2))
        }
        let nav = chapters.enumerated().map { chapter, item in
            let tag = "h\(levels[chapter])"
            let semanticClass = chapter == 0 ? "title" : "section"
            return "<\(tag) class=\"\(semanticClass)\" id=\"nav\(chapter + 1)\"><a href=\"\(smilName(chapter))#text\(chapter + 1)\">\(xml(item.title))</a></\(tag)>"
        }.joined(separator: "\n")
        let ncc = """
        <?xml version="1.0" encoding="utf-8"?>
        <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Transitional//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd">
        <html xmlns="http://www.w3.org/1999/xhtml" xml:lang="\(lang)" lang="\(lang)">
          <head>
            <title>\(titleXML)</title>
            <meta http-equiv="Content-Type" content="text/html; charset=utf-8" />
            <meta name="dc:identifier" content="\(xml(identifier))" />
            <meta name="dc:title" content="\(titleXML)" />
            <meta name="dc:date" content="\(xml(date))" />
            <meta name="dc:language" content="\(lang)" />
            <meta name="dc:format" content="Daisy 2.02" />
            <meta name="ncc:charset" content="utf-8" />
            <meta name="ncc:generator" content="TifloLector" />
            <meta name="ncc:multimediaType" content="audioNcc" />
            <meta name="ncc:depth" content="\(levels.max() ?? 1)" />
            <meta name="ncc:tocItems" content="\(chapters.count)" />
            <meta name="ncc:pageNormal" content="0" />
            <meta name="ncc:pageFront" content="0" />
            <meta name="ncc:pageSpecial" content="0" />
            <meta name="ncc:totalTime" content="\(whole)" scheme="hh:mm:ss" />
            <meta name="ncc:files" content="\(1 + chapters.count + clips.count)" />
          </head>
          <body>
            \(nav)
          </body>
        </html>
        """

        var counter = 0
        var elapsed = 0.0
        var smils: [String: String] = [:]
        for (chapter, item) in chapters.enumerated() {
            let chapterSeconds = item.clips.reduce(0.0) { $0 + $1.duration }
            var units: [String] = []
            for clip in item.clips {
                counter += 1
                units.append("""
                    <audio id="audio\(counter)" src="\(xml(clip.file))" clip-begin="npt=0.000s" clip-end="npt=\(duration(clip.duration))" />
                    """)
            }
            let chapterID = chapter + 1
            smils[smilName(chapter)] = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE smil PUBLIC "-//W3C//DTD SMIL 1.0//EN" "http://www.w3.org/TR/REC-SMIL/SMIL10.dtd">
            <smil>
              <head>
                <meta name="dc:identifier" content="\(xml(identifier))" />
                <meta name="dc:format" content="Daisy 2.02" />
                <meta name="ncc:totalElapsedTime" content="\(clock(elapsed))" />
                <meta name="ncc:timeInThisSmil" content="\(clock(chapterSeconds))" />
                <layout><region id="textView" /></layout>
              </head>
              <body>
                <seq id="narration\(chapterID)" dur="\(duration(chapterSeconds))">
                  <par id="section\(chapterID)" endsync="last">
                    <text id="text\(chapterID)" src="ncc.html#nav\(chapterID)" />
                    <seq>
                      \(units.joined(separator: "\n"))
                    </seq>
                  </par>
                </seq>
              </body>
            </smil>
            """
            elapsed += chapterSeconds
        }
        return Documents(ncc: ncc, smils: smils, files: clips.map(\.file))
    }
}
