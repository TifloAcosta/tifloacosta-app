package com.tifloacosta.nativeprototype

import java.text.BreakIterator
import java.util.Locale

/** Wrap extracted text without silently deleting characters or splitting grapheme clusters. */
internal object NativeReaderPdfLayout {
    fun paragraphs(text: String): List<String> {
        require(text.length <= 2_000_000)
        require(text.count { it == '\n' || it == '\r' } <= 30_000)
        return text.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ").split('\n')
    }

    fun wrap(text: String, maxWidth: Float, width: (String) -> Float): List<String> {
        require(maxWidth.isFinite() && maxWidth > 0)
        if (text.isEmpty()) return listOf("")
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        val lines = mutableListOf<String>()
        var lineStart = iterator.first()
        var start = lineStart
        var end = iterator.next()
        var accumulated = 0f
        var lastBreak = -1
        while (end != BreakIterator.DONE) {
            val cluster = text.substring(start, end)
            val advance = width(cluster)
            require(advance.isFinite() && advance >= 0f && advance <= maxWidth)
            if (accumulated + advance > maxWidth && start > lineStart) {
                val breakAt = if (lastBreak > lineStart) lastBreak else start
                lines.add(text.substring(lineStart, breakAt))
                lineStart = breakAt
                start = lineStart
                end = iterator.following(start)
                accumulated = 0f
                lastBreak = -1
                continue
            }
            accumulated += advance
            if (cluster.all { it.isWhitespace() }) lastBreak = end
            start = end
            end = iterator.next()
        }
        if (lineStart < text.length) lines.add(text.substring(lineStart))
        return lines
    }
}
