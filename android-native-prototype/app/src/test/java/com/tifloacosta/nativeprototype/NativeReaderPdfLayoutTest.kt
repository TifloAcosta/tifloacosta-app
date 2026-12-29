package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class NativeReaderPdfLayoutTest {
    @Test fun wrapsAtWhitespaceWithoutDroppingText() {
        val lines = NativeReaderPdfLayout.wrap("Hola mundo café", 7f) { it.length.toFloat() }
        assertEquals(listOf("Hola ", "mundo ", "café"), lines)
        assertEquals("Hola mundo café", lines.joinToString(""))
    }

    @Test fun neverSplitsAUnicodeSurrogatePairOrCombiningSequence() {
        val text = "a\u0301\uD83D\uDE00b"
        val lines = NativeReaderPdfLayout.wrap(text, 1f) { 1f }
        assertEquals(listOf("a\u0301", "\uD83D\uDE00", "b"), lines)
        assertEquals(text, lines.joinToString(""))
    }

    @Test fun splitsLongWordsAndHandlesBlankLinesAndTabs() {
        assertEquals(listOf("abc", "def", "g"), NativeReaderPdfLayout.wrap("abcdefg", 3f) { it.length.toFloat() })
        assertEquals(listOf("a", "", "b    c"), NativeReaderPdfLayout.paragraphs("a\r\n\rb\tc"))
        assertEquals(listOf(""), NativeReaderPdfLayout.wrap("", 3f) { it.length.toFloat() })
    }

    @Test fun rejectsAnUnrenderableClusterRatherThanLosingIt() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeReaderPdfLayout.wrap("a", 1f) { 2f }
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeReaderPdfLayout.wrap("a", 1f) { Float.NaN }
        }
    }

    @Test fun delegatesPdfRenderingAndStoresExactBytesInZip() {
        val out = ByteArrayOutputStream()
        val payload = "%PDF-test".toByteArray()
        NativeReaderBatchDocumentExport.write(out,
            listOf(NativeReaderBatchDocumentExport.Source("a", "Café") { "Línea" }),
            NativeReaderBatchDocumentExport.Format.PDF, "es") { title, text, sourceFormat ->
            assertEquals("Café", title)
            assertEquals("Línea", text)
            assertEquals("txt", sourceFormat)
            NativeReaderDocumentPackages.Encoded(payload, payload.size.toLong())
        }
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use {
            assertEquals("Café.pdf", it.nextEntry.name)
            assertArrayEquals(payload, it.readBytes())
            assertNull(it.nextEntry)
        }
    }

    @Test fun refusesPdfWithoutRenderer() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeReaderBatchDocumentExport.write(ByteArrayOutputStream(),
                listOf(NativeReaderBatchDocumentExport.Source("a", "A") { "A" }),
                NativeReaderBatchDocumentExport.Format.PDF, "es")
        }
    }
}
