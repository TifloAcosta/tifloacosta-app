package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class NativeReaderBatchDocumentExportTest {
    private fun archive(format: NativeReaderBatchDocumentExport.Format,
                        vararg sources: NativeReaderBatchDocumentExport.Source): Map<String, String> {
        val bytes = ByteArrayOutputStream()
        NativeReaderBatchDocumentExport.write(bytes, sources.toList(), format, "es")
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                assertNull(entries.put(entry.name, zip.readBytes().toString(Charsets.UTF_8)))
            }
        }
        return entries
    }

    @Test fun textBatchPreservesUnicodeAndOrderAndResolvesCollisions() {
        val files = archive(NativeReaderBatchDocumentExport.Format.TXT,
            NativeReaderBatchDocumentExport.Source("a", "Café") { "Línea 1\nLínea 2" },
            NativeReaderBatchDocumentExport.Source("b", "CAFÉ") { "otro texto" })
        assertEquals(listOf("Café.txt", "CAFÉ (2).txt"), files.keys.toList())
        assertEquals("Línea 1\nLínea 2", files["Café.txt"])
        assertEquals("otro texto", files["CAFÉ (2).txt"])
    }

    @Test fun htmlEscapesTextAndTitleAndDoesNotActivateMarkup() {
        val files = archive(NativeReaderBatchDocumentExport.Format.HTML,
            NativeReaderBatchDocumentExport.Source("a", "A & B") { "<script>alert(1)</script>\n5 > 3" })
        val html = files.values.single()
        assertTrue(html.contains("<title>A &amp; B</title>"))
        assertTrue(html.contains("lang=\"es\""))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;\n5 &gt; 3"))
        assertFalse(html.contains("<script>"))
    }

    @Test fun unsafeOrReservedTitlesCannotEscapeArchive() {
        val files = archive(NativeReaderBatchDocumentExport.Format.TXT,
            NativeReaderBatchDocumentExport.Source("a", "../ruta/archivo") { "A" },
            NativeReaderBatchDocumentExport.Source("b", "CON") { "B" })
        assertEquals(listOf("_ruta_archivo.txt", "_CON.txt"), files.keys.toList())
        assertTrue(files.keys.none { it.contains('/') || it.contains('\\') || it.startsWith(".") })
    }

    @Test fun blankOrDuplicateDocumentsFailRatherThanSilentlyOmittingContent() {
        val bytes = ByteArrayOutputStream()
        assertThrows(IllegalArgumentException::class.java) {
            NativeReaderBatchDocumentExport.write(bytes,
                listOf(NativeReaderBatchDocumentExport.Source("a", "A") { " " }),
                NativeReaderBatchDocumentExport.Format.TXT, "es")
        }
        assertThrows(IllegalArgumentException::class.java) {
            archive(NativeReaderBatchDocumentExport.Format.TXT,
                NativeReaderBatchDocumentExport.Source("a", "A") { "A" },
                NativeReaderBatchDocumentExport.Source("a", "B") { "B" })
        }
    }

    @Test fun exceedsMaximumCountBeforeReadingAnySource() {
        var reads = 0
        val sources = (1..201).map { number ->
            NativeReaderBatchDocumentExport.Source(number.toString(), "$number") { reads++; "text" }
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeReaderBatchDocumentExport.write(ByteArrayOutputStream(), sources,
                NativeReaderBatchDocumentExport.Format.TXT, "es")
        }
        assertEquals(0, reads)
    }

    @Test fun sourceThatDisappearsFailsTheWholePreparation() {
        var laterReads = 0
        assertThrows(java.io.IOException::class.java) {
            archive(NativeReaderBatchDocumentExport.Format.TXT,
                NativeReaderBatchDocumentExport.Source("a", "One") { "first" },
                NativeReaderBatchDocumentExport.Source("b", "Gone") { throw java.io.IOException("gone") },
                NativeReaderBatchDocumentExport.Source("c", "Later") { laterReads++; "third" })
        }
        assertEquals(0, laterReads)
    }
}
