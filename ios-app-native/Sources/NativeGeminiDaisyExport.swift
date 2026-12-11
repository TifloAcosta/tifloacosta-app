import Foundation
import ZIPFoundation

/// DAISY 3 audio + full text with paragraph-level SMIL alignment.
/// Each audio clip is one actual generated segment, never a fabricated timestamp.
enum NativeGeminiDaisyExport {
    static func escape(_ value: String) -> String {
        value.replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;")
            .replacingOccurrences(of: "\"", with: "&quot;")
            .replacingOccurrences(of: "'", with: "&apos;")
    }

    static func clock(_ seconds: Double) -> String {
        let hours = Int(seconds) / 3600
        let minutes = (Int(seconds) / 60) % 60
        let remaining = seconds - Double(hours * 3600 + minutes * 60)
        return String(format: "%02d:%02d:%06.3f", hours, minutes, remaining)
    }


    struct TextUnit {
        let text: String
        let heading: String?
        var level: Int? = nil
    }

    /// Only explicit heading lines qualify. Preserve every original character.
    /// Split headings into separate spoken units so NCX points to an exact SMIL par.
    static func units(_ text: String, engine: NativeGeminiAudioExport.Engine = .gemini, sourceFormat: String? = nil, localFragmentLimit: Int? = nil) throws -> [TextUnit] {
        if let localFragmentLimit {
            guard engine == .system, (2...1200).contains(localFragmentLimit),
                  !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                throw NativeGeminiAudioExport.ExportError.unsupportedFormat
            }
        } else {
            _ = try NativeGeminiAudioExport.chunks(text, engine: engine)
        }
        let limit = localFragmentLimit ?? NativeGeminiAudioExport.chunkSize
        func size(_ value: String) -> Int { localFragmentLimit == nil ? value.count : value.utf16.count }
        let pattern = #"^(?i:capítulo|capitulo|sección|seccion)[ \t]+[0-9IVXLCDM]+(?:[.: -]|$)"#
        var result: [TextUnit] = []
        let lines = text.components(separatedBy: "\n")
        let spokenLines = NativeReaderHeadingDisplay.mask(in: text, format: sourceFormat).components(separatedBy: "\n")
        for (index, line) in lines.enumerated() {
            let suffix = index == lines.count - 1 ? "" : "\n"
            let spokenLine = spokenLines[index]
            let unit = spokenLine + suffix
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            let markerCount = trimmed.prefix(while: { $0 == "#" }).count
            let sourceLevel = (1...6).contains(markerCount) ? markerCount : 1
            let recognized = spokenLine != line || trimmed
                .range(of: pattern, options: .regularExpression) != nil
            if recognized && !line.trimmingCharacters(in: .whitespaces).isEmpty,
               let localFragmentLimit, size(unit) > limit {
                guard let pieces = ReaderNeuralTextFragments.exportParts(unit, limit: localFragmentLimit),
                      let first = pieces.firstIndex(where: { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty })
                else { throw NativeGeminiAudioExport.ExportError.unsupportedFormat }
                for (index, piece) in pieces.enumerated() {
                    result.append(TextUnit(text: piece,
                        heading: index == first ? spokenLine.trimmingCharacters(in: .whitespaces) : nil,
                        level: index == first ? sourceLevel : nil))
                }
            } else if recognized && !line.trimmingCharacters(in: .whitespaces).isEmpty &&
                size(unit) <= limit {
                result.append(TextUnit(text: unit,
                           heading: spokenLine.trimmingCharacters(in: .whitespaces), level: sourceLevel))
            } else if !unit.isEmpty {
                // Group ordinary lines into <=1,200-character text units.
                if !result.isEmpty && result[result.count - 1].heading == nil &&
                    size(result[result.count - 1].text) + size(unit) <= limit {
                    let previous = result.removeLast()
                    result.append(TextUnit(text: previous.text + unit, heading: nil))
                } else if size(unit) <= limit {
                    result.append(TextUnit(text: unit, heading: nil))
                } else {
                    let chunks: [String]
                    if let localFragmentLimit {
                        guard let parts = ReaderNeuralTextFragments.exportParts(unit, limit: localFragmentLimit) else {
                            throw NativeGeminiAudioExport.ExportError.unsupportedFormat
                        }
                        chunks = parts
                    } else {
                        chunks = try NativeGeminiAudioExport.chunks(unit, engine: engine)
                    }
                    for chunk in chunks { result.append(TextUnit(text: chunk, heading: nil)) }
                }
            }
        }
        return result
    }


    /// DAISY 2.02 audio/NCC sections keep original generated MP3 clips.
    /// No full text is bundled: Voice Dream treats full-text DAISY as TTS.
    private struct AudioOnlyChapter {
        var title: String
        var clips: [(file: String, duration: Double)]
        var level: Int? = nil
    }

    /// A second export profile for DAISY 2.02 audiobook players. It reuses
    /// the *same* speech-generation loop and never substitutes another voice.
    private static func packageAudioOnly202(
        working: URL, title: String, identifier: String, language: String,
        chapters: [AudioOnlyChapter], totalSeconds: Double
    ) throws -> URL {
        let validChapters = chapters.filter { !$0.clips.isEmpty }
        guard !validChapters.isEmpty, totalSeconds > 0 else {
            throw NativeGeminiAudioExport.ExportError.empty
        }
        // The layout is shared with executable DAISY 2.02 XML tests, not a
        // separate approximation of what the export actually writes to ZIP.
        let date = String(ISO8601DateFormatter().string(from: Date()).prefix(10))
        let layoutChapters = validChapters.map { chapter in
            NativeDaisy202AudioLayout.Chapter(
                title: chapter.title,
                clips: chapter.clips.map {
                    NativeDaisy202AudioLayout.Clip(file: $0.file, duration: $0.duration)
                }, level: chapter.level)
        }
        guard let layout = NativeDaisy202AudioLayout.render(
            title: title, identifier: identifier, language: language,
            chapters: layoutChapters, date: date)
        else { throw NativeGeminiAudioExport.ExportError.unsupportedFormat }
        let ncc = layout.ncc
        let smils = layout.smils
        let allClips = validChapters.flatMap(\.clips)
        try ncc.write(to: working.appendingPathComponent("ncc.html"),
                      atomically: true, encoding: .utf8)
        for (name, smil) in smils {
            try Task.checkCancellation()
            try smil.write(to: working.appendingPathComponent(name),
                           atomically: true, encoding: .utf8)
        }

        let output = try NativeGeminiAudioExport.destination(
            title: title + " DAISY 2.02 audio", fileExtension: "zip")
        var verified = false
        defer { if !verified { try? FileManager.default.removeItem(at: output) } }
        guard let archive = Archive(url: output, accessMode: .create) else {
            throw NativeGeminiAudioExport.ExportError.unsupportedFormat
        }
        try archive.addEntry(with: "ncc.html", relativeTo: working, compressionMethod: .deflate)
        for name in smils.keys.sorted() {
            try Task.checkCancellation()
            try archive.addEntry(with: name, relativeTo: working, compressionMethod: .deflate)
        }
        for clip in allClips {
            try Task.checkCancellation()
            guard FileManager.default.fileExists(atPath:
                working.appendingPathComponent(clip.file).path) else {
                throw NativeGeminiAudioExport.ExportError.unsupportedFormat
            }
            try archive.addEntry(with: clip.file, relativeTo: working,
                                 compressionMethod: .deflate)
        }
        try NativeDaisyPackageVerifier.validateAudioOnly202(output)
        try Task.checkCancellation()
        verified = true
        return output
    }

    /// A plain MP3 audiobook ZIP for players that ignore audio in full-text DAISY.
    /// Move the files already synthesized for this export into numbered entries;
    /// do not synthesize, decode or encode them a second time.
    private static func packageMP3Audiobook(
        working: URL, title: String, clips: [String]
    ) throws -> URL {
        guard !clips.isEmpty, Set(clips).count == clips.count else {
            throw NativeGeminiAudioExport.ExportError.unsupportedFormat
        }
        let manager = FileManager.default
        var numberedFiles: [String] = []
        for (index, file) in clips.enumerated() {
            try Task.checkCancellation()
            guard URL(fileURLWithPath: file).lastPathComponent == file,
                  file.lowercased().hasSuffix(".mp3") else {
                throw NativeGeminiAudioExport.ExportError.unsupportedFormat
            }
            let source = working.appendingPathComponent(file)
            let filename = String(format: "%04d.mp3", index + 1)
            let target = working.appendingPathComponent(filename)
            guard manager.fileExists(atPath: source.path),
                  (try source.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0) > 0,
                  !manager.fileExists(atPath: target.path) else {
                throw NativeGeminiAudioExport.ExportError.unsupportedFormat
            }
            try manager.moveItem(at: source, to: target)
            numberedFiles.append(filename)
        }
        let output = try NativeGeminiAudioExport.destination(
            title: title + " MP3", fileExtension: "zip")
        var verified = false
        defer { if !verified { try? manager.removeItem(at: output) } }
        guard let archive = Archive(url: output, accessMode: .create) else {
            throw NativeGeminiAudioExport.ExportError.unsupportedFormat
        }
        for filename in numberedFiles {
            try Task.checkCancellation()
            try archive.addEntry(with: filename, relativeTo: working,
                                 compressionMethod: .deflate)
        }
        try NativeDaisyPackageVerifier.validateVoiceDreamMP3Zip(output)
        try Task.checkCancellation()
        verified = true
        return output
    }

    static func generate(text: String, title: String, voice: String,
                         engine: NativeGeminiAudioExport.Engine = .gemini,
                         speed: Double = 1.0, pitch: Float = 1.0,
                         language: String = "es",
                         audioOnly202: Bool = false,
                         mp3AudiobookZip: Bool = false, sourceFormat: String? = nil,
                         headingVoice: String? = nil,
                         localSynthesizer: NativeGeminiAudioExport.LocalSynthesizer? = nil,
                         localFragmentLimit: Int? = nil,
                         progress: @escaping @MainActor (Int, Int) -> Void) async throws -> URL {
        guard (localSynthesizer == nil) == (localFragmentLimit == nil) else {
            throw NativeGeminiAudioExport.ExportError.unsupportedFormat
        }
        if let localFragmentLimit {
            guard (2...1200).contains(localFragmentLimit), engine == .system,
                  headingVoice == nil || headingVoice == voice else {
                throw NativeGeminiAudioExport.ExportError.unsupportedFormat
            }
        }
        guard !(audioOnly202 && mp3AudiobookZip) else {
            throw NativeGeminiAudioExport.ExportError.unsupportedFormat
        }
        let segments = try units(text, engine: engine, sourceFormat: sourceFormat, localFragmentLimit: localFragmentLimit)
        let uuid = UUID().uuidString
        let working = FileManager.default.temporaryDirectory
            .appendingPathComponent("TifloDaisy-" + uuid, isDirectory: true)
        NativeTemporaryCache.shared.claim(working)
        defer { NativeTemporaryCache.shared.release(working) }
        try FileManager.default.createDirectory(at: working, withIntermediateDirectories: true)
        let identifier = "urn:uuid:" + uuid
        var paragraphs: [String] = []
        var pars: [String] = []
        var manifest: [String] = []
        var totalSeconds = 0.0
        var headingPoints: [(title: String, par: String, level: Int)] = []
        var firstPar = ""
        var sectionLevel = 1
        var audioOnlyChapters = [AudioOnlyChapter(title: title, clips: [])]

        for (index, segment) in segments.enumerated() {
            try Task.checkCancellation()
            let number = index + 1
            let id = "t\(number)"
            let par = "par\(number)"
            let file = "audio\(String(format: "%04d", number)).mp3"
            // Navigation labels may be longer than a local speech request.
            // Narrate the bounded source fragment, not the entire label again.
            let preparedText = localSynthesizer != nil ? segment.text : (segment.heading ?? segment.text)
            let spoken = preparedText.trimmingCharacters(in: .whitespacesAndNewlines)
            // Every text unit must have its own corresponding spoken clip.
            if spoken.isEmpty {
                // Preserve non-spoken whitespace in the full-text DTBook.
                paragraphs.append("<p>\(escape(segment.text))</p>")
                await progress(number, segments.count)
                continue
            }
            if firstPar.isEmpty { firstPar = par }
            if let heading = segment.heading {
                // Keep the book title at level 1; normalize skipped levels without empty sections.
                let requested = min(6, max(2, (segment.level ?? 1) + 1))
                let level = min(requested, sectionLevel + 1)
                headingPoints.append((heading, par, level))
                if audioOnlyChapters.last?.clips.isEmpty == true {
                    // An opening chapter heading must not be announced as the
                    // book title in the NCC; the title remains in metadata.
                    audioOnlyChapters[audioOnlyChapters.count - 1].title = heading
                    audioOnlyChapters[audioOnlyChapters.count - 1].level = segment.level
                } else {
                    audioOnlyChapters.append(AudioOnlyChapter(title: heading, clips: [], level: segment.level))
                }
            }
            let bytes: Data
            if let localSynthesizer, let localFragmentLimit {
                bytes = try await NativeGeminiAudioExport.checkedLocalAudio(preparedText, fragmentLimit: localFragmentLimit, synthesize: localSynthesizer)
            } else {
                bytes = try await NativeGeminiAudioExport.synthesize(
                    spoken, voice: segment.heading == nil ? voice : (headingVoice ?? voice), engine: engine, speed: speed, pitch: pitch)
            }
            let pcm = try NativeGeminiAudioExport.pcm(bytes)
            let duration = Double(pcm.count) / 48000.0 // mono 16-bit PCM at 24 kHz
            guard duration > 0 else { throw NativeGeminiAudioExport.ExportError.empty }
            try NativeGeminiAudioExport.mp3(pcm: pcm)
                .write(to: working.appendingPathComponent(file), options: .atomic)
            if segment.heading != nil, let point = headingPoints.last {
                while sectionLevel >= point.level {
                    paragraphs.append("</level\(sectionLevel)>")
                    sectionLevel -= 1
                }
                sectionLevel = point.level
                paragraphs.append("<level\(sectionLevel)><h\(sectionLevel) id=\"\(id)\" smilref=\"sync.smil#\(par)\">\(escape(preparedText))</h\(sectionLevel)>")
            } else {
                paragraphs.append("<p id=\"\(id)\" smilref=\"sync.smil#\(par)\">\(escape(segment.text))</p>")
            }
            pars.append("<par id=\"\(par)\"><text src=\"book.xml#\(id)\"/><audio src=\"\(file)\" clipBegin=\"00:00:00.000\" clipEnd=\"\(clock(duration))\"/></par>")
            manifest.append("<item id=\"audio\(number)\" href=\"\(file)\" media-type=\"audio/mpeg\"/>")
            audioOnlyChapters[audioOnlyChapters.count - 1].clips.append(
                (file: file, duration: duration))
            totalSeconds += duration
            await progress(number, segments.count)
        }
        while sectionLevel > 1 {
            paragraphs.append("</level\(sectionLevel)>")
            sectionLevel -= 1
        }
        try Task.checkCancellation()
        guard !pars.isEmpty else { throw NativeGeminiAudioExport.ExportError.empty }
        if mp3AudiobookZip {
            return try packageMP3Audiobook(
                working: working, title: title,
                clips: audioOnlyChapters.flatMap { $0.clips }.map { $0.file })
        }
        if audioOnly202 {
            return try packageAudioOnly202(
                working: working, title: title, identifier: identifier, language: language,
                chapters: audioOnlyChapters, totalSeconds: totalSeconds)
        }

        let supportedLanguages: Set<String> = ["es", "en", "pt", "fr", "de", "it"]
        let lang = supportedLanguages.contains(language) ? language : "es"
        let safeTitle = escape(title)
        let dtbook = """
        <?xml version="1.0" encoding="utf-8"?>
        <!DOCTYPE dtbook PUBLIC "-//NISO//DTD dtbook 2005-1//EN" "http://www.daisy.org/z3986/2005/dtbook-2005-1.dtd">
        <dtbook xmlns="http://www.daisy.org/z3986/2005/dtbook/" version="2005-1" xml:lang="\(lang)">
          <head><meta name="dc:Identifier" content="\(identifier)"/><meta name="dc:Title" content="\(safeTitle)"/></head>
          <book><frontmatter><doctitle>\(safeTitle)</doctitle></frontmatter>
          <bodymatter><level1><h1>\(safeTitle)</h1>
          \(paragraphs.joined(separator: "\n"))
          </level1></bodymatter></book>
        </dtbook>
        """
        let smil = """
        <?xml version="1.0" encoding="utf-8"?>
        <!DOCTYPE smil PUBLIC "-//NISO//DTD dtbsmil 2005-1//EN" "http://www.daisy.org/z3986/2005/dtbsmil-2005-1.dtd">
        <smil xmlns="http://www.w3.org/2001/SMIL20/" version="2005-1">
          <head><meta name="dc:format" content="ANSI/NISO Z39.86-2005"/></head>
          <body><seq id="seq1">\(pars.joined(separator: "\n"))</seq></body>
        </smil>
        """
        var navParts: [String] = []
        var navLevel = 1
        for (index, point) in headingPoints.enumerated() {
            while navLevel >= point.level {
                navParts.append("</navPoint>")
                navLevel -= 1
            }
            navParts.append("""
            <navPoint id="chapter\(index + 1)" class="h\(point.level)" playOrder="\(index + 2)">
              <navLabel><text>\(escape(point.title))</text></navLabel>
              <content src="sync.smil#\(point.par)"/>
            """)
            navLevel = point.level
        }
        while navLevel > 1 {
            navParts.append("</navPoint>")
            navLevel -= 1
        }
        let headingNav = navParts.joined(separator: "\n")
        let ncx = """
        <?xml version="1.0" encoding="utf-8"?>
        <!DOCTYPE ncx PUBLIC "-//NISO//DTD ncx 2005-1//EN" "http://www.daisy.org/z3986/2005/ncx-2005-1.dtd">
        <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1" xml:lang="\(lang)">
        <head><meta name="dtb:uid" content="\(identifier)"/>
        <meta name="dtb:depth" content="\(headingPoints.map(\.level).max() ?? 1)"/>
        <meta name="dtb:totalPageCount" content="0"/>
        <meta name="dtb:maxPageNumber" content="0"/>
        <meta name="dtb:totalTime" content="\(clock(totalSeconds))"/></head>
        <docTitle><text>\(safeTitle)</text></docTitle>
        <navMap><navPoint id="nav1" class="h1" playOrder="1">
        <navLabel><text>\(safeTitle)</text></navLabel>
        <content src="sync.smil#\(firstPar)"/>
        \(headingNav)
        </navPoint></navMap></ncx>
        """
        let opf = """
        <?xml version="1.0" encoding="utf-8"?>
        <!DOCTYPE package PUBLIC "+//ISBN 0-9673008-1-9//DTD OEB 1.2 Package//EN" "http://openebook.org/dtds/oeb-1.2/oebpkg12.dtd">
        <package xmlns="http://openebook.org/namespaces/oeb-package/1.0/" unique-identifier="bookid">
          <metadata><dc-metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
          <dc:Identifier id="bookid">\(identifier)</dc:Identifier>
          <dc:Title>\(safeTitle)</dc:Title><dc:Language>\(lang)</dc:Language>
          <dc:Format>ANSI/NISO Z39.86-2005</dc:Format></dc-metadata>
          <x-metadata><meta name="dtb:multimediaType" content="audioFullText"/>
          <meta name="dtb:multimediaContent" content="audio,text"/>
          <meta name="dtb:totalTime" content="\(clock(totalSeconds))"/></x-metadata></metadata>
          <manifest>
          <item id="opf" href="book.opf" media-type="text/xml"/>
          <item id="ncx" href="book.ncx" media-type="application/x-dtbncx+xml"/>
          <item id="text" href="book.xml" media-type="application/x-dtbook+xml"/>
          <item id="sync" href="sync.smil" media-type="application/smil"/>
          \(manifest.joined(separator: "\n"))
          </manifest><spine toc="ncx"><itemref idref="sync"/></spine>
        </package>
        """
        let contents = ["book.xml": dtbook, "sync.smil": smil,
                        "book.ncx": ncx, "book.opf": opf]
        for (name, body) in contents {
            try body.write(to: working.appendingPathComponent(name),
                           atomically: true, encoding: .utf8)
        }
        let output = try NativeGeminiAudioExport.destination(
            title: title, fileExtension: "zip")
        var verified = false
        defer {
            // No dejar archivos parciales después de errores o cancelaciones.
            if !verified { try? FileManager.default.removeItem(at: output) }
        }
        try Task.checkCancellation()
        do {
            guard let archive = Archive(url: output, accessMode: .create) else {
                throw NativeGeminiAudioExport.ExportError.unsupportedFormat
            }
            for filename in contents.keys.sorted() {
            try archive.addEntry(with: filename, relativeTo: working, compressionMethod: .deflate)
        }
        for index in 1...segments.count {
            let filename = "audio\(String(format: "%04d", index)).mp3"
            let source = working.appendingPathComponent(filename)
            if FileManager.default.fileExists(atPath: source.path) {
                try archive.addEntry(with: filename, relativeTo: working, compressionMethod: .deflate)
            }
        }
        }
        try Task.checkCancellation()
        try NativeDaisyPackageVerifier.validate(output)
        try Task.checkCancellation()
        verified = true
        return output
    }
}
