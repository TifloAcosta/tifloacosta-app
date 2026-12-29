package com.tifloacosta.nativeprototype

import java.util.Locale

/** Interpret only heading markers already used by the source importer or Markdown.
 * Plain text, OCR and unstructured formats are never reinterpreted as markup.
 * These are extracted-text semantics, not an exact reconstruction of the source. */
internal object NativeReaderDocumentStructure {
    data class Line(val text: String, val level: Int? = null)
    private val structured = setOf("epub","html","htm","xhtml","xml","docx","odt","md","markdown")
    private val header = Regex("^[ \\t]{0,3}(#{1,6})[ \\t]+(\\S.*)$")
    private val fence = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")

    fun supports(sourceFormat: String): Boolean = sourceFormat.lowercase(Locale.ROOT) in structured

    fun lines(text: String, sourceFormat: String): List<Line> {
        require(text.count { it == '\n' || it == '\r' } <= 100_000)
        return lines(text.replace("\r\n","\n").replace('\r','\n').split('\n'), sourceFormat)
    }

    fun lines(raw: List<String>, sourceFormat: String): List<Line> {
        val format = sourceFormat.lowercase(Locale.ROOT)
        if (format !in structured) return raw.map { Line(it) }
        val markdown = format == "md" || format == "markdown"
        var fenceMarker: Char? = null
        var fenceLength = 0
        return raw.map { line ->
            if (markdown) {
                val match = fence.matchEntire(line)
                if (fenceMarker != null) {
                    if (match != null && match.groupValues[1].first() == fenceMarker &&
                        match.groupValues[1].length >= fenceLength && match.groupValues[2].isBlank()) {
                        fenceMarker = null
                    }
                    return@map Line(line)
                }
                if (match != null) {
                    fenceMarker = match.groupValues[1].first()
                    fenceLength = match.groupValues[1].length
                    return@map Line(line)
                }
            }
            val match = header.matchEntire(line)
            if (match == null) Line(line) else Line(match.groupValues[2], match.groupValues[1].length)
        }
    }

    /** IDs are positional, independent of title or duplicate heading text. */
    fun html(lines: List<Line>): String = lines.mapIndexed { index, line ->
        val text = NativeReaderDocumentPackages.xml(line.text)
        val level = line.level
        if (level != null) """<h$level id="heading-$index">$text</h$level>"""
        else if (line.text.isEmpty()) "<p><br/></p>" else "<p>$text</p>"
    }.joinToString("\n")
}
