#if TIFLO_READER_AUDIT
import AVFoundation
import Darwin
import PDFKit
import SwiftUI
import UIKit
import ZIPFoundation

struct NativeReaderAuditFixture: View {
    @EnvironmentObject private var library: NativeReaderLibrary
    @StateObject private var speech = NativeReadingSpeech()
    @State private var largeDocument: NativeReadingDocument?
    @State private var scanned: NativeReadingDocument?
    @State private var notices: [String] = []
    @State private var result: String?
    @State private var failure: String?

    var body: some View {
        NavigationStack {
            if let scanned, let result {
                VStack {
                    Text(result).accessibilityIdentifier("tiflo.reader.audit.ready")
                    if let largeDocument {
                        NavigationLink("Abrir PDF grande de prueba") {
                            NativeReaderOpeningScreen(document: largeDocument, speech: speech)
                        }
                    }
                    NavigationLink("Abrir escaneo de prueba") {
                        NativeReadingScreen(document: scanned, speech: speech, importOCRStatus: notices.last)
                    }
                }
            } else if let failure {
                Text(failure).accessibilityIdentifier("tiflo.reader.audit.error")
            } else {
                ProgressView()
            }
        }
        .task {
            guard result == nil, failure == nil else { return }
            do { try await run() }
            catch { failure = error.localizedDescription }
        }
    }

    @MainActor
    private func run() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: folder) }

        let markdown = "# Capítulo\n\n## Apartado\n\nTexto de prueba.\n\n~~~\n# literal\n~~~"
        let sample = NativeReaderHeadingDisplay.mask(in: markdown, format: "md")
        try require(sample.count == markdown.count && sample.utf16.count == markdown.utf16.count &&
                    sample.hasPrefix("  Capítulo") && sample.contains("\n# literal\n"),
                    "Markdown perdió posiciones o símbolos literales")
        try require(NativeReaderHeadingDisplay.mask(in: "# 42\n## marca literal", format: "txt") ==
                    "# 42\n## marca literal", "TXT perdió símbolos literales")
        try await verifyResources(folder)
        try await verifyEditorialResources()
        try await verifyDaisy(folder)

        let scan = folder.appendingPathComponent("Escaneo de prueba.pdf")
        let page = CGRect(x: 0, y: 0, width: 612, height: 792)
        let scanImage = UIGraphicsImageRenderer(size: page.size).image { renderer in
            UIColor.white.setFill()
            renderer.fill(page)
            ("Texto accesible de prueba" as NSString).draw(at: CGPoint(x: 48, y: 90),
                withAttributes: [.font: UIFont.systemFont(ofSize: 30), .foregroundColor: UIColor.black])
        }
        try UIGraphicsPDFRenderer(bounds: page).writePDF(to: scan) {
            $0.beginPage()
            scanImage.draw(in: page)
        }
        try require(PDFDocument(url: scan)?.page(at: 0)?.string?.isEmpty != false, "El escaneo contiene una capa de texto")
        scanned = try await library.importFile(from: scan, onOCRStatus: { notices.append($0) })
        try require(scanned?.body.localizedCaseInsensitiveContains("Texto accesible de prueba") == true,
                    "OCR no recuperó el texto de la imagen")
        try require(notices.first?.contains("forma de imagen") == true &&
                    notices.contains(where: { $0.contains("1 de 1") }) &&
                    notices.last?.hasPrefix("Reconocimiento completado.") == true,
                    "Secuencia OCR incompleta: \(notices)")

        let large = folder.appendingPathComponent("Documento grande.pdf")
        let rows = 42
        try UIGraphicsPDFRenderer(bounds: page).writePDF(to: large) { context in
            for index in 0..<480 {
                context.beginPage()
                for row in 0..<rows {
                    let line = "Página \(index + 1), línea \(row + 1). Texto para medir la apertura y el índice."
                    (line as NSString).draw(at: CGPoint(x: 36, y: 28 + row * 17),
                        withAttributes: [.font: UIFont.systemFont(ofSize: 11)])
                }
            }
        }
        let bytes = try large.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
        let baseline = residentBytes()
        let start = Date()
        var largestGap = 0.0
        var peak = baseline
        let probe = Task { @MainActor in
            var previous = Date()
            while !Task.isCancelled {
                do { try await Task.sleep(for: .milliseconds(50)) }
                catch { return }
                let now = Date()
                largestGap = max(largestGap, now.timeIntervalSince(previous))
                previous = now
                peak = max(peak, residentBytes())
            }
        }
        defer { probe.cancel() }
        let document = try await library.importFile(from: large)
        let body = document.body
        let layout = await Task.detached {
            NativeReaderTextLayout(body, format: "pdf")
        }.value
        let duration = Date().timeIntervalSince(start)
        let growth = peak >= baseline ? peak - baseline : 0
        try require(layout.totalCharacters > 500_000 && body.contains("Página 480"),
                    "PDF grande incompleto")
        try require(duration < 90 && largestGap < 2 && peak > 0 && growth < 450 * 1024 * 1024,
                    "PDF grande: \(duration)s, pausa \(largestGap)s, memoria adicional \(growth) bytes")
        largeDocument = document
        result = "DAISY 3 y OCR correctos. PDF: 480 páginas, \(bytes) bytes, \(duration)s, pausa máxima \(largestGap)s, pico residente \(peak) bytes, incremento \(growth) bytes."
    }

    private func verifyResources(_ folder: URL) async throws {
        let source = URL(string: "https://tifloacosta.com/docs/audit.html")!
        let html = """
        <html><head><title>Metadatos</title></head><body>
        <h1>Guía de prueba</h1>
        <p># 42 es texto literal.</p>
        <h2>Instalar <a href="../atajo.html">Atajo de prueba</a></h2>
        <p><a href="https://example.com/descarga">Descarga de prueba</a></p>
        <p><a href="javascript:alert(1)">Destino no permitido</a></p>
        <h6>Último apartado</h6>
        </body></html>
        """
        let data = Data(html.utf8)
        let text = NativeDocumentText.extract(data, from: source)
        let payload = NativeResourcePayload(source: source, data: data, text: text)
        let online = NativeResourceReadingBlock.make(data: data, source: source, fallback: text)
        let saved = folder.appendingPathComponent("resource-offline.json")
        try JSONEncoder().encode(payload).write(to: saved, options: .atomic)
        let restored = try JSONDecoder().decode(NativeResourcePayload.self, from: Data(contentsOf: saved))
        let offline = NativeResourceReadingBlock.make(data: restored.data, source: restored.source, fallback: restored.text)
        try require(restored.data == data && restored.source == source &&
                    online.count == offline.count && zip(online, offline).allSatisfy { pair in
                        pair.0.text == pair.1.text && pair.0.url == pair.1.url && pair.0.headingLevel == pair.1.headingLevel
                    }, "La copia sin conexión cambió los bloques del recurso")
        try require(online.compactMap(\.headingLevel) == [1, 2, 6] &&
                    online.contains { $0.text.contains("# 42") && $0.headingLevel == nil } &&
                    online.contains { $0.headingLevel == 2 && $0.text == "Instalar Atajo de prueba" },
                    "Encabezados HTML o texto literal incorrectos")
        let destinations = online.compactMap { $0.url?.absoluteString }
        try require(destinations == ["https://tifloacosta.com/atajo.html", "https://example.com/descarga"],
                    "Enlaces de Recursos incorrectos: \(destinations)")
        let file = folder.appendingPathComponent("resource.html")
        try data.write(to: file)
        let imported = try await library.importFile(from: file, preferredTitle: "Recurso de prueba", sourceURL: source)
        try require(imported.fileExtension == "html" && imported.body.contains("## Instalar") &&
                    imported.originalRelativePath != nil &&
                    (imported.textLinks ?? []).map(\.url) == destinations,
                    "Importación del recurso perdió formato o vínculos")
        if let original = imported.originalRelativePath,
           let url = NativeReaderFormats.storedURL(for: original) {
            let stored = try Data(contentsOf: url)
            try require(stored == data, "Original HTML modificado al importar")
        } else { throw AuditError.failure("Original HTML no localizado") }
        print("Recursos: encabezados, enlaces, original y equivalencia de copia serializada correctos.")
    }

    private func verifyEditorialResources() async throws {
        // Public editorial resources, with exact expectations recorded from
        // the repository catalogue. Never fetch authenticated material.
        let cases: [(String, Int, Int)] = [
            ("reader-19oVnEZYBLwKc6CGF-Oq08KRV7THGM7O5.html", 86, 14),
            ("reader-1OPnGAzd5ssCPpZXYDPyNROmGfNTDy_6Y.html", 9, 0),
            ("reader-1eUCkMKilTsuMXNYgSpgdgP2EappRv32g.html", 13, 0),
            ("reader-1NL-6sW_U3AGomUH7SR7A3LI71SCb3J62.html", 274, 0)
        ]
        for (filename, expectedHeadings, expectedShortcuts) in cases {
            let source = URL(string: "https://tifloacosta.com/docs/es/" + filename)!
            // Bundled copies are taken from the same commit, not mutable web content.
            guard let file = Bundle.main.url(forResource: filename, withExtension: nil,
                                             subdirectory: "ResourceAuditSamples") else {
                throw AuditError.failure("Falta muestra editorial: " + filename)
            }
            let data = try Data(contentsOf: file)
            let text = NativeDocumentText.extract(data, from: source)
            let blocks = NativeResourceReadingBlock.make(data: data, source: source, fallback: text)
            let headings = blocks.compactMap(\.headingLevel).count
            let links = blocks.compactMap(\.url)
            let shortcuts = links.filter { $0.host == "www.icloud.com" || $0.host == "icloud.com" }
                .filter { $0.path.hasPrefix("/shortcuts/") }.count
            try require(headings == expectedHeadings && shortcuts >= expectedShortcuts,
                        "Muestra editorial \(filename): \(headings) encabezados, \(shortcuts) atajos")
            let payload = NativeResourcePayload(source: source, data: data, text: text)
            let restored = try JSONDecoder().decode(NativeResourcePayload.self, from: JSONEncoder().encode(payload))
            let offline = NativeResourceReadingBlock.make(data: restored.data, source: restored.source, fallback: restored.text)
            try require(blocks.count == offline.count && zip(blocks, offline).allSatisfy {
                $0.0.text == $0.1.text && $0.0.url == $0.1.url && $0.0.headingLevel == $0.1.headingLevel
            }, "Copia editorial no equivalente: " + filename)
            print("Recurso editorial \(filename): \(headings) encabezados, \(links.count) enlaces, \(shortcuts) atajos; copia equivalente.")
        }
    }

    private func verifyDaisy(_ folder: URL) async throws {
        let voice = AVSpeechSynthesisVoice(language: "es-ES")?.identifier ?? ""
        try require(!voice.isEmpty, "No hay voz local española disponible")
        let archive = try await NativeGeminiAudioExport.export(
            text: "Prólogo de la prueba.\n\n# Uno\n\n## Dos\n\nÚltimo párrafo.",
            title: "Auditoría DAISY 3", voice: voice, format: .daisy, engine: .system,
            language: "es", sourceFormat: "md", progress: { _, _ in })
        defer { try? FileManager.default.removeItem(at: archive) }
        let extracted = folder.appendingPathComponent("daisy")
        try FileManager.default.unzipItem(at: archive, to: extracted)
        func parse(_ file: String) throws -> AuditXML {
            let xml = AuditXML()
            let parser = XMLParser(data: try Data(contentsOf: extracted.appendingPathComponent(file)))
            parser.delegate = xml
            try require(parser.parse(), "XML inválido: \(file)")
            return xml
        }
        let ncx = try parse("book.ncx")
        let smil = try parse("sync.smil")
        let book = try parse("book.xml")
        let opf = try parse("book.opf")
        let clips = smil.elements.filter { $0.name == "audio" }
        let paragraphs = smil.elements.filter { $0.name == "par" }.compactMap { $0.attributes["id"] }
        let targets = ncx.elements.filter { $0.name == "content" }.compactMap { $0.attributes["src"] }
        let levels = ncx.elements.filter { $0.name == "navPoint" }
        try require(levels.map { $0.depth } == [2, 3, 4] &&
                    levels.compactMap { $0.attributes["playOrder"] } == ["1", "2", "3"],
                    "Jerarquía NCX u orden de navegación incorrectos")
        try require(book.elements.contains { $0.name == "h3" && $0.parent == "level3" },
                    "Jerarquía DTBook incorrecta")
        try require(targets.count == 3 && targets.allSatisfy { target in
            paragraphs.contains { target == "sync.smil#" + $0 }
        }, "El NCX referencia segmentos inexistentes")
        let ids = Set(book.elements.compactMap { $0.attributes["id"] })
        let textLinks = smil.elements.filter { $0.name == "text" }.compactMap { $0.attributes["src"] }
        try require(clips.count >= 4 && clips.count == paragraphs.count && textLinks.count == clips.count &&
                    textLinks.allSatisfy { $0.hasPrefix("book.xml#") && ids.contains(String($0.dropFirst(9))) },
                    "Sincronización SMIL/DTBook incompleta")
        let manifest = Set(opf.elements.filter { $0.name == "item" }.compactMap { $0.attributes["href"] })
        for (index, clip) in clips.enumerated() {
            guard let source = clip.attributes["src"], let end = clip.attributes["clipEnd"] else {
                throw AuditError.failure("Falta audio o duración en SMIL")
            }
            let times = end.split(separator: ":").compactMap { Double($0) }
            let seconds = times.reduce(0) { $0 * 60 + $1 }
            let audio = try AVAudioFile(forReading: extracted.appendingPathComponent(source))
            let decoded = Double(audio.length) / audio.processingFormat.sampleRate
            try require(manifest.contains(source) && source == String(format: "audio%04d.mp3", Int(paragraphs[index].dropFirst(3)) ?? 0) &&
                        clip.attributes["clipBegin"] == "00:00:00.000" && seconds > 0 &&
                        abs(decoded - seconds) < 0.25,
                        "Orden o duración SMIL incoherente: \(source), \(seconds)s frente a \(decoded)s")
        }
    }

    private func require(_ condition: Bool, _ description: String) throws {
        if !condition { throw AuditError.failure(description) }
    }

    private func residentBytes() -> UInt64 {
        var info = mach_task_basic_info()
        var count = mach_msg_type_number_t(MemoryLayout<mach_task_basic_info>.size / MemoryLayout<integer_t>.size)
        let status = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(MACH_TASK_BASIC_INFO), $0, &count)
            }
        }
        return status == KERN_SUCCESS ? UInt64(info.resident_size) : 0
    }

    private enum AuditError: LocalizedError {
        case failure(String)

        var errorDescription: String? {
            switch self { case .failure(let reason): return reason }
        }
    }
}

private final class AuditXML: NSObject, XMLParserDelegate {
    var stack: [String] = []
    var elements: [(name: String, attributes: [String: String], depth: Int, parent: String?)] = []

    func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?,
                qualifiedName: String?, attributes: [String: String]) {
        elements.append((name, attributes, stack.count, stack.last))
        stack.append(name)
    }

    func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName: String?) {
        stack.removeLast()
    }
}
#endif
