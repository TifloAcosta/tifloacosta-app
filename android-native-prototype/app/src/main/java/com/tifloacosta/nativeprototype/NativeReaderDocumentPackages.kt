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

    fun render(format: NativeReaderBatchDocumentExport.Format, title: String, text: String, sourceFormat: String = "txt"): Encoded {
        val safeTitle = title.ifBlank { "Document" }
        // Each paragraph becomes markup. Bound pathological sources before
        // allocating lists or expanding a document full of line separators.
        if (format in setOf(NativeReaderBatchDocumentExport.Format.EPUB,
                NativeReaderBatchDocumentExport.Format.DOCX, NativeReaderBatchDocumentExport.Format.ODT,
                NativeReaderBatchDocumentExport.Format.FB2)) {
            require(text.count { it == '\n' || it == '\r' } <= 100_000)
        }
        if (format in setOf(NativeReaderBatchDocumentExport.Format.DAISY2,
                NativeReaderBatchDocumentExport.Format.DAISY3)) {
            require(text.count { it == '\n' || it == '\r' } <= 30_000)
        }
        return when (format) {
            NativeReaderBatchDocumentExport.Format.RTF -> encoded(rtf(safeTitle, text))
            NativeReaderBatchDocumentExport.Format.MARKDOWN -> encoded(markdown(text, sourceFormat))
            NativeReaderBatchDocumentExport.Format.EPUB -> epub(safeTitle, text, sourceFormat)
            NativeReaderBatchDocumentExport.Format.DOCX -> docx(safeTitle, text, sourceFormat)
            NativeReaderBatchDocumentExport.Format.ODT -> odt(safeTitle, text, sourceFormat)
            NativeReaderBatchDocumentExport.Format.FB2 -> encoded(fb2(safeTitle, text))
            NativeReaderBatchDocumentExport.Format.DAISY2 -> daisy2(safeTitle, text)
            NativeReaderBatchDocumentExport.Format.DAISY3 -> daisy3(safeTitle, text)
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

    private fun markdown(text: String, sourceFormat: String): String = buildString {
        // Escape markup rather than turning extracted content into active HTML or links.
        fun literal(value: String) {
            for (c in value) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '\\', '`', '*', '_', '{', '}', '[', ']', '(', ')', '#', '+', '-', '.', '!', '|', '~', '=' ->
                append('\\').append(c)
            else -> append(c)
            }
        }
        val structured = if (NativeReaderDocumentStructure.supports(sourceFormat))
            NativeReaderDocumentStructure.lines(text, sourceFormat) else emptyList()
        if (structured.none { it.level != null }) literal(text) else {
            structured.forEachIndexed { index, line ->
                if (index > 0) append('\n')
                line.level?.let { append("#".repeat(it)).append(' ') }
                literal(line.text)
            }
        }
    }

    private fun epub(title: String, text: String, sourceFormat: String): Encoded {
        val t = xml(title)
        val uuid = "urn:uuid:" + UUID.randomUUID()
        val structure = NativeReaderDocumentStructure.lines(text, sourceFormat)
        val body = NativeReaderDocumentStructure.html(structure)
        val navigation = structure.mapIndexedNotNull { index, line ->
            line.level?.let { """<li><a href="text.xhtml#heading-$index">${xml(line.text)}</a></li>""" }
        }.joinToString("").let { headings ->
            val first = structure.indexOfFirst { it.level != null }
            val intro = first < 0 || structure.take(first).any { it.text.isNotBlank() }
            (if (intro) """<li><a href="text.xhtml">$t</a></li>""" else "") + headings
        }
        return PackageWriter("application/epub+zip").use { p ->
            p.add("META-INF/container.xml", XML + """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="EPUB/package.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            p.add("EPUB/package.opf", XML + """<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="book-id"><metadata xmlns:dc="$DC"><dc:identifier id="book-id">$uuid</dc:identifier><dc:title>$t</dc:title><dc:language>und</dc:language><meta property="dcterms:modified">$dateTime</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="text" href="text.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="text"/></spine></package>""")
            p.add("EPUB/nav.xhtml", XML + """<html xmlns="$XHTML" xmlns:epub="$EPUB_NS" xml:lang="und" lang="und"><head><title>$t</title></head><body><nav epub:type="toc" id="toc"><h1>$t</h1><ol>$navigation</ol></nav></body></html>""")
            p.add("EPUB/text.xhtml", XML + """<html xmlns="$XHTML" xml:lang="und" lang="und"><head><title>$t</title><style>p { white-space: pre-wrap; }</style></head><body>$body</body></html>""")
            p.finish()
        }
    }

    private fun docx(title: String, text: String, sourceFormat: String): Encoded {
        val t = xml(title)
        val structure = NativeReaderDocumentStructure.lines(text, sourceFormat)
        val body = structure.joinToString("") { line ->
            val runs = line.text.split('\t').joinToString("<w:tab/>") { """<w:t xml:space="preserve">${xml(it)}</w:t>""" }
            val props = line.level?.let { """<w:pPr><w:pStyle w:val="Heading$it"/><w:outlineLvl w:val="${it-1}"/></w:pPr>""" }.orEmpty()
            "<w:p>$props<w:r>$runs</w:r></w:p>"
        }
        return PackageWriter().use { p ->
            p.add("[Content_Types].xml", XML + """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>""")
            p.add("_rels/.rels", XML + """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>""")
            p.add("docProps/core.xml", XML + """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="$DC"><dc:title>$t</dc:title></cp:coreProperties>""")
            p.add("word/document.xml", XML + """<w:document xmlns:w="$W"><w:body>$body</w:body></w:document>""")
            p.add("word/_rels/document.xml.rels", XML + """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            val styles=(1..6).joinToString("") { level -> """<w:style w:type="paragraph" w:styleId="Heading$level"><w:name w:val="heading $level"/><w:pPr><w:outlineLvl w:val="${level-1}"/></w:pPr><w:rPr><w:b/></w:rPr></w:style>""" }
            p.add("word/styles.xml", XML + """<w:styles xmlns:w="$W">$styles</w:styles>""")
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
    private fun odt(title: String, text: String, sourceFormat: String): Encoded {
        val mime = "application/vnd.oasis.opendocument.text"
        val body = NativeReaderDocumentStructure.lines(text, sourceFormat).joinToString("") { line ->
            val content = odtText(line.text)
            line.level?.let { """<text:h text:outline-level="$it">$content</text:h>""" } ?: "<text:p>$content</text:p>"
        }
        return PackageWriter(mime).use { p ->
            p.add("META-INF/manifest.xml", XML + """<manifest:manifest xmlns:manifest="$MANIFEST" manifest:version="1.2"><manifest:file-entry manifest:full-path="/" manifest:media-type="$mime" manifest:version="1.2"/><manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="meta.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="styles.xml" manifest:media-type="text/xml"/></manifest:manifest>""")
            p.add("content.xml", XML + """<office:document-content xmlns:office="$OFFICE" xmlns:text="$TEXT" office:version="1.2"><office:body><office:text>$body</office:text></office:body></office:document-content>""")
            p.add("styles.xml", XML + """<office:document-styles xmlns:office="$OFFICE" office:version="1.2"><office:styles/><office:automatic-styles/><office:master-styles/></office:document-styles>""")
            p.add("meta.xml", XML + """<office:document-meta xmlns:office="$OFFICE" xmlns:dc="$DC" office:version="1.2"><office:meta><dc:title>${xml(title)}</dc:title></office:meta></office:document-meta>""")
            p.finish()
        }
    }

    // A flat text-only talking book: each nonblank source line has its own
    // synchronization target; the title is the sole navigation entry because
    // the source is extracted text, not an original structural representation.
    private fun daisyParagraphs(text: String): List<String> = lines(text).filter { it.isNotBlank() }.also {
        require(it.isNotEmpty())
    }

    private fun daisy2(title: String, text: String): Encoded {
        val t = xml(title)
        val uid = "urn:uuid:" + UUID.randomUUID()
        val paragraphs = daisyParagraphs(text)
        val nccMeta = linkedMapOf(
            "dc:title" to t, "dc:format" to "Daisy 2.02", "dc:identifier" to uid,
            "dc:publisher" to "TifloLector", "dc:date" to dateTime.take(10), "dc:language" to "und",
            "ncc:charset" to "UTF-8", "ncc:multimediaType" to "textNcc", "ncc:totalTime" to "00:00:00",
            "ncc:tocItems" to "1", "ncc:files" to "3", "ncc:pageFront" to "0", "ncc:pageNormal" to "0",
            "ncc:pageSpecial" to "0", "ncc:depth" to "1"
        ).entries.joinToString("") { """<meta name="${it.key}" content="${it.value}"/>""" }
        val htmlDtd = """<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Transitional//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd">"""
        val smilDtd = """<!DOCTYPE smil PUBLIC "-//W3C//DTD SMIL 1.0//EN" "http://www.w3.org/TR/REC-smil/SMIL10.dtd">"""
        val charset = """<meta http-equiv="Content-Type" content="text/html; charset=UTF-8"/>"""
        val timing = paragraphs.mapIndexed { i, _ -> """<par id="s$i" endsync="last"><text id="t$i" src="book.xhtml#p$i"/></par>""" }.joinToString("")
        val body = paragraphs.mapIndexed { i, p -> """<p id="p$i">${xml(p)}</p>""" }.joinToString("\n")
        return PackageWriter().use { p ->
            p.add("ncc.html", XML + htmlDtd + """<html xmlns="$XHTML"><head><title>$t</title>$charset$nccMeta</head><body><h1 id="start" class="title"><a href="book.smil#s0">$t</a></h1></body></html>""")
            p.add("book.smil", XML + smilDtd + """<smil><head><meta name="dc:format" content="Daisy 2.02"/><meta name="dc:identifier" content="$uid"/><layout><region id="txtView"/></layout></head><body><seq dur="0.0s">$timing</seq></body></smil>""")
            p.add("book.xhtml", XML + htmlDtd + """<html xmlns="$XHTML"><head><title>$t</title>$charset</head><body>$body</body></html>""")
            p.finish()
        }
    }

    private fun daisy3(title: String, text: String): Encoded {
        val t = xml(title)
        val uid = "urn:uuid:" + UUID.randomUUID()
        val paragraphs = daisyParagraphs(text)
        val timing = paragraphs.mapIndexed { i, _ -> """<par id="s$i"><text id="t$i" src="book.xml#p$i"/></par>""" }.joinToString("")
        val body = paragraphs.mapIndexed { i, p -> """<p id="p$i" smilref="book.smil#s$i">${xml(p)}</p>""" }.joinToString("")
        return PackageWriter().use { p ->
            p.add("book.opf", XML + """<!DOCTYPE package PUBLIC "+//ISBN 0-9673008-1-9//DTD OEB 1.2 Package//EN" "http://www.daisy.org/z3986/2005/oebpkg12.dtd"><package xmlns="http://openebook.org/namespaces/oeb-package/1.0/" unique-identifier="uid"><metadata><dc-metadata xmlns:dc="$DC"><dc:Title>$t</dc:Title><dc:Identifier id="uid">$uid</dc:Identifier><dc:Language>und</dc:Language></dc-metadata><x-metadata><meta name="dtb:multimediaType" content="textNCX"/><meta name="dtb:multimediaContent" content="text"/><meta name="dtb:totalTime" content="00:00:00"/></x-metadata></metadata><manifest><item id="package" href="book.opf" media-type="text/xml"/><item id="book" href="book.xml" media-type="application/x-dtbook+xml"/><item id="nav" href="book.ncx" media-type="application/x-dtbncx+xml"/><item id="timing" href="book.smil" media-type="application/smil"/></manifest><spine><itemref idref="timing"/></spine></package>""")
            p.add("book.ncx", XML + """<!DOCTYPE ncx PUBLIC "-//NISO//DTD ncx 2005-1//EN" "http://www.daisy.org/z3986/2005/ncx-2005-1.dtd"><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1" xml:lang="und"><head><meta name="dtb:uid" content="$uid"/><meta name="dtb:depth" content="1"/><meta name="dtb:totalPageCount" content="0"/><meta name="dtb:maxPageNumber" content="0"/></head><docTitle><text>$t</text></docTitle><navMap><navPoint id="nav0" playOrder="1"><navLabel><text>$t</text></navLabel><content src="book.smil#s0"/></navPoint></navMap></ncx>""")
            p.add("book.smil", XML + """<!DOCTYPE smil PUBLIC "-//NISO//DTD dtbsmil 2005-1//EN" "http://www.daisy.org/z3986/2005/dtbsmil-2005-1.dtd"><smil xmlns="http://www.w3.org/2001/SMIL20/"><head><meta name="dtb:uid" content="$uid"/><meta name="dtb:totalElapsedTime" content="00:00:00"/></head><body><seq id="sequence">$timing</seq></body></smil>""")
            p.add("book.xml", XML + """<!DOCTYPE dtbook PUBLIC "-//NISO//DTD dtbook 2005-3//EN" "http://www.daisy.org/z3986/2005/dtbook-2005-3.dtd"><dtbook xmlns="http://www.daisy.org/z3986/2005/dtbook/" version="2005-3" xml:lang="und"><head><meta name="dtb:uid" content="$uid"/><meta name="dc:Title" content="$t"/></head><book><bodymatter><level1>$body</level1></bodymatter></book></dtbook>""")
            p.finish()
        }
    }

    private fun fb2(title: String, text: String): String {
        val body = lines(text).joinToString("") { if (it.isEmpty()) "<empty-line/>" else "<p>${xml(it)}</p>" }
        return XML + """<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><genre>unrecognised</genre><author><nickname>Unknown</nickname></author><book-title>${xml(title)}</book-title><lang>und</lang></title-info><document-info><author><nickname>TifloLector</nickname></author><date value="${dateTime.take(10)}">${dateTime.take(10)}</date><id>${UUID.randomUUID()}</id><version>1.0</version></document-info></description><body><section>$body</section></body></FictionBook>"""
    }
}
