package com.tifloacosta.nativeprototype

import java.io.OutputStream
import java.text.Normalizer
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Exports the extracted text, not the original visual layout. The caller must
 * stage the archive privately and discard it if any source fails. */
internal object NativeReaderBatchDocumentExport {
    enum class Format(val extension: String, val label: String) {
        TXT("txt", "TXT"), HTML("html", "HTML"), RTF("rtf", "RTF"),
        DOCX("docx", "DOCX"), EPUB("epub", "EPUB"), MARKDOWN("md", "Markdown"),
        ODT("odt", "ODT"), FB2("fb2", "FB2"),
        DAISY2("zip", "DAISY 2.02"), DAISY3("zip", "DAISY 3"), PDF("pdf", "PDF");

        val archiveTag: String get() = when (this) {
            DAISY2 -> "daisy2"
            DAISY3 -> "daisy3"
            else -> extension
        }
    }
    data class Source(val id: String, val title: String, val sourceFormat: String = "txt", val read: () -> String)
    const val MAX_DOCUMENTS = 200
    private const val MAX_CHARS_PER_DOCUMENT = 2_000_000
    private const val MAX_TOTAL_BYTES = 100L * 1024 * 1024

    private val unsafe = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private val reserved = Regex("""(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])""")

    private fun safeStem(title: String): String {
        val stem = title.replace(unsafe, "_").trim(' ', '.').take(100)
            .trimEnd { it == ' ' || it == '.' || it.isHighSurrogate() }.ifBlank { "document" }
        return if (reserved.matches(stem.substringBefore('.'))) "_$stem" else stem
    }

    private fun escape(value: String): String = buildString {
        for (c in value) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            else -> append(c)
        }
    }

    fun write(output: OutputStream, sources: List<Source>, format: Format, language: String,
              pdfRenderer: ((String, String, String) -> NativeReaderDocumentPackages.Encoded)? = null) {
        require(sources.size in 1..MAX_DOCUMENTS && sources.map { it.id }.distinct().size == sources.size)
        val lang = language.takeIf { it in listOf("es","en","fr","de","it","pt") } ?: "es"
        val names = mutableSetOf<String>()
        var total = 0L
        ZipOutputStream(output).use { zip ->
            for (source in sources) {
                val text = source.read()
                require(text.isNotBlank() && text.length <= MAX_CHARS_PER_DOCUMENT)
                val stem = safeStem(source.title)
                var filename = "$stem.${format.extension}"
                var suffix = 2
                while (!names.add(Normalizer.normalize(filename, Normalizer.Form.NFC).lowercase(Locale.ROOT))) {
                    filename = "$stem (${suffix++}).${format.extension}"
                }
                val encoded = when (format) {
                    Format.TXT -> text.toByteArray(Charsets.UTF_8).let { NativeReaderDocumentPackages.Encoded(it, it.size.toLong()) }
                    Format.HTML -> {
                        val lines = if (NativeReaderDocumentStructure.supports(source.sourceFormat))
                            NativeReaderDocumentStructure.lines(text, source.sourceFormat) else emptyList()
                        val body = if (lines.any { it.level != null }) NativeReaderDocumentStructure.html(lines) else escape(text)
                        ("<!doctype html><html lang=\"$lang\"><head><meta charset=\"utf-8\">" +
                            "<title>${escape(source.title)}</title></head><body>" +
                            "<main style=\"white-space:pre-wrap\">$body</main></body></html>").toByteArray(Charsets.UTF_8)
                            .let { NativeReaderDocumentPackages.Encoded(it, it.size.toLong()) }
                    }
                    Format.PDF -> requireNotNull(pdfRenderer)(source.title, text, source.sourceFormat)
                    else -> NativeReaderDocumentPackages.render(format, source.title, text, source.sourceFormat)
                }
                total += encoded.uncompressedBytes
                require(total <= MAX_TOTAL_BYTES)
                zip.putNextEntry(ZipEntry(filename))
                zip.write(encoded.bytes)
                zip.closeEntry()
            }
        }
    }
}
