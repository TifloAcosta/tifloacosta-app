package com.tifloacosta.nativeprototype

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDNumberTreeNode
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDMarkInfo
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDMarkedContentReference
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDParentTreeValue
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureTreeRoot
import com.tom_roush.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.interactive.viewerpreferences.PDViewerPreferences
import java.io.ByteArrayOutputStream
import java.text.Bidi

/** Text-only, tagged PDF with real embedded Unicode text. Does not recreate
 * original images, links, or layout; does not claim PDF/UA conformance. */
internal object NativeReaderTaggedPdf {
    private const val FONT = "com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf"
    private const val SIZE = 12f
    private const val MARGIN = 48f
    private const val LEADING = 17f
    private const val MAX_PAGES = 2_000
    private const val MAX_BYTES = 100 * 1024 * 1024

    class UnsupportedText : IllegalArgumentException("Text requires unsupported font or bidirectional layout")

    fun render(context: Context, title: String, text: String, sourceFormat: String = "txt"): NativeReaderDocumentPackages.Encoded {
        require(text.isNotBlank())
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { document ->
            val font = context.assets.open(FONT).use { PDType0Font.load(document, it, true) }
            val root = PDStructureTreeRoot()
            val structure = PDStructureElement("Document", root)
            root.appendKid(structure)
            document.documentCatalog.setStructureTreeRoot(root)
            document.documentCatalog.setMarkInfo(PDMarkInfo().apply { setMarked(true) })
            document.documentCatalog.setLanguage("und") // Source language is not known.
            document.documentCatalog.setViewerPreferences(PDViewerPreferences(COSDictionary()).apply {
                setDisplayDocTitle(true)
            })
            document.documentInformation.title = title.ifBlank { "Document" }
            document.documentInformation.creator = "TifloLector"

            val parents = linkedMapOf<Int, PDParentTreeValue>()
            val widths = HashMap<String, Float>()
            fun width(cluster: String): Float {
                widths[cluster]?.let { return it }
                val result = try {
                    font.getStringWidth(cluster) * SIZE / 1000f
                } catch (_: IllegalArgumentException) {
                    throw UnsupportedText()
                }
                if (widths.size < 4096) widths[cluster] = result
                return result
            }

            var page: PDPage? = null
            var stream: PDPageContentStream? = null
            var pageParents = COSArray()
            var y = 0f
            fun startPage() {
                stream?.close()
                stream = null
                require(parents.size < MAX_PAGES)
                val next = PDPage(PDRectangle.A4)
                val key = parents.size
                next.setStructParents(key)
                next.cosObject.setName(COSName.getPDFName("Tabs"), "S")
                document.addPage(next)
                page = next
                pageParents = COSArray()
                parents[key] = PDParentTreeValue(pageParents)
                stream = PDPageContentStream(document, next)
                y = PDRectangle.A4.height - MARGIN
            }

            try {
                for (lineInfo in NativeReaderDocumentStructure.lines(NativeReaderPdfLayout.paragraphs(text), sourceFormat)) {
                    val paragraph = lineInfo.text
                    val tag = lineInfo.level?.let { "H$it" } ?: "P"
                    if (paragraph.isBlank()) {
                        if (page == null || y < MARGIN) startPage()
                        y -= LEADING
                        continue
                    }
                    val chars = paragraph.toCharArray()
                    if (Bidi.requiresBidi(chars, 0, chars.size)) throw UnsupportedText()
                    val lines = NativeReaderPdfLayout.wrap(paragraph, PDRectangle.A4.width - 2 * MARGIN, ::width)
                    val element = PDStructureElement(tag, structure)
                    structure.appendKid(element)
                    var line = 0
                    while (line < lines.size) {
                        if (page == null || y < MARGIN) startPage()
                        val current = requireNotNull(page)
                        val content = requireNotNull(stream)
                        val mcid = pageParents.size()
                        pageParents.add(element.cosObject)
                        element.appendKid(PDMarkedContentReference().apply {
                            setPage(current)
                            setMCID(mcid)
                        })
                        val props = COSDictionary().apply { setInt(COSName.MCID, mcid) }
                        content.beginMarkedContent(COSName.getPDFName(tag), PDPropertyList.create(props))
                        while (line < lines.size && y >= MARGIN) {
                            content.beginText()
                            content.setFont(font, SIZE)
                            content.newLineAtOffset(MARGIN, y)
                            content.showText(lines[line++])
                            content.endText()
                            y -= LEADING
                        }
                        content.endMarkedContent()
                    }
                }
            } finally {
                stream?.close()
            }
            root.setParentTree(PDNumberTreeNode(PDParentTreeValue::class.java).apply { setNumbers(parents) })
            root.setParentTreeNextKey(parents.size)
            val bytes = object : ByteArrayOutputStream() {
                override fun write(b: Int) {
                    require(count < MAX_BYTES)
                    super.write(b)
                }
                override fun write(b: ByteArray, off: Int, len: Int) {
                    require(len <= MAX_BYTES - count)
                    super.write(b, off, len)
                }
            }
            document.save(bytes)
            return NativeReaderDocumentPackages.Encoded(bytes.toByteArray(), bytes.size().toLong())
        }
    }
}
