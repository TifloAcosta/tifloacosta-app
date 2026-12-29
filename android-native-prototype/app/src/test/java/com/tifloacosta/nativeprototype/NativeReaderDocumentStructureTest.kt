package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

class NativeReaderDocumentStructureTest {
    private val source = "Introducción\n# Capítulo & uno\nTexto <literal>\n## Sección\n# Capítulo & uno"
    private fun unzip(bytes: ByteArray): Map<String, ByteArray> = linkedMapOf<String, ByteArray>().apply {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                put(entry.name, zip.readBytes())
            }
        }
    }
    private fun output(format: NativeReaderBatchDocumentExport.Format, sourceFormat: String = "epub", text: String = source): ByteArray {
        val out=ByteArrayOutputStream()
        NativeReaderBatchDocumentExport.write(out,listOf(NativeReaderBatchDocumentExport.Source("1","Libro",sourceFormat){text}),format,"es")
        return unzip(out.toByteArray()).values.single()
    }
    private fun parse(bytes: ByteArray)=DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware=true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    @Test fun headingsOnlyForStructuredSourcesNeverGuessesFromWords() {
        val lines=NativeReaderDocumentStructure.lines(source,"epub")
        assertEquals(listOf(null,1,null,2,1),lines.map{it.level})
        assertEquals("Capítulo & uno",lines[1].text)
        assertTrue(NativeReaderDocumentStructure.lines(source,"txt").all{it.level==null})
        assertEquals("# Capítulo & uno",NativeReaderDocumentStructure.lines(source,"txt")[1].text)
        assertNull(NativeReaderDocumentStructure.lines("Capítulo 1","epub").single().level)
        assertNull(NativeReaderDocumentStructure.lines("####### invalid","epub").single().level)
    }

    @Test fun markdownFencedCodeDoesNotTurnIntoHeadings() {
        val lines=NativeReaderDocumentStructure.lines("# Uno\n~~~\n# literal\n~~~\n## Dos","markdown")
        assertEquals(listOf(1,null,null,null,2),lines.map{it.level})
        assertEquals("# literal",lines[2].text)
    }

    @Test fun epubNavigationLinksResolveToRealUniqueHeadingsIncludingDuplicates() {
        val entries=unzip(output(NativeReaderBatchDocumentExport.Format.EPUB))
        val nav=parse(entries.getValue("EPUB/nav.xhtml"))
        val body=parse(entries.getValue("EPUB/text.xhtml"))
        val anchors=nav.getElementsByTagNameNS("*","a")
        val ids=(0 until anchors.length).map{(anchors.item(it) as Element).getAttribute("href")}
            .filter{it.contains('#')}.map{it.substringAfter('#')}
        assertEquals(listOf("heading-1","heading-3","heading-4"),ids)
        val headings=body.getElementsByTagNameNS("*","h1")
        assertEquals("Capítulo & uno",headings.item(0).textContent)
        assertEquals(2,headings.length)
        assertEquals("Sección",body.getElementsByTagNameNS("*","h2").item(0).textContent)
        assertEquals("Introducción",body.getElementsByTagNameNS("*","p").item(0).textContent)
        assertEquals("Texto <literal>",body.getElementsByTagNameNS("*","p").item(1).textContent)
    }

    @Test fun htmlMarkdownAndOfficeHaveSemanticHeadingsAndSafeText() {
        val html=output(NativeReaderBatchDocumentExport.Format.HTML).toString(Charsets.UTF_8)
        assertTrue(html.contains("<h1 id=\"heading-1\">Capítulo &amp; uno</h1>"))
        assertTrue(html.contains("Texto &lt;literal&gt;"))
        val md=output(NativeReaderBatchDocumentExport.Format.MARKDOWN).toString(Charsets.UTF_8)
        assertTrue(md.contains("# Capítulo &amp; uno"))
        assertTrue(md.contains("## Sección"))
        val word=unzip(output(NativeReaderBatchDocumentExport.Format.DOCX))
        val doc=parse(word.getValue("word/document.xml"))
        val styles=doc.getElementsByTagNameNS("*","pStyle")
        assertEquals(3,styles.length)
        assertEquals("Heading2",(styles.item(1) as Element).getAttributeNS("http://schemas.openxmlformats.org/wordprocessingml/2006/main","val"))
        assertEquals(6,parse(word.getValue("word/styles.xml")).getElementsByTagNameNS("*","style").length)
        val odt=unzip(output(NativeReaderBatchDocumentExport.Format.ODT))
        val odtDoc=parse(odt.getValue("content.xml"))
        val h=odtDoc.getElementsByTagNameNS("*","h")
        assertEquals(3,h.length)
        assertEquals("2",(h.item(1) as Element).getAttributeNS("urn:oasis:names:tc:opendocument:xmlns:text:1.0","outline-level"))
    }

    @Test fun odtImporterPreservesInterleavedHeadingOrderAndLevels() {
        val odt=unzip(output(NativeReaderBatchDocumentExport.Format.ODT))
        assertEquals(source,NativeReaderOpenDocument.extract("odt",odt))
        val extracted=NativeReaderOpenDocument.extract("odt",odt)
        assertEquals(listOf(null,1,null,2,1),NativeReaderDocumentStructure.lines(extracted,"odt").map{it.level})
    }

    @Test fun plainTextAndLiteralHashAreNotChangedByExport() {
        val txt=output(NativeReaderBatchDocumentExport.Format.TXT).toString(Charsets.UTF_8)
        assertEquals(source,txt)
        val html=output(NativeReaderBatchDocumentExport.Format.HTML,"txt").toString(Charsets.UTF_8)
        assertFalse(html.contains("<h1"))
        assertTrue(html.contains("# Capítulo &amp; uno"))
        val md=output(NativeReaderBatchDocumentExport.Format.MARKDOWN,"txt").toString(Charsets.UTF_8)
        assertTrue(md.contains("\\# Capítulo"))
    }

    @Test fun pdfReceivesSourceFormatWithoutAlteringExtractedText() {
        val out=ByteArrayOutputStream()
        NativeReaderBatchDocumentExport.write(out,listOf(NativeReaderBatchDocumentExport.Source("1","Libro","docx"){source}),
            NativeReaderBatchDocumentExport.Format.PDF,"es"){title,text,format ->
            assertEquals("Libro",title)
            assertEquals(source,text)
            assertEquals("docx",format)
            NativeReaderDocumentPackages.Encoded(byteArrayOf(1),1L)
        }
    }
}
