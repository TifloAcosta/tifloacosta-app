package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource
import java.io.StringReader

class NativeReaderTextDaisyTest {
    @get:Rule val folder = TemporaryFolder()
    private val sample = "Primera línea & <etiqueta>\n\nOtra línea con ñ, 漢字 y 😀."
    private val ns = "http://www.daisy.org/z3986/2005/dtbook/"
    private fun members(format: String): Map<String, ByteArray> {
        val out = ByteArrayOutputStream()
        NativeReaderBatchDocumentExport.write(out, listOf(NativeReaderBatchDocumentExport.Source("1", "Café & té") { sample }),
            NativeReaderBatchDocumentExport.Format.valueOf(format), "es")
        val outer = unzip(out.toByteArray())
        assertEquals(listOf("Café & té.zip"), outer.keys.toList())
        return unzip(outer.values.single())
    }
    private fun unzip(bytes: ByteArray): Map<String, ByteArray> = linkedMapOf<String, ByteArray>().apply {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                assertNull(put(entry.name, zip.readBytes()))
            }
        }
    }
    private fun xml(bytes: ByteArray): org.w3c.dom.Document {
        // Tests never retrieve an external DTD.
        val text = bytes.toString(Charsets.UTF_8).replace(Regex("<!DOCTYPE[^>]*>"), "")
        return DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder().parse(InputSource(StringReader(text)))
    }
    private fun fixture(files: Map<String, ByteArray>): Map<String, File> =
        files.entries.associate { (name, value) -> name to folder.newFile().apply { writeBytes(value) } }
    private fun doc(body: String) = """<?xml version="1.0" encoding="UTF-8"?><dtbook xmlns="$ns" version="2005-3"><head><meta name="example" content="metadata-not-text"/></head><book><bodymatter><level1>$body</level1></bodymatter></book></dtbook>""".toByteArray()
    private fun localResolve(base: String, ref: String, names: Set<String>): String? {
        return try {
            val relative = java.net.URI(base).resolve(ref)
            if (relative.isAbsolute || relative.path.startsWith("/") || relative.path.startsWith("../")) null
            else relative.path.takeIf { it in names }
        } catch (_: Exception) { null }
    }

    @Test fun daisy2PackageHasNccSmilAndAllTextTargets() {
        val files = members("DAISY2")
        assertEquals(setOf("ncc.html", "book.smil", "book.xhtml"), files.keys)
        val ncc = xml(files.getValue("ncc.html"))
        val smil = xml(files.getValue("book.smil"))
        val chapter = xml(files.getValue("book.xhtml"))
        val anchor = ncc.getElementsByTagNameNS("*", "a").item(0) as org.w3c.dom.Element
        assertTrue(anchor.getAttribute("href").startsWith("book.smil#"))
        val pars = smil.getElementsByTagNameNS("*", "par")
        val texts = smil.getElementsByTagNameNS("*", "text")
        assertEquals(2, pars.length)
        assertEquals(2, texts.length)
        assertEquals(0, smil.getElementsByTagNameNS("*", "audio").length)
        val ids = (0 until pars.length).map { (pars.item(it) as org.w3c.dom.Element).getAttribute("id") }
        assertTrue(anchor.getAttribute("href").substringAfter('#') in ids)
        assertTrue(chapter.documentElement.textContent.contains("Primera línea & <etiqueta>"))
        assertTrue(chapter.documentElement.textContent.contains("Otra línea con ñ, 漢字 y 😀."))
        val paragraphs = chapter.getElementsByTagNameNS("*", "p")
        val paraIds = (0 until paragraphs.length).map { (paragraphs.item(it) as org.w3c.dom.Element).getAttribute("id") }
        for (i in 0 until texts.length) {
            val src = (texts.item(i) as org.w3c.dom.Element).getAttribute("src")
            assertEquals("book.xhtml", src.substringBefore('#'))
            assertTrue(src.substringAfter('#') in paraIds)
        }
    }
    @Test fun daisy3RoundTripsThroughActualDtbookImportPath() {
        val files = members("DAISY3")
        assertEquals(setOf("book.opf", "book.ncx", "book.smil", "book.xml"), files.keys)
        val opf = xml(files.getValue("book.opf"))
        val ncx = xml(files.getValue("book.ncx"))
        val timing = xml(files.getValue("book.smil"))
        val book = xml(files.getValue("book.xml"))
        assertEquals(ns, book.documentElement.namespaceURI)
        assertEquals(0, timing.getElementsByTagNameNS("*", "audio").length)
        assertEquals(2, timing.getElementsByTagNameNS("*", "text").length)
        val target = (ncx.getElementsByTagNameNS("*", "content").item(0) as org.w3c.dom.Element).getAttribute("src")
        assertEquals("book.smil#s0", target)
        assertEquals(4, opf.getElementsByTagNameNS("*", "item").length)
        val sync = timing.getElementsByTagNameNS("*", "text")
        val paragraphNodes = book.getElementsByTagNameNS("*", "p")
        val ids = (0 until paragraphNodes.length).map {
            (paragraphNodes.item(it) as org.w3c.dom.Element).getAttribute("id")
        }
        for (i in 0 until sync.length) {
            val src = (sync.item(i) as org.w3c.dom.Element).getAttribute("src")
            assertEquals("book.xml", src.substringBefore('#'))
            assertTrue(src.substringAfter('#') in ids)
        }
        assertEquals(sample, NativeReaderTextDaisy.read(fixture(files), listOf("book.smil"), ::localResolve))
    }
    @Test fun ordersDeclaredDtbooksBySmilAndDoesNotImportNavigationOrArbitraryXml() {
        val files = fixture(linkedMapOf(
            "book.opf" to """<package><manifest><item id="a" media-type="application/x-dtbook+xml" href="a.xml"/><item id="b" media-type="application/x-dtbook+xml" href="b.xml"/></manifest></package>""".toByteArray(),
            "a.xml" to doc("<p>Primera en el manifiesto</p>"),
            "b.xml" to doc("<h1>Capítulo 2</h1><p>Texto <em>en cursiva</em><br/>siguiente línea.</p>"),
            "random.xml" to "<metadata>NO LEER</metadata>".toByteArray(),
            "book.ncx" to "<ncx><docTitle><text>NO LEER</text></docTitle></ncx>".toByteArray(),
            "order.smil" to """<smil><body><seq><par><text src="b.xml#b"/></par><par><text src="b.xml#c"/></par><par><text src="a.xml#a"/></par></seq></body></smil>""".toByteArray()
        ))
        val text = NativeReaderTextDaisy.read(files, listOf("order.smil"), ::localResolve)
        assertEquals("Capítulo 2\n\nTexto en cursiva\nsiguiente línea.\n\nPrimera en el manifiesto", text)
    }
    @Test fun ordinaryExternalDoctypeIsAcceptedWithoutRetrievingIt() {
        val text = """<?xml version="1.0"?><!DOCTYPE dtbook PUBLIC "-//NISO//DTD dtbook 2005-3//EN" "https://invalid.invalid/no.dtd"><dtbook xmlns="$ns"><book><bodymatter><level1><p>Hola</p></level1></bodymatter></book></dtbook>"""
        assertEquals("Hola", NativeReaderTextDaisy.extract(text.toByteArray()))
    }
    @Test fun internalEntitiesAndNonDtbookXmlAreRejected() {
        val xxe = """<!DOCTYPE dtbook [<!ENTITY x SYSTEM "file:///etc/passwd">]><dtbook xmlns="$ns"><book><bodymatter><p>&x;</p></bodymatter></book></dtbook>"""
        assertThrows(IOException::class.java) { NativeReaderTextDaisy.extract(xxe.toByteArray()) }
        assertNull(NativeReaderTextDaisy.extract("<ncx><text>navigation</text></ncx>".toByteArray()))
    }
    @Test fun utf16BookAndOrdinaryDaisy2Fallback() {
        val text = """<?xml version="1.0" encoding="UTF-16"?><dtbook xmlns="$ns"><book><bodymatter><p>Español 😀</p></bodymatter></book></dtbook>"""
        assertEquals("Español 😀", NativeReaderTextDaisy.extract(text.toByteArray(Charsets.UTF_16)))
        assertNull(NativeReaderTextDaisy.read(fixture(members("DAISY2")), listOf("book.smil"), ::localResolve))
    }
    @Test fun smilOnlyDtbookReferenceCanBeRecoveredButMetadataIsNotText() {
        val files = fixture(mapOf(
            "b.xml" to doc("<p>Contenido sin OPF</p>"),
            "metadata.xml" to "<metadata>NO LEER</metadata>".toByteArray(),
            "a.smil" to """<smil><body><seq><par><text src="b.xml#b"/></par><par><text src="metadata.xml#m"/></par></seq></body></smil>""".toByteArray()
        ))
        assertEquals("Contenido sin OPF", NativeReaderTextDaisy.read(files, listOf("a.smil"), ::localResolve))
    }
    @Test fun declaredMissingMemberFailsRatherThanReturningAPartialBook() {
        val files = fixture(mapOf("book.opf" to """<package><manifest><item id="missing" href="gone.xml" media-type="application/x-dtbook+xml"/></manifest></package>""".toByteArray()))
        assertThrows(IOException::class.java) { NativeReaderTextDaisy.read(files, emptyList(), ::localResolve) }
    }
}
