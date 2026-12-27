package com.tifloacosta.nativeprototype

/** Navigation that does not modify the saved book format or TTS segmentation. */
internal object ReaderNavigation {
    // These are genuine, recognizable section headings, not guessed "pages".
    private val heading = Regex(
        "(?ium)^[ \\t]*(?:#{1,6}[ \\t]+)?(?:cap[ií]tulo|chapter|secci[oó]n|section|parte|part|libro|book)\\s+" +
            "(?:[0-9]+|[IVXLCDM]+)(?:\\b|[.:])[^\\r\\n]{0,90}"
    )

    /** Include the introductory text before chapter one, if it exists. */
    fun chapterStarts(text: String): List<Int> {
        val offsets = heading.findAll(text).map { it.range.first }.toList()
        return if (offsets.isEmpty()) emptyList() else (listOf(0) + offsets).distinct()
    }

    // PDF extraction and OCR preserve their actual numbered page markers.
    // Other text formats must not acquire invented pages.
    private val pdfPageLine = Regex("""(?m)(?:\A|(?<=\n\n))Página ([1-9][0-9]{0,5})[ \t]*\r?$""")
    fun pdfPageStarts(text: String, format: String): List<Int> {
        if (!format.equals("pdf", ignoreCase = true)) return emptyList()
        var lastPage = 0
        val offsets = mutableListOf<Int>()
        for (match in pdfPageLine.findAll(text)) {
            if (offsets.isEmpty() && match.range.first != 0) return emptyList()
            val page = match.groupValues[1].toIntOrNull() ?: continue
            if (page <= lastPage) continue
            lastPage = page
            offsets.add(match.range.first)
        }
        return offsets.takeIf { it.size > 1 }.orEmpty()
    }

    fun pdfPageNumberAt(text: String, start: Int): Int? =
        pdfPageLine.find(text, start.coerceIn(0, text.length))
            ?.takeIf { it.range.first == start }?.groupValues?.get(1)?.toIntOrNull()

    /** Markdown heading markers are preserved by HTML/EPUB and Office import. */
    private val headingLine = Regex("""(?m)^[ \t]{0,3}#{1,6}[ \t]+\S[^\r\n]*""")
    fun headingStarts(text: String): List<Int> =
        (headingLine.findAll(text).map { it.range.first }.toList() +
            heading.findAll(text).map { it.range.first }.toList()).distinct().sorted()
            .takeIf { it.size > 1 }.orEmpty()

    fun nextWordStart(text: String, current: Int): Int {
        if (text.isBlank()) return 0
        var i = current.coerceIn(0, text.length)
        while (i < text.length && !text[i].isWhitespace()) i++
        while (i < text.length && text[i].isWhitespace()) i++
        return if (i < text.length) i else current.coerceIn(0, text.length)
    }

    fun previousWordStart(text: String, current: Int): Int {
        if (text.isBlank() || current <= 0) return 0
        var i = (current - 1).coerceAtMost(text.lastIndex)
        while (i > 0 && text[i].isWhitespace()) i--
        while (i > 0 && !text[i - 1].isWhitespace()) i--
        return i
    }

    fun wordAt(text: String, current: Int): String {
        if (text.isBlank()) return ""
        var start = current.coerceIn(0, text.lastIndex)
        while (start < text.lastIndex && text[start].isWhitespace()) start++
        while (start > 0 && !text[start - 1].isWhitespace()) start--
        var end = start
        while (end < text.length && !text[end].isWhitespace()) end++
        return text.substring(start, end).take(65)
    }

    /** Each action moves five percentage POINTS of the actual book length. */
    fun percentageStep(offset: Int, length: Int, forward: Boolean): Int {
        if (length <= 0) return 0
        val here = offset.coerceIn(0, length)
        val step = ((length.toLong() * 5 + 50) / 100).coerceAtLeast(1)
        return (here.toLong() + if (forward) step else -step).coerceIn(0, length.toLong()).toInt()
    }

    /** Previous chapter means the one before the current chapter, even mid-chapter. */
    fun chapterStep(chapters: List<Int>, offset: Int, forward: Boolean): Int? {
        val ordered = chapters.distinct().sorted()
        val current = ordered.indexOfLast { it <= offset }
        return ordered.getOrNull(if (forward) current + 1 else current - 1)
    }

    /** Move to the closest saved mark, never changing playback state. */
    fun adjacentMark(marks: List<Int>, offset: Int, forward: Boolean): Int? {
        val ordered = marks.distinct().sorted()
        return if (forward) ordered.firstOrNull { it > offset }
        else ordered.lastOrNull { it < offset }
    }

    /**
     * Estimated TTS minute: baseline 180 words/minute at normal speed.
     * Scan from the current word boundary without retaining huge word lists.
     * Android string offsets remain UTF-16 offsets as used by the reader.
     */
    fun estimatedMinuteStep(text: String, offset: Int, forward: Boolean, rate: Float): Int {
        if (text.isBlank()) return 0
        val words = (180f * rate.coerceIn(0.5f, 3f)).toInt().coerceAtLeast(1)
        var current = offset.coerceIn(0, text.length)
        repeat(words) {
            val next = if (forward) nextWordStart(text, current)
                else previousWordStart(text, current)
            if (next == current) return if (forward) text.length else current
            current = next
        }
        return current
    }
}
