import os
import Foundation
import UIKit
import PDFKit
import Vision
import ZIPFoundation

/// Native readers use real decoders; unknown formats fail rather than being presented as UTF-8.
struct NativeReaderImportedPayload {
    let body: String
    let fileExtension: String
    let trackPaths: [String]
    var daisyNavigation: [NativeDaisyNavigationPoint] = []
    var daisyClips: [NativeDaisyAudioClip] = []
    var daisySelectionText: String? = nil
    var textLinks: [NativeReaderTextLink] = []
    var ocrAttemptedPages: Int = 0
    var ocrUnreadablePages: Int = 0
}

enum NativeReaderFormatError: LocalizedError {
    case unsupported(String)
    case empty(String)
    case invalidArchive
    case oversizedArchive
    case insufficientStorage
    case tooManyFiles
    case tooManyScannedPages

    var errorDescription: String? {
        switch self {
        case .unsupported(let ext): return MusicLocalized.format("El formato %@ todavía no dispone de un lector compatible.", ext)
        case .empty(let name): return MusicLocalized.format("No se ha encontrado contenido legible en «%@».", name)
        case .invalidArchive: return MusicLocalized.message("No se ha podido abrir el paquete o el ZIP no contiene un libro DAISY ni pistas de audio reconocibles.")
        case .oversizedArchive: return MusicLocalized.message("El archivo comprimido supera los límites de seguridad de tamaño o cantidad de ficheros.")
        case .tooManyScannedPages: return MusicLocalized.message("PDF con más de 150 páginas escaneadas. Divide el archivo para realizar OCR.")
        case .tooManyFiles: return MusicLocalized.message("La importación admite hasta 750 archivos por lote.")
        case .insufficientStorage: return MusicLocalized.message("No hay espacio suficiente para importar el archivo.")
        }
    }
}

struct NativeReaderFormatGroup: Identifiable {
    let title: String
    let details: String
    var id: String { title }
}

enum NativeReaderFormats {
    static let supportedFormatGroups: [NativeReaderFormatGroup] = [
        .init(title: "Textos", details: "TXT, TEXT, MD, MARKDOWN, CSV, JSON, XML, LOG y SRT."),
        .init(title: "Documentos y publicaciones", details: "PDF con texto o escaneado mediante OCR; EPUB; HTML, HTM y RTF; DOCX, ODT y FB2 (texto sin imágenes incrustadas)."),
        .init(title: "Presentaciones", details: "PPTX, PPSX y PPTM: lectura por diapositivas. Las presentaciones PPS y PPT antiguas todavía no están admitidas."),
        .init(title: "Hojas de cálculo", details: "XLSX y XLSM: lectura por hojas, filas y columnas, incluidas cadenas compartidas. Los archivos XLS antiguos todavía no están admitidos."),
        .init(title: "Imágenes con OCR", details: "JPG, JPEG, PNG, HEIC, HEIF, TIF y TIFF."),
        .init(title: "Audiolibros y audio", details: "MP3, M4A, M4B, AAC, WAV, AIF, AIFF, CAF y FLAC. Pistas consecutivas dentro de un ZIP de audiolibro, ordenadas naturalmente por sus nombres."),
        .init(title: "Vídeos", details: "MP4, M4V y MOV con audio o vídeo compatibles con el reproductor de Apple."),
        .init(title: "DAISY", details: "Libros DAISY empaquetados en ZIP o con extensión DAISY. Lectura de texto y pistas de audio; la navegación SMIL completa sigue en desarrollo."),
        .init(title: "Archivos comprimidos", details: "ZIP con pistas de audio o libros DAISY. No se admiten ZIP arbitrarios, RAR, 7Z ni CBR/CBZ.")
    ]

    /// Conserva solo vínculos HTTPS/HTTP cuyo texto visible pueda ubicarse
    /// inequívocamente en el texto extraído. No reconstruye HTML ni altera offsets.
    private static func textLinks(in html: String, extracted text: String,
                                  includeInternal: Bool = false, sourceURL: URL? = nil) -> [NativeReaderTextLink] {
        let pattern = #"<a\b[^>]*href\s*=\s*['\"]([^'\"]+)['\"][^>]*>(.*?)</a>"#
        guard let regex = try? NSRegularExpression(pattern: pattern,
                                                    options: [.caseInsensitive, .dotMatchesLineSeparators])
        else { return [] }
        let ns = html as NSString
        let anchors = regex.matches(in: html, range: NSRange(location: 0, length: ns.length))
        // Repeated labels are safe only when every occurrence in the extracted
        // text corresponds to an anchor in the same order. Otherwise a phrase
        // in ordinary prose could be mistaken for a link.
        var candidates: [(title: String, url: String)] = []
        for match in anchors {
            guard match.range(at: 1).location != NSNotFound,
                  match.range(at: 2).location != NSNotFound else { continue }
            let raw = NativeDocumentText.decodeEntities(ns.substring(with: match.range(at: 1)))
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard !raw.isEmpty else { continue }
            let destination: String
            if let sourceURL {
                guard let resolved = URL(string: raw, relativeTo: sourceURL)?.absoluteURL,
                      ["http", "https"].contains(resolved.scheme?.lowercased() ?? ""),
                      resolved.host != nil, resolved.user == nil, resolved.password == nil else { continue }
                destination = resolved.absoluteString
            } else {
                destination = raw
            }
            let external = URL(string: destination).map {
                ["http", "https"].contains($0.scheme?.lowercased() ?? "") && $0.host != nil
                    && $0.user == nil && $0.password == nil
            } ?? false
            let internalReference = includeInternal && !destination.isEmpty
                && !destination.hasPrefix("//") && !destination.hasPrefix("/")
                && !destination.contains(":")
            guard external || internalReference else { continue }
            let markup = ns.substring(with: match.range(at: 2))
            let title = NativeDocumentText.extract(Data(markup.utf8),
                from: URL(fileURLWithPath: "link.html"))
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if !title.isEmpty { candidates.append((title: title, url: destination)) }
        }
        var positions: [String: [Int]] = [:]
        for title in Set(candidates.map { $0.title }) {
            var occurrences: [Int] = []
            var cursor = text.startIndex
            while cursor < text.endIndex,
                  let range = text.range(of: title, range: cursor..<text.endIndex) {
                occurrences.append(text.distance(from: text.startIndex, to: range.lowerBound))
                cursor = range.upperBound
            }
            positions[title] = occurrences
        }
        let linkCounts = Dictionary(candidates.map { ($0.title, 1) },
                                    uniquingKeysWith: +)
        var consumed: [String: Int] = [:]
        var results: [NativeReaderTextLink] = []
        for candidate in candidates {
            let title = candidate.title
            guard let offsets = positions[title],
                  offsets.count == linkCounts[title] else { continue }
            let occurrence = consumed[title, default: 0]
            guard offsets.indices.contains(occurrence) else { continue }
            results.append(.init(offset: offsets[occurrence],
                                 title: title, url: candidate.url))
            consumed[title] = occurrence + 1
        }
        return results
    }

    /// Resolve EPUB fragment anchors only if their target text has a unique
    /// location in the actual extracted page. Never guess an offset.
    private static func targetOffset(fragment: String, html: String, text: String) -> Int? {
        let decoded = fragment.removingPercentEncoding ?? fragment
        guard !decoded.isEmpty else { return 0 }
        let escaped = NSRegularExpression.escapedPattern(for: decoded)
        let pattern = "<([a-zA-Z][a-zA-Z0-9]*)\\b[^>]*\\bid\\s*=\\s*['\\\"]"
            + escaped + "['\\\"][^>]*>(.*?)</\\1>"
        guard let regex = try? NSRegularExpression(pattern: pattern,
                                                    options: [.caseInsensitive, .dotMatchesLineSeparators])
        else { return nil }
        let ns = html as NSString
        guard let match = regex.firstMatch(in: html,
                    range: NSRange(location: 0, length: ns.length)),
              match.range(at: 2).location != NSNotFound else { return nil }
        let markup = ns.substring(with: match.range(at: 2))
        let label = NativeDocumentText.extract(Data(markup.utf8),
                    from: URL(fileURLWithPath: "target.html"))
                    .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !label.isEmpty, let first = text.range(of: label),
              text.range(of: label, range: first.upperBound..<text.endIndex) == nil
        else { return nil }
        return text.distance(from: text.startIndex, to: first.lowerBound)
    }

    private static let audioExtensions: Set<String> = [
        "mp3", "m4a", "m4b", "aac", "wav", "aif", "aiff", "caf", "flac"
    ]
    private static let videoExtensions: Set<String> = ["mp4", "m4v", "mov"]

    static func isVideo(_ document: NativeReadingDocument) -> Bool {
        videoExtensions.contains(document.fileExtension?.lowercased() ?? "")
    }

    private static let textExtensions: Set<String> = [
        "txt", "text", "md", "markdown", "csv", "json", "xml", "log", "srt"
    ]

    static func read(_ url: URL, documentID: UUID, filename: String? = nil, sourceURL: URL? = nil, onOCRStart: (() -> Void)? = nil, onOCRPage: ((Int, Int) -> Void)? = nil, onPage: ((Int, Int) -> Void)? = nil) throws -> NativeReaderImportedPayload {
        try Task.checkCancellation()
        let namedURL = filename.map { URL(fileURLWithPath: $0) } ?? url
        let ext = namedURL.pathExtension.lowercased()
        if audioExtensions.contains(ext) || videoExtensions.contains(ext) {
            let saved = try storeMedia(url, documentID: documentID, extension: ext)
            return .init(body: "", fileExtension: ext, trackPaths: [saved])
        }
        if ["epub", "docx", "odt", "pptx", "ppsx", "pptm", "xlsx", "xlsm", "zip", "daisy"].contains(ext) {
            return try readPackage(url, documentID: documentID, ext: ext)
        }

        let data = ext == "pdf" ? Data() : try Data(contentsOf: url, options: .mappedIfSafe)
        let text: String
        var textLinks: [NativeReaderTextLink] = []
        var scannedPages = 0
        var unreadablePages = 0
        switch ext {
        case "pdf":
            guard let pdf = PDFDocument(url: url)
                ?? (try? Data(contentsOf: url, options: .mappedIfSafe)).flatMap(PDFDocument.init(data:))
            else {
                throw NativeReaderFormatError.empty(url.lastPathComponent)
            }
            var pages: [String] = []
            for index in 0..<pdf.pageCount {
                try Task.checkCancellation()
                onPage?(index + 1, pdf.pageCount)
                var pageText = pdf.page(at: index)?.string?
                    .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                if pageText.isEmpty {
                    scannedPages += 1
                    guard scannedPages <= 150 else {
                        throw NativeReaderFormatError.tooManyScannedPages
                    }
                    if scannedPages == 1 { onOCRStart?() }
                    pageText = try autoreleasepool { try ocrPDFPage(pdf, at: index) }
                        .trimmingCharacters(in: .whitespacesAndNewlines)
                    if pageText.isEmpty { unreadablePages += 1 }
                    onOCRPage?(index + 1, pdf.pageCount)
                }
                if !pageText.isEmpty { pages.append("Página \(index + 1)\n\n\(pageText)") }
            }
            text = pages.joined(separator: "\n\n")
        case "jpg", "jpeg", "png", "heic", "heif", "tif", "tiff":
            onPage?(1, 1)
            scannedPages = 1
            onOCRStart?()
            text = try autoreleasepool { try recognizeText(in: data) }
            onOCRPage?(1, 1)
        case "html", "htm", "rtf":
            text = NativeDocumentText.extract(data, from: namedURL)
            if ext != "rtf", let html = String(data: data, encoding: .utf8) {
                textLinks = Self.textLinks(in: html, extracted: text, sourceURL: sourceURL)
            }
        case "fb2":
            let source = String(data: data, encoding: .utf8)
                ?? String(data: data, encoding: .utf16) ?? ""
            // FictionBook embeds images as base64; never speak those binary blocks.
            let clean = source.replacingOccurrences(
                of: "(?is)<binary\\b[^>]*>.*?</binary>", with: " ",
                options: .regularExpression
            ).replacingOccurrences(
                of: "(?i)</?(?:section|title|subtitle|stanza|v)\\b[^>]*>",
                with: "\n", options: .regularExpression
            )
            text = NativeDocumentText.extract(Data(clean.utf8),
                                              from: URL(fileURLWithPath: "book.html"))
        default:
            guard textExtensions.contains(ext) else { throw NativeReaderFormatError.unsupported(ext) }
            text = String(data: data, encoding: .utf8)
                ?? String(data: data, encoding: .utf16) ?? ""
        }
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw NativeReaderFormatError.empty(url.lastPathComponent)
        }
        return .init(body: text, fileExtension: ext, trackPaths: [],
                     textLinks: textLinks, ocrAttemptedPages: scannedPages,
                     ocrUnreadablePages: unreadablePages)
    }

    static func storedURL(for relativePath: String) -> URL? {
        // Stored paths must remain underneath our application support directory.
        guard !relativePath.hasPrefix("/"),
              !relativePath.split(separator: "/").contains(where: { $0 == ".." || $0 == "." }) else { return nil }
        return supportDirectory.appendingPathComponent(relativePath)
    }

    /// Guarda el archivo importado sin modificar su nombre ni su formato.
    /// La copia permanece dentro del contenedor de la aplicación para compartirla después.
    static func storeOriginal(_ source: URL, documentID: UUID, filename: String? = nil) throws -> String {
        let directory = supportDirectory
            .appendingPathComponent("ReaderOriginals", isDirectory: true)
            .appendingPathComponent(documentID.uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let filename = filename ?? source.lastPathComponent
        guard !filename.isEmpty, filename != ".", filename != "..",
              !filename.contains("/"), !filename.contains("\0") else {
            throw NativeReaderFormatError.invalidArchive
        }
        let destination = directory.appendingPathComponent(filename, isDirectory: false)
        try copyWithStorageCheck(source, to: destination)
        return "ReaderOriginals/\(documentID.uuidString)/\(filename)"
    }

    static func deleteOriginal(for id: UUID) {
        try? FileManager.default.removeItem(at: supportDirectory
            .appendingPathComponent("ReaderOriginals", isDirectory: true)
            .appendingPathComponent(id.uuidString, isDirectory: true))
    }

    static func deleteStoredFiles(for id: UUID) {
        try? FileManager.default.removeItem(at: supportDirectory
            .appendingPathComponent("ReaderMedia", isDirectory: true)
            .appendingPathComponent(id.uuidString, isDirectory: true))
    }

    private static var supportDirectory: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
    }

    private static func mediaDirectory(for id: UUID) throws -> URL {
        let dir = supportDirectory.appendingPathComponent("ReaderMedia", isDirectory: true)
            .appendingPathComponent(id.uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private static func requireStorage(_ bytes: UInt64, at directory: URL) throws {
        let attributes = try FileManager.default.attributesOfFileSystem(forPath: directory.path)
        guard let free = attributes[.systemFreeSize] as? NSNumber,
              free.uint64Value >= bytes,
              free.uint64Value - bytes >= 16_000_000 else {
            throw NativeReaderFormatError.insufficientStorage
        }
    }

    private static func copyWithStorageCheck(_ source: URL, to destination: URL) throws {
        let size = try source.resourceValues(forKeys: [.fileSizeKey]).fileSize
        guard let size, size >= 0 else { throw CocoaError(.fileReadUnknown) }
        try requireStorage(UInt64(size), at: destination.deletingLastPathComponent())
        try FileManager.default.copyItem(at: source, to: destination)
    }

    private static func storeMedia(_ source: URL, documentID: UUID,
                                   extension ext: String? = nil, move: Bool = false) throws -> String {
        let dir = try mediaDirectory(for: documentID)
        let name = UUID().uuidString + "." + (ext ?? source.pathExtension.lowercased())
        let destination = dir.appendingPathComponent(name)
        if move {
            try FileManager.default.moveItem(at: source, to: destination)
        } else {
            try copyWithStorageCheck(source, to: destination)
        }
        return "ReaderMedia/\(documentID.uuidString)/\(name)"
    }

    private static func makeOCRRequest() -> VNRecognizeTextRequest {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = UserDefaults.standard.integer(
            forKey: "native-reader-ocr-accuracy-index") == 1 ? .fast : .accurate
        request.usesLanguageCorrection = true
        let selected: [String]
        switch UserDefaults.standard.integer(forKey: "native-reader-ocr-language-index") {
        case 1: selected = ["es-ES"]
        case 2: selected = ["en-US"]
        case 3: selected = ["es-ES", "en-US"]
        case 4: selected = ["pt-PT"]
        case 5: selected = ["fr-FR"]
        case 6: selected = ["it-IT"]
        case 7: selected = ["de-DE"]
        default: selected = []
        }
        let supported = (try? request.supportedRecognitionLanguages()) ?? []
        if !selected.isEmpty && selected.allSatisfy({ supported.contains($0) }) {
            request.recognitionLanguages = selected
        } else {
            // Device/language support varies; never reject the whole import.
            request.automaticallyDetectsLanguage = true
        }
        return request
    }

    private static func ocrPDFPage(_ pdf: PDFDocument, at index: Int) throws -> String {
        guard let image = pdf.page(at: index)?
            .thumbnail(of: CGSize(width: 1700, height: 2200), for: .mediaBox).cgImage
        else { return "" }
        let request = makeOCRRequest()
        try VNImageRequestHandler(cgImage: image, options: [:]).perform([request])
        return (request.results ?? []).compactMap {
            $0.topCandidates(1).first?.string
        }.joined(separator: "\n")
    }

    private static func recognizeText(in data: Data) throws -> String {
        let request = makeOCRRequest()
        try VNImageRequestHandler(data: data, options: [:]).perform([request])
        return (request.results ?? []).compactMap {
            $0.topCandidates(1).first?.string
        }.joined(separator: "\n")
    }


    // SMIL fragment links refer to a <par> or <seq> in a particular file.
    // Keep the audio lookup inside that fragment instead of using the first
    // audio element of the entire chapter.
    private static func daisyAudio(in xml: String, fragment: String?) -> (file: String, seconds: TimeInterval?)? {
        let segment: String
        if let fragment, !fragment.isEmpty {
            let escaped = NSRegularExpression.escapedPattern(for: fragment)
            let pattern = #"(?is)<(?:par|seq)\b[^>]*\bid\s*=\s*["']"# +
                escaped + #"["'][^>]*>.*?</(?:par|seq)>"#
            guard let range = xml.range(of: pattern, options: .regularExpression) else {
                return nil
            }
            segment = String(xml[range])
        } else {
            segment = xml
        }
        guard let audio = segment.range(of: #"(?is)<audio\b[^>]*>"#, options: .regularExpression)
        else { return nil }
        let tag = String(segment[audio])
        guard let src = attribute("src", in: tag) else { return nil }
        // Preserve relative directories: two SMIL folders may refer to
        // different recordings that share the same MP3 basename.
        let file = src.components(separatedBy: "#")[0]
        let start = attribute("clipBegin", in: tag) ?? attribute("clip-begin", in: tag)
        return (file, start.flatMap(smilSeconds))
    }

    private static func attribute(_ name: String, in tag: String) -> String? {
        let pattern = #"(?i)\b"# + NSRegularExpression.escapedPattern(for: name) +
            #"\s*=\s*["']([^"']*)["']"#
        guard let expression = try? NSRegularExpression(pattern: pattern) else { return nil }
        let text = tag as NSString
        guard let match = expression.firstMatch(in: tag,
            range: NSRange(location: 0, length: text.length)) else { return nil }
        return text.substring(with: match.range(at: 1))
    }

    private static func smilSeconds(_ clock: String) -> TimeInterval? {
        let clean = clock.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "npt=", with: "", options: .caseInsensitive)
        let normalized = clean.hasSuffix("s") ? String(clean.dropLast()) : clean
        let parts = normalized.split(separator: ":")
        guard !parts.isEmpty, parts.count <= 3 else { return nil }
        var total: Double = 0
        for part in parts {
            guard let amount = Double(part), amount >= 0, amount.isFinite else { return nil }
            total = total * 60 + amount
        }
        return total
    }

    /// Rebuild only navigation for an older DAISY library record. The original
    /// archive is read into temporary storage; no new library media is created.
    static func recoverDaisyNavigation(_ original: URL, documentID: UUID,
                                       trackPaths: [String]) throws -> [NativeDaisyNavigationPoint] {
        guard !trackPaths.isEmpty else { throw NativeReaderFormatError.invalidArchive }
        let payload = try readPackage(original, documentID: documentID, ext: "daisy",
                                      existingTrackPaths: trackPaths)
        guard payload.fileExtension == "daisy", !payload.daisyNavigation.isEmpty else {
            throw NativeReaderFormatError.invalidArchive
        }
        return payload.daisyNavigation
    }

    static func recoverDaisySelection(_ original: URL, documentID: UUID,
                                      trackPaths: [String], track: Int, seconds: TimeInterval) throws -> String? {
        guard trackPaths.indices.contains(track), seconds.isFinite, seconds >= 0 else { return nil }
        let payload = try readPackage(original, documentID: documentID, ext: "daisy",
                                      existingTrackPaths: trackPaths, selectionAt: (track, seconds))
        return payload.daisySelectionText
    }

    /// Compare the full recordings in bounded chunks, not their names or sizes
    /// alone. A changed track order must not silently invalidate saved positions.
    private static func sameRecording(_ first: URL, _ second: URL) throws -> Bool {
        let a = try FileHandle(forReadingFrom: first)
        defer { try? a.close() }
        let b = try FileHandle(forReadingFrom: second)
        defer { try? b.close() }
        while true {
            try Task.checkCancellation()
            let left = try a.read(upToCount: 1024 * 1024) ?? Data()
            let right = try b.read(upToCount: 1024 * 1024) ?? Data()
            guard left == right else { return false }
            if left.isEmpty { return true }
        }
    }

    private static func readPackage(_ url: URL, documentID: UUID, ext: String,
                                    existingTrackPaths: [String]? = nil,
                                    selectionAt: (track: Int, seconds: TimeInterval)? = nil) throws -> NativeReaderImportedPayload {
        guard let archive = Archive(url: url, accessMode: .read) else {
            throw NativeReaderFormatError.invalidArchive
        }
        let directory = FileManager.default.temporaryDirectory
            .appendingPathComponent("reader-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        var members: [(Entry, String)] = []
        var total: UInt64 = 0
        var extractedPaths: Set<String> = []
        var textBytes: UInt64 = 0
        let parsedExtensions: Set<String> = ["html", "htm", "xhtml", "xml", "opf", "ncx", "smil"]
        for entry in archive {
            try Task.checkCancellation()
            let rawPath = entry.path.replacingOccurrences(of: "\\", with: "/")
            let components = rawPath.split(separator: "/")
            guard !components.isEmpty, !rawPath.hasPrefix("/"),
                  !components.contains(".."), !rawPath.contains(":"),
                  !rawPath.contains("\0"), entry.type == .file else { continue }
            let path = components.filter { $0 != "." }.joined(separator: "/")
            guard !path.isEmpty else { continue }
            // Reject ambiguous member paths before creating any files.
            guard extractedPaths.insert(path.precomposedStringWithCanonicalMapping.lowercased()).inserted else {
                throw NativeReaderFormatError.invalidArchive
            }
            let (newTotal, overflow) = total.addingReportingOverflow(entry.uncompressedSize)
            guard !overflow else { throw NativeReaderFormatError.oversizedArchive }
            if parsedExtensions.contains(URL(fileURLWithPath: path).pathExtension.lowercased()) {
                let (newTextBytes, textOverflow) = textBytes.addingReportingOverflow(entry.uncompressedSize)
                guard !textOverflow else { throw NativeReaderFormatError.oversizedArchive }
                textBytes = newTextBytes
            }
            total = newTotal
            members.append((entry, path))
        }
        let originalSize = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize
        guard let originalSize, originalSize >= 0 else { throw CocoaError(.fileReadUnknown) }
        let (needed, overflow) = total.addingReportingOverflow(existingTrackPaths == nil ? UInt64(originalSize) : 0)
        guard !overflow else { throw NativeReaderFormatError.oversizedArchive }
        try requireStorage(needed, at: directory)
        for (entry, path) in members {
            try Task.checkCancellation()
            let target = directory.appendingPathComponent(path)
            try FileManager.default.createDirectory(
                at: target.deletingLastPathComponent(), withIntermediateDirectories: true
            )
            guard FileManager.default.createFile(atPath: target.path, contents: nil) else {
                throw CocoaError(.fileWriteUnknown)
            }
            let output = try FileHandle(forWritingTo: target)
            defer { try? output.close() }
            var written: UInt64 = 0
            let checksum = try archive.extract(entry) { chunk in
                try Task.checkCancellation()
                guard UInt64(chunk.count) <= entry.uncompressedSize - written else {
                    throw NativeReaderFormatError.oversizedArchive
                }
                try output.write(contentsOf: chunk)
                written += UInt64(chunk.count)
            }
            guard written == entry.uncompressedSize, checksum == entry.checksum else {
                throw NativeReaderFormatError.invalidArchive
            }
            try output.close()
        }
        // Text decoders retain temporary strings, indexes and the resulting text.
        // Estimate that working set against the memory available to this process now.
        let availableMemory = UInt64(os_proc_available_memory())
        if textBytes > 0, availableMemory > 0, textBytes > availableMemory / 8 {
            throw CocoaError(.fileReadTooLarge)
        }
        let all = members.map { $0.1 }.sorted {
            $0.localizedStandardCompare($1) == .orderedAscending
        }
        func extractedText(_ path: String) -> String {
            let file = directory.appendingPathComponent(path)
            guard let data = try? Data(contentsOf: file) else { return "" }
            // Normalize XML namespaced paragraph/line tags before HTML text extraction.
            let raw = String(data: data, encoding: .utf8) ?? ""
            // DOCX styles identify real chapters even when their visible text
            // does not begin with a word such as “Capítulo”.
            var source = raw
            if ext == "odt", path == "content.xml" {
                source = source.replacingOccurrences(of: #"<text:s\s*/>"#, with: " ", options: .regularExpression)
                    .replacingOccurrences(of: #"<text:tab\s*/>"#, with: "\t", options: .regularExpression)
                    .replacingOccurrences(of: #"(?i)<text:h\b[^>]*text:outline-level="([1-6])"[^>]*>"#,
                                          with: "<h$1>", options: .regularExpression)
            }
            if path == "word/document.xml",
               let matcher = try? NSRegularExpression(
                   pattern: #"(?is)<w:p\b[^>]*>.*?</w:p>"#) {
                let matches = matcher.matches(
                    in: source, range: NSRange(source.startIndex..., in: source))
                for match in matches.reversed() {
                    guard let range = Range(match.range, in: source) else { continue }
                    let paragraph = String(source[range])
                    guard let style = try? NSRegularExpression(
                        pattern: #"(?i)<w:pStyle\b[^>]*w:val=["'](?:Heading|Titulo|Título|Encabezado)([1-6])["']"#),
                          let found = style.firstMatch(
                            in: paragraph, range: NSRange(paragraph.startIndex..., in: paragraph)),
                          let levelRange = Range(found.range(at: 1), in: paragraph),
                          let level = Int(paragraph[levelRange]) else { continue }
                    let marked = "<h\(level)>" + paragraph + "</h\(level)>"
                    source.replaceSubrange(range, with: marked)
                }
            }
            var normalized = source.replacingOccurrences(
                of: "(?i)</(?:a:p|w:p|text:p|text:h|row|c|p)>", with: "\n",
                options: .regularExpression
            )
            // Keep the actual heading depth: h3–h6 are headings, not
            // chapters. The display layer masks the markup for VoiceOver.
            for level in 1...6 {
                normalized = normalized.replacingOccurrences(
                    of: "(?i)<h\(level)\\b[^>]*>",
                    with: "\n" + String(repeating: "#", count: level) + " ",
                    options: .regularExpression
                )
            }
            let text = NativeDocumentText.extract(
                Data(normalized.utf8), from: URL(fileURLWithPath: "content.html")
            )
            return text
        }
        func joined(_ candidates: [String]) -> String {
            candidates.map(extractedText).filter { !$0.isEmpty }.joined(separator: "\n\n")
        }
        let body: String
        let format: String
        var media: [String] = []
        var daisyNavigation: [NativeDaisyNavigationPoint] = []
        var daisyClips: [NativeDaisyAudioClip] = []
        var daisySelectionText: String?
        var textLinks: [NativeReaderTextLink] = []
        switch ext {
        case "docx":
            body = joined(all.filter { $0 == "word/document.xml" })
            format = "docx"
        case "odt":
            body = joined(all.filter { $0 == "content.xml" })
            format = "odt"
        case "pptx", "ppsx", "pptm":
            body = NativeOfficeText.slides(all, text: extractedText)
            format = ext
        case "xlsx", "xlsm":
            body = NativeOfficeText.spreadsheet(all) { path in
                try? Data(contentsOf: directory.appendingPathComponent(path))
            }
            format = ext
        case "epub":
            let pages = try NativeEpubSpine.readingOrder(
                in: directory, availableFiles: Set(all))
            var segments: [String] = []
            var pageOffsets: [String: Int] = [:]
            var pageTexts: [String: String] = [:]
            var pageHTML: [String: String] = [:]
            var offset = 0
            for page in pages {
                let pageText = extractedText(page)
                guard !pageText.isEmpty else { continue }
                pageOffsets[page] = offset
                pageTexts[page] = pageText
                if let html = try? String(contentsOf: directory.appendingPathComponent(page),
                                          encoding: .utf8) {
                    pageHTML[page] = html
                }
                segments.append(pageText)
                offset += pageText.count + 2
            }
            for page in pages {
                guard let pageText = pageTexts[page], let html = pageHTML[page],
                      let baseOffset = pageOffsets[page] else { continue }
                for link in Self.textLinks(in: html, extracted: pageText, includeInternal: true) {
                    if let url = URL(string: link.url), ["http", "https"].contains(url.scheme?.lowercased() ?? ""),
                       url.host != nil {
                        textLinks.append(.init(offset: baseOffset + link.offset,
                                               title: link.title, url: link.url))
                        continue
                    }
                    let parts = link.url.split(separator: "#", maxSplits: 1,
                                               omittingEmptySubsequences: false)
                    let relative = String(parts[0]).removingPercentEncoding ?? String(parts[0])
                    let targetPath = relative.isEmpty ? page : String(
                        URL(fileURLWithPath: "/" + page).deletingLastPathComponent()
                            .appendingPathComponent(relative).standardizedFileURL.path.dropFirst())
                    guard let targetBase = pageOffsets[targetPath],
                          let targetText = pageTexts[targetPath] else { continue }
                    let target: Int?
                    if parts.count == 1 || parts[1].isEmpty {
                        target = 0
                    } else if let targetHTML = pageHTML[targetPath] {
                        target = Self.targetOffset(fragment: String(parts[1]),
                                                   html: targetHTML, text: targetText)
                    } else { target = nil }
                    guard let target else { continue }
                    textLinks.append(.init(offset: baseOffset + link.offset, title: link.title,
                                           url: link.url, targetOffset: targetBase + target))
                }
            }
            body = segments.joined(separator: "\n\n")
            format = "epub"
        default:
            let isDaisy = all.contains {
                let lower = $0.lowercased()
                return NativeDaisyAudioOrder.isNCC($0) || lower.hasSuffix(".smil")
                    || lower.hasSuffix(".ncx")
            }
            let discoveredAudioFiles = all.filter { path in
                // Mac ZIP metadata (._name.mp3 in __MACOSX) is NOT playable audio.
                let components = path.split(separator: "/")
                guard !components.contains(where: {
                    $0 == "__MACOSX" || $0.hasPrefix("._")
                }) else { return false }
                return audioExtensions.contains(
                    URL(fileURLWithPath: path).pathExtension.lowercased()
                )
            }
            // Both the native DAISY player and numbered audio ZIP now use
            // physical track order from NCC/NCX + SMIL, not ZIP name order.
            // For a plain audio ZIP, retain the previous natural filename order.
            let audioFiles = isDaisy
                ? NativeDaisyAudioOrder.orderedAudioFiles(
                    in: directory, packagePaths: all, audioPaths: discoveredAudioFiles)
                : discoveredAudioFiles
            if isDaisy {
                daisyClips = NativeDaisyAudioOrder.orderedClips(
                    in: directory, packagePaths: all, audioPaths: audioFiles)
            }
            guard isDaisy || (ext == "zip" && !audioFiles.isEmpty) else {
                throw NativeReaderFormatError.invalidArchive
            }
            let pages = all.filter {
                (["html", "htm", "xhtml", "xml"].contains(URL(fileURLWithPath: $0).pathExtension.lowercased()))
                    && !NativeDaisyAudioOrder.isNCC($0)
                    && !$0.lowercased().hasSuffix(".smil")
                    && !$0.lowercased().hasSuffix(".ncx")
                    && !$0.lowercased().hasSuffix(".opf")
            }
            body = isDaisy ? joined(pages) : ""
            format = isDaisy ? "daisy" : "zip"
            if isDaisy, audioFiles.isEmpty, pages.count == 1, let page = pages.first,
               let html = try? String(contentsOf: directory.appendingPathComponent(page), encoding: .utf8) {
                textLinks = Self.textLinks(in: html, extracted: body, includeInternal: true).compactMap { link in
                    if link.url.hasPrefix("#"),
                       let offset = Self.targetOffset(fragment: String(link.url.dropFirst()), html: html, text: body) {
                        return .init(offset: link.offset, title: link.title, url: link.url, targetOffset: offset)
                    }
                    guard let url = URL(string: link.url), ["http", "https"].contains(url.scheme?.lowercased() ?? ""),
                          url.host != nil else { return nil }
                    return link
                }
            }
            let smilPaths = all.filter { $0.lowercased().hasSuffix(".smil") }
            if isDaisy {
                for ncc in all.filter({ NativeDaisyAudioOrder.isNCC($0) }) {
                    try Task.checkCancellation()
                    guard let data = try? Data(contentsOf: directory.appendingPathComponent(ncc)),
                          let raw = NativeDaisyAudioOrder.nccText(data) else { continue }
                    for entry in NativeDaisyAudioOrder.nccEntries(raw) {
                        try Task.checkCancellation()
                        let title = NativeDocumentText.extract(Data(entry.titleHTML.utf8),
                            from: URL(fileURLWithPath: "heading.html"))
                            .trimmingCharacters(in: .whitespacesAndNewlines)
                        let href = entry.href
                        guard !title.isEmpty,
                              let smil = NativeDaisyAudioOrder.resolvedMember(
                                href, relativeTo: ncc, available: smilPaths),
                              let target = NativeDaisyAudioOrder.navigationAudio(
                                in: directory, smil: smil,
                                fragment: href.components(separatedBy: "#").dropFirst().first,
                                audioPaths: audioFiles) else { continue }
                        let point = NativeDaisyNavigationPoint(title: title, level: entry.level,
                            track: target.track, seconds: target.seconds, kind: entry.kind)
                        if !daisyNavigation.contains(where: {
                            $0.title == point.title && $0.track == point.track &&
                            $0.seconds == point.seconds && $0.kind == point.kind && $0.level == point.level
                        }) { daisyNavigation.append(point) }
                    }
                }
            }
            // DAISY 3 books can provide their navigation only through NCX.
            // Preserve hierarchy and resolve SMIL targets, if present.
            if isDaisy,
               let ncx = all.first(where: { $0.lowercased().hasSuffix(".ncx") }),
               let ncxData = try? Data(contentsOf: directory.appendingPathComponent(ncx)) {
                for link in NativeDaisyNCX.parse(ncxData) {
                    let parts = link.href.components(separatedBy: "#")
                    guard let smil = NativeDaisyAudioOrder.resolvedMember(
                            link.href, relativeTo: ncx, available: smilPaths),
                          let target = NativeDaisyAudioOrder.navigationAudio(
                            in: directory, smil: smil,
                            fragment: parts.count > 1 ? parts[1] : nil,
                            audioPaths: audioFiles)
                    else { continue }
                    let point = NativeDaisyNavigationPoint(
                        title: link.title, level: link.level, track: target.track,
                        seconds: target.seconds,
                        kind: link.kind)
                    // Retain NCX pages/references even when NCC supplies chapters.
                    if !daisyNavigation.contains(where: {
                        $0.title == point.title && $0.track == point.track &&
                        $0.seconds == point.seconds
                    }) {
                        daisyNavigation.append(point)
                    }
                }
            }
            if let existingTrackPaths {
                guard isDaisy, audioFiles.count == existingTrackPaths.count else {
                    throw NativeReaderFormatError.invalidArchive
                }
                for (path, storedPath) in zip(audioFiles, existingTrackPaths) {
                    try Task.checkCancellation()
                    guard let stored = storedURL(for: storedPath),
                          try sameRecording(directory.appendingPathComponent(path), stored) else {
                        throw NativeReaderFormatError.invalidArchive
                    }
                }
                media = existingTrackPaths
                if let selectionAt {
                    daisySelectionText = NativeDaisyAudioOrder.synchronizedText(
                        in: directory, packagePaths: all, audioPaths: audioFiles,
                        track: selectionAt.track, at: selectionAt.seconds)
                }
            } else {
                for path in audioFiles {
                    try Task.checkCancellation()
                    let copy = try storeMedia(directory.appendingPathComponent(path), documentID: documentID, move: true)
                    media.append(copy)
                }
            }
        }
        guard !body.isEmpty || !media.isEmpty else {
            throw NativeReaderFormatError.empty(url.lastPathComponent)
        }
        return .init(body: body, fileExtension: format, trackPaths: media,
                     daisyNavigation: daisyNavigation, daisyClips: daisyClips,
                     daisySelectionText: daisySelectionText, textLinks: textLinks)
    }
}
