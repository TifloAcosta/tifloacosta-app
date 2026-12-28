package com.tifloacosta.nativeprototype

import java.io.File
import java.io.IOException
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler

/** Read only DTBook content associated with a DAISY package, never loose
 * XML metadata. The archive owner provides sandboxed files and path resolution. */
internal object NativeReaderTextDaisy {
    private const val DTBOOK = "http://www.daisy.org/z3986/2005/dtbook/"
    private const val MAX_XML = 16 * 1024 * 1024
    private const val MAX_META = 4 * 1024 * 1024
    private const val MAX_TEXT = 6 * 1024 * 1024
    private const val MAX_MEMBERS = 1200
    private val externalDtd = Regex(
        """<!DOCTYPE\s+(?:dtbook|package|smil|ncx|html)\s+(?:PUBLIC\s+["'][^"'<>\[\]]+["']\s+["'][^"'<>\[\]]+["']|SYSTEM\s+["'][^"'<>\[\]]+["'])\s*>""",
        RegexOption.IGNORE_CASE
    )
    private val prohibited = Regex("<!\\s*(?:DOCTYPE|ENTITY)\\b", RegexOption.IGNORE_CASE)
    private val encoding = Regex("""<\?xml[^>]+encoding\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("[\\t\\r\\n ]+")
    private val block = setOf("p", "h1", "h2", "h3", "h4", "h5", "h6", "hd", "doctitle", "docauthor",
        "li", "dt", "dd", "caption", "blockquote", "tr", "td", "th", "div", "line",
        "pagenum", "note", "prodnote", "sidebar", "address")

    private fun decoded(bytes: ByteArray): String {
        if (bytes.isEmpty() || bytes.size > MAX_XML) throw IOException("DTBook vacío o demasiado grande.")
        val utf16 = bytes.size >= 2 && ((bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) ||
            (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()))
        val charset = when {
            utf16 -> Charsets.UTF_16
            bytes.size >= 2 && bytes[0] == 0.toByte() && bytes[1] == '<'.code.toByte() -> Charsets.UTF_16BE
            bytes.size >= 2 && bytes[0] == '<'.code.toByte() && bytes[1] == 0.toByte() -> Charsets.UTF_16LE
            else -> {
                val header = bytes.copyOfRange(0, minOf(bytes.size, 512)).toString(Charsets.ISO_8859_1)
                when (encoding.find(header)?.groupValues?.get(1)?.lowercase(Locale.ROOT)) {
                    null, "utf-8", "utf8" -> Charsets.UTF_8
                    "iso-8859-1", "latin1" -> Charsets.ISO_8859_1
                    "windows-1252", "cp1252" -> Charset.forName("windows-1252")
                    else -> throw IOException("Codificación DTBook no compatible.")
                }
            }
        }
        return try {
            charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        } catch (e: Exception) { throw IOException("Codificación DTBook incorrecta.", e) }
    }

    private fun parse(bytes: ByteArray): Document {
        // Accept the ordinary external declarations of DAISY without ever
        // loading their DTD. Internal subsets and entity declarations fail.
        val source = decoded(bytes).replace(externalDtd, "")
        if (prohibited.containsMatchIn(source)) throw IOException("DTD o entidad no permitida.")
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isValidating = false
                isExpandEntityReferences = false
                // Android/JVM implementations expose different optional features.
                // Rejecting declarations above and the resolver below protect
                // even parsers that do not support these additional flags.
                for ((name, value) in listOf(
                    "http://apache.org/xml/features/disallow-doctype-decl" to true,
                    "http://xml.org/sax/features/external-general-entities" to false,
                    "http://xml.org/sax/features/external-parameter-entities" to false,
                    "http://apache.org/xml/features/nonvalidating/load-external-dtd" to false
                )) runCatching { setFeature(name, value) }
                runCatching { isXIncludeAware = false }
            }
            factory.newDocumentBuilder().apply {
                setEntityResolver { _, _ -> throw SAXException("External entity prohibited") }
                setErrorHandler(object : DefaultHandler() {
                    override fun error(e: SAXParseException) { throw e }
                    override fun fatalError(e: SAXParseException) { throw e }
                })
            }.parse(InputSource(StringReader(source)))
        } catch (e: Exception) { throw IOException("XML DAISY no válido.", e) }
    }

    private fun member(file: File, cap: Int): ByteArray {
        if (!file.isFile || file.length() !in 1L..cap.toLong()) throw IOException("Miembro DAISY no disponible o demasiado grande.")
        return file.inputStream().use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16384)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (output.size() + n > cap) throw IOException("Miembro DAISY demasiado grande.")
                output.write(buffer, 0, n)
            }
            output.toByteArray()
        }
    }

    private fun elements(doc: Document, tag: String): Sequence<Element> {
        val nodes = doc.getElementsByTagNameNS("*", tag)
        return (0 until nodes.length).asSequence().mapNotNull { nodes.item(it) as? Element }
    }

    /** Null denotes non-DTBook, not an empty or corrupt declared book. */
    fun extract(bytes: ByteArray): String? {
        val document = parse(bytes)
        val root = document.documentElement
        if (root.localName != "dtbook" || root.namespaceURI.orEmpty() !in setOf("", DTBOOK)) return null
        val book = elements(document, "book").firstOrNull()
            ?: throw IOException("DTBook sin contenido del libro.")
        val out = StringBuilder()
        val current = StringBuilder()
        fun flush() {
            val value = current.toString().lineSequence().map { spaces.replace(it, " ").trim() }
                .joinToString("\n").trim()
            current.setLength(0)
            if (value.isBlank()) return
            if (out.length + value.length + 2 > MAX_TEXT) throw IOException("Texto DAISY demasiado grande.")
            if (out.isNotEmpty()) out.append("\n\n")
            out.append(value)
        }
        fun walk(node: Node, depth: Int) {
            if (depth > 128) throw IOException("DTBook con demasiados niveles.")
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val text = node.nodeValue.orEmpty()
                    if (current.length + text.length > MAX_TEXT) throw IOException("Texto DAISY demasiado grande.")
                    current.append(spaces.replace(text, " "))
                }
                Node.ELEMENT_NODE -> {
                    val e = node as Element
                    val tag = e.localName.orEmpty().lowercase(Locale.ROOT)
                    if (tag in setOf("head","meta","script","style")) return
                    if (tag == "br") { current.append('\n'); return }
                    if (tag == "img") {
                        val alt = e.getAttribute("alt").trim()
                        if (alt.isNotBlank()) current.append(' ').append(alt).append(' ')
                        return
                    }
                    val boundary = tag in block
                    if (boundary) flush()
                    val children = node.childNodes
                    for (i in 0 until children.length) walk(children.item(i), depth + 1)
                    if (boundary) flush()
                }
            }
        }
        walk(book, 0)
        flush()
        return out.toString()
    }

    /** SMIL order takes precedence over OPF manifest order. A declared member
     * must be readable; do not silently import a partial text-only book. */
    fun read(files: Map<String, File>, smilOrder: List<String>,
             resolve: (String, String, Set<String>) -> String?): String? {
        val declared = linkedSetOf<String>()
        val ordered = linkedSetOf<String>()
        val names = files.keys
        // Ordinary DAISY 2.02 XHTML books should use the existing importer
        // without parsing every SMIL a second time.
        if (names.none { it.endsWith(".opf", true) || it.endsWith(".xml", true) || it.endsWith(".dtbook", true) }) return null
        for (opf in names.filter { it.endsWith(".opf", true) }) {
            val doc = try { parse(member(files.getValue(opf), MAX_META)) } catch (_: IOException) { continue }
            for (item in elements(doc, "item")) {
                if (item.getAttribute("media-type").lowercase(Locale.ROOT) != "application/x-dtbook+xml") continue
                val path = resolve(opf, item.getAttribute("href"), names)
                    ?: throw IOException("Falta un documento de texto DAISY declarado en el paquete.")
                declared.add(path)
                if (declared.size > MAX_MEMBERS) throw IOException("Demasiados documentos DTBook.")
            }
        }
        for (smil in smilOrder.distinct()) {
            val file = files[smil] ?: continue
            val doc = try { parse(member(file, MAX_META)) } catch (_: IOException) { continue }
            for (element in elements(doc, "text")) {
                val path = resolve(smil, element.getAttribute("src"), names) ?: continue
                if (path in declared || path.endsWith(".xml", true) || path.endsWith(".dtbook", true)) {
                    ordered.add(path)
                    if (ordered.size > MAX_MEMBERS) throw IOException("Demasiados documentos DTBook.")
                }
            }
        }
        ordered.addAll(declared)
        if (ordered.size > MAX_MEMBERS) throw IOException("Demasiados documentos DTBook.")
        val out = StringBuilder()
        for (path in ordered) {
            val text = try { extract(member(files.getValue(path), MAX_XML)) }
                catch (e: IOException) { if (path in declared) throw e else continue }
            if (text.isNullOrBlank()) {
                if (path in declared) throw IOException("Un documento DTBook declarado está vacío o no es válido.")
                continue
            }
            if (out.length + text.length + 2 > MAX_TEXT) throw IOException("Texto DAISY demasiado grande.")
            if (out.isNotEmpty()) out.append("\n\n")
            out.append(text)
        }
        return out.toString().takeIf { it.isNotBlank() }
    }
}
