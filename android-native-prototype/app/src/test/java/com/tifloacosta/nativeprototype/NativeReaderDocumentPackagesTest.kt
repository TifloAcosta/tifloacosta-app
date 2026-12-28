package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Document
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipEntry
import javax.xml.parsers.DocumentBuilderFactory

class NativeReaderDocumentPackagesTest {
    private val source = NativeReaderBatchDocumentExport.Source("1", "Café & <libro>") {
        "Primera línea & <etiqueta>\n\n  Otra línea con ñ, 漢字 y 😀."
    }
    private data class Entry(val bytes: ByteArray, val method: Int) {
        val text get() = bytes.toString(Charsets.UTF_8)
    }
    private fun unzip(bytes: ByteArray): Map<String, Entry> = linkedMapOf<String, Entry>().apply {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                assertNull(put(entry.name, Entry(zip.readBytes(), entry.method)))
            }
        }
    }
    private fun export(format: String, input: NativeReaderBatchDocumentExport.Source = source): Entry {
        val out = ByteArrayOutputStream()
        NativeReaderBatchDocumentExport.write(out, listOf(input),
            NativeReaderBatchDocumentExport.Format.valueOf(format), "es")
        return unzip(out.toByteArray()).values.single()
    }
    private fun xml(entry: Entry): Document = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }.newDocumentBuilder().parse(ByteArrayInputStream(entry.bytes))
    @Test fun epubContainsStoredMimeContainerManifestSpineNavigationAndText() {
        val files = unzip(export("EPUB").bytes)
        assertEquals("mimetype", files.keys.first())
        assertEquals(ZipEntry.STORED, files.getValue("mimetype").method)
        assertEquals("application/epub+zip", files.getValue("mimetype").text)
        val container = xml(files.getValue("META-INF/container.xml"))
        val opfPath = (container.getElementsByTagNameNS("*", "rootfile").item(0) as org.w3c.dom.Element)
            .getAttribute("full-path")
        val opf = xml(files.getValue(opfPath))
        assertEquals("Café & <libro>", opf.getElementsByTagNameNS("*", "title").item(0).textContent)
        val items = opf.getElementsByTagNameNS("*", "item")
        val manifest = (0 until items.length).map { items.item(it) as org.w3c.dom.Element }
        val nav = manifest.single { it.getAttribute("properties") == "nav" }
        val spineId = (opf.getElementsByTagNameNS("*", "itemref").item(0) as org.w3c.dom.Element)
            .getAttribute("idref")
        val chapter = manifest.single { it.getAttribute("id") == spineId }
        val prefix = opfPath.substringBeforeLast('/') + "/"
        val navDoc = xml(files.getValue(prefix + nav.getAttribute("href")))
        val href = (navDoc.getElementsByTagNameNS("*", "a").item(0) as org.w3c.dom.Element).getAttribute("href")
        assertEquals(chapter.getAttribute("href"), href.substringBefore('#'))
        val chapterDoc = xml(files.getValue(prefix + chapter.getAttribute("href")))
        assertEquals("Primera línea & <etiqueta>", chapterDoc.getElementsByTagNameNS("*", "p").item(0).textContent)
        assertTrue(chapterDoc.documentElement.textContent.contains("  Otra línea con ñ, 漢字 y 😀."))
        assertEquals(0, chapterDoc.getElementsByTagNameNS("*", "etiqueta").length)
    }
    @Test fun docxHasRelationshipsContentTypesAndUnicodeParagraphs() {
        val files = unzip(export("DOCX").bytes)
        val types = xml(files.getValue("[Content_Types].xml"))
        assertTrue(types.documentElement.textContent.isNotEmpty() || types.getElementsByTagNameNS("*", "Override").length >= 1)
        val rels = xml(files.getValue("_rels/.rels"))
        val relationships = rels.getElementsByTagNameNS("*", "Relationship")
        val targets = (0 until relationships.length).map { (relationships.item(it) as org.w3c.dom.Element).getAttribute("Target") }
        assertTrue("word/document.xml" in targets)
        val doc = xml(files.getValue("word/document.xml"))
        val paragraphs = doc.getElementsByTagNameNS("*", "p")
        assertEquals(3, paragraphs.length)
        assertEquals("Primera línea & <etiqueta>", paragraphs.item(0).textContent)
        assertEquals("  Otra línea con ñ, 漢字 y 😀.", paragraphs.item(2).textContent)
        assertTrue(files.getValue("word/document.xml").text.contains("xml:space=\"preserve\""))
    }
    @Test fun odtHasStoredMimeManifestAndTextWithPreservedSpaces() {
        val files = unzip(export("ODT").bytes)
        assertEquals("mimetype", files.keys.first())
        assertEquals(ZipEntry.STORED, files.getValue("mimetype").method)
        assertEquals("application/vnd.oasis.opendocument.text", files.getValue("mimetype").text)
        val manifest = xml(files.getValue("META-INF/manifest.xml"))
        assertTrue(manifest.getElementsByTagNameNS("*", "file-entry").length >= 4)
        xml(files.getValue("styles.xml"))
        val doc = xml(files.getValue("content.xml"))
        val paragraphs = doc.getElementsByTagNameNS("*", "p")
        assertEquals(3, paragraphs.length)
        assertTrue(paragraphs.item(0).textContent.contains("Primera"))
        assertTrue(paragraphs.item(2).textContent.contains("Otra"))
        assertTrue(doc.getElementsByTagNameNS("*", "s").length > 0)
    }
    @Test fun fb2IsNamespacedXmlWithMetadataAndParagraphs() {
        val doc = xml(export("FB2"))
        assertEquals("http://www.gribuser.ru/xml/fictionbook/2.0", doc.documentElement.namespaceURI)
        assertEquals("Café & <libro>", doc.getElementsByTagNameNS("*", "book-title").item(0).textContent)
        assertEquals("Primera línea & <etiqueta>", doc.getElementsByTagNameNS("*", "p").item(0).textContent)
        assertTrue(doc.documentElement.textContent.contains("Otra línea con ñ, 漢字 y 😀."))
    }
    @Test fun rtfEscapesControlCharactersAndUsesSignedUtf16() {
        val rtf = export("RTF", NativeReaderBatchDocumentExport.Source("1", "Test") { "ñ {x} \\ 😀\nB" }).text
        assertTrue(rtf.startsWith("{\\rtf1"))
        assertTrue(rtf.contains("\\u241 ?"))
        assertTrue(rtf.contains("\\{x\\} \\\\"))
        assertTrue(rtf.contains("\\u-10179 ?\\u-8704 ?"))
        assertTrue(rtf.contains("\\par"))
        assertTrue(rtf.endsWith("}"))
    }
    @Test fun rtfRoundTripsWithTheActualTifloLectorImporter() {
        assertEquals(source.read(), NativeReaderRtf.extract(export("RTF").text))
        val special = "ñ {x} \\ 😀\nB\tC"
        assertEquals(special, NativeReaderRtf.extract(export("RTF", NativeReaderBatchDocumentExport.Source("1", "Test") { special }).text))
    }
    @Test fun markdownTreatsExtractedMarkupAsTextRatherThanActiveHtml() {
        val md = export("MARKDOWN", NativeReaderBatchDocumentExport.Source("1", "Test") { "# A\n<script>\n* B" }).text
        assertFalse(md.contains("<script>"))
        assertTrue(md.contains("\\# A"))
        assertTrue(md.contains("\\* B"))
    }
    @Test fun excessiveParagraphExpansionIsRejectedBeforePackaging() {
        assertThrows(IllegalArgumentException::class.java) {
            export("DOCX", NativeReaderBatchDocumentExport.Source("1", "Test") { "a\n".repeat(100_001) })
        }
    }
    @Test fun expandedPackageBytesCountAgainstTheBatchLimit() {
        val content = "<".repeat(200_000)
        val encoded = NativeReaderDocumentPackages.render(NativeReaderBatchDocumentExport.Format.EPUB, "A", content)
        assertTrue(encoded.uncompressedBytes > 800_000)
        assertTrue(encoded.bytes.size < encoded.uncompressedBytes / 10)
    }
    @Test fun xmlFormatsHandleInvalidXmlControlsAndSupplementaryUnicode() {
        val doc = xml(export("FB2", NativeReaderBatchDocumentExport.Source("1", "A\u0000") { "x\u0000😀" }))
        assertTrue(doc.documentElement.textContent.contains("x�😀"))
    }
}
