package com.tifloacosta.nativeprototype

import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Text-only document packages. No external resources, scripts, active links, or
 * original markup are copied. Source language is not inferred from the UI locale. */
internal object NativeReaderDocumentPackages {
    data class Encoded(val bytes: ByteArray, val uncompressedBytes: Long)
    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
    private const val XHTML = "http://www.w3.org/1999/xhtml"
    private const val EPUB_NS = "http://www.idpf.org/2007/ops"
    private const val DC = "http://purl.org/dc/elements/1.1/"
    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val OFFICE = "urn:oasis:names:tc:opendocument:xmlns:office:1.0"
    private const val TEXT = "urn:oasis:names:tc:opendocument:xmlns:text:1.0"
    private const val MANIFEST = "urn:oasis:names:tc:opendocument:xmlns:manifest:1.0"
    private val dateTime: String get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())

    /** Escape XML 1.0 content, retaining valid supplementary Unicode. */
    internal fun xml(value: String): String = buildString {
        var i = 0
        while (i < value.length) {
            val cp = Character.codePointAt(value, i)
            when (cp) {
                38 -> append("&amp;")
                60 -> append("&lt;")
                62 -> append("&gt;")
                34 -> append("&quot;")
                9, 10, 13 -> append(cp.toChar())
                in 0x20..0xD7FF, in 0xE000..0xFFFD, in 0x10000..0x10FFFF -> appendCodePoint(cp)
                else -> append('\uFFFD')
            }
            i += Character.charCount(cp)
        }
    }

    private fun lines(text: String) = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    private fun encoded(text: String): Encoded = text.toByteArray(Charsets.UTF_8).let { Encoded(it, it.size.toLong()) }

    /** The outer batch quota counts the expanded files inside nested packages. */
    private class PackageWriter(private val mime: String? = null) : AutoCloseable {
        private val buffer = ByteArrayOutputStream()
        private val zip = ZipOutputStream(buffer)
        private var size = 0L
        init {
            if (mime != null) {
                val bytes = mime.toByteArray(Charsets.US_ASCII)
                val entry = ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    this.size = bytes.size.toLong()
                    compressedSize = this.size
                    crc = CRC32().apply { update(bytes) }.value
                    // DOS-representable timestamp: no extended timestamp extra field.
                    time = 1704067200000L
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
                size += bytes.size
            }
        }
        fun add(path: String, contents: String) {
            val data = contents.toByteArray(Charsets.UTF_8)
            size += data.size
            zip.putNextEntry(ZipEntry(path))
            zip.write(data)
            zip.closeEntry()
        }
        fun finish(): Encoded {
            zip.finish()
            return Encoded(buffer.toByteArray(), size)
        }
        override fun close() { zip.close() }
    }

    fun render(format: NativeReaderBatchDocumentExport.Format, title: String, text: String): Encoded {
        val safeTitle = title.ifBlank { "Document" }
        // Each paragraph becomes markup. Bound pathological sources before
        // allocating lists or expanding a document full of line separators.
        if (format in setOf(NativeReaderBatchDocumentExport.Format.EPUB,
                NativeReaderBatchDocumentExport.Format.DOCX, NativeReaderBatchDocumentExport.Format.ODT,
                NativeReaderBatchDocumentExport.Format.FB2)) {
            require(text.count { it == '\n' || it == '\r' } <= 100_000)
        }
        return when (format) {
            NativeReaderBatchDocumentExport.Format.RTF -> encoded(rtf(safeTitle, text))
            NativeReaderBatchDocumentExport.Format.MARKDOWN -> encoded(markdown(text))
            NativeReaderBatchDocumentExport.Format.EPUB -> epub(safeTitle, text)
            NativeReaderBatchDocumentExport.Format.DOCX -> docx(safeTitle, text)
            NativeReaderBatchDocumentExport.Format.ODT -> odt(safeTitle, text)
            NativeReaderBatchDocumentExport.Format.FB2 -> encoded(fb2(safeTitle, text))
            else -> error("Not a packaged format")
        }
    }

    private fun rtf(title: String, text: String): String = buildString {
        append("{\\rtf1\\ansi\\ansicpg1252\\deff0\\uc1{\\fonttbl{\\f0 Arial;}}{\\info{\\title ")
        fun literal(value: String) {
            for (c in value) when (c) {
                '\\', '{', '}' -> append('\\').append(c)
                '\t' -> append("\\tab ")
                '\n' -> append("\\par ")
                in ' '..'~' -> append(c)
                else -> append("\\u").append(c.code.toShort().toInt()).append(" ?")
            }
        }
        literal(title.replace('\r', ' ').replace('\n', ' '))
        append("}}\\pard\\plain\\f0\\fs24 ")
        literal(text.replace("\r\n", "\n").replace('\r', '\n'))
        append('}')
    }

    private fun markdown(text: String): String = buildString {
        // Escape markup rather than turning extracted content into active HTML or links.
        for (c in text) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '\\', '`', '*', '_', '{', '}', '[', ']', '(', ')', '#', '+', '-', '.', '!', '|', '~', '=' ->
                append('\\').append(c)
            else -> append(c)
        }
    }

    private fun epub(title: String, text: String): Encoded {
        val t = xml(title)
        val uuid = "urn:uuid:" + UUID.randomUUID()
        val body = lines(text).joinToString("\n") { if (it.isEmpty()) "<p><br/></p>" else "<p>${xml(it)}</p>" }
        return PackageWriter("application/epub+zip").use { p ->
            p.add("META-INF/container.xml", XML + """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="EPUB/package.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            p.add("EPUB/package.opf", XML + """<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="book-id"><metadata xmlns:dc="$DC"><dc:identifier id="book-id">$uuid</dc:identifier><dc:title>$t</dc:title><dc:language>und</dc:language><meta property="dcterms:modified">$dateTime</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="text" href="text.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="text"/></spine></package>""")
            p.add("EPUB/nav.xhtml", XML + """<html xmlns="$XHTML" xmlns:epub="$EPUB_NS" xml:lang="und" lang="und"><head><title>$t</title></head><body><nav epub:type="toc" id="toc"><h1>$t</h1><ol><li><a href="text.xhtml">$t</a></li></ol></nav></body></html>""")
            p.add("EPUB/text.xhtml", XML + """<html xmlns="$XHTML" xml:lang="und" lang="und"><head><title>$t</title><style>p { white-space: pre-wrap; }</style></head><body>$body</body></html>""")
            p.finish()
        }
    }

    private fun docx(title: String, text: String): Encoded {
        val t = xml(title)
        val body = lines(text).joinToString("") { line ->
            val runs = line.split('\t').joinToString("<w:tab/>") { """<w:t xml:space="preserve">${xml(it)}</w:t>""" }
            "<w:p><w:r>$runs</w:r></w:p>"
        }
        return PackageWriter().use { p ->
            p.add("[Content_Types].xml", XML + """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>""")
            p.add("_rels/.rels", XML + """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>""")
            p.add("docProps/core.xml", XML + """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="$DC"><dc:title>$t</dc:title></cp:coreProperties>""")
            p.add("word/document.xml", XML + """<w:document xmlns:w="$W"><w:body>$body</w:body></w:document>""")
            p.finish()
        }
    }

    private fun odtText(line: String): String = buildString {
        var i = 0
        while (i < line.length) {
            when (line[i]) {
                ' ' -> {
                    val start = i
                    while (i < line.length && line[i] == ' ') i++
                    append("<text:s text:c=\"").append(i - start).append("\"/>")
                }
                '\t' -> { append("<text:tab/>"); i++ }
                else -> {
                    val start = i
                    while (i < line.length && line[i] != ' ' && line[i] != '\t') i++
                    append(xml(line.substring(start, i)))
                }
            }
        }
    }
    private fun odt(title: String, text: String): Encoded {
        val mime = "application/vnd.oasis.opendocument.text"
        val body = lines(text).joinToString("") { "<text:p>${odtText(it)}</text:p>" }
        return PackageWriter(mime).use { p ->
            p.add("META-INF/manifest.xml", XML + """<manifest:manifest xmlns:manifest="$MANIFEST" manifest:version="1.2"><manifest:file-entry manifest:full-path="/" manifest:media-type="$mime" manifest:version="1.2"/><manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="meta.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="styles.xml" manifest:media-type="text/xml"/></manifest:manifest>""")
            p.add("content.xml", XML + """<office:document-content xmlns:office="$OFFICE" xmlns:text="$TEXT" office:version="1.2"><office:body><office:text>$body</office:text></office:body></office:document-content>""")
            p.add("styles.xml", XML + """<office:document-styles xmlns:office="$OFFICE" office:version="1.2"><office:styles/><office:automatic-styles/><office:master-styles/></office:document-styles>""")
            p.add("meta.xml", XML + """<office:document-meta xmlns:office="$OFFICE" xmlns:dc="$DC" office:version="1.2"><office:meta><dc:title>${xml(title)}</dc:title></office:meta></office:document-meta>""")
            p.finish()
        }
    }

    private fun fb2(title: String, text: String): String {
        val body = lines(text).joinToString("") { if (it.isEmpty()) "<empty-line/>" else "<p>${xml(it)}</p>" }
        return XML + """<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><genre>unrecognised</genre><author><nickname>Unknown</nickname></author><book-title>${xml(title)}</book-title><lang>und</lang></title-info><document-info><author><nickname>TifloLector</nickname></author><date value="${dateTime.take(10)}">${dateTime.take(10)}</date><id>${UUID.randomUUID()}</id><version>1.0</version></document-info></description><body><section>$body</section></body></FictionBook>"""
    }
}
