package com.tifloacosta.nativeprototype

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Private, byte-preserving HTML cache; never replaces a good copy with a failed download. */
internal class NativeOfflineResources(context: Context) {
    private val directory = File(context.filesDir, "offline-resources")
    companion object {
        const val MAX_BYTES = 16 * 1024 * 1024
        fun acceptedUrl(value: String): Boolean = runCatching {
            val uri = URI(value)
            uri.scheme == "https" && uri.host.equals("tifloacosta.com", ignoreCase = true) &&
                uri.userInfo == null && (uri.port == -1 || uri.port == 443) &&
                uri.path.startsWith("/docs/") && uri.path.endsWith(".html", ignoreCase = true) &&
                uri.normalize().path == uri.path
        }.getOrDefault(false)
        fun shareFilename(url: String): String {
            require(acceptedUrl(url))
            val original = URI(url).path.substringAfterLast('/')
            val cleaned = original.map { if (it.isISOControl() || it in "/\\:*?\"<>|") '-' else it }.joinToString("")
            return cleaned.takeIf { it.isNotBlank() && it.endsWith(".html", ignoreCase = true) && it.toByteArray(Charsets.UTF_8).size <= 240 }
                ?: "Recurso.html"
        }
        fun cacheKey(url: String): String = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
        fun validHtml(bytes: ByteArray): Boolean {
            if (bytes.isEmpty() || bytes.size > MAX_BYTES) return false
            val html = bytes.toString(Charsets.UTF_8)
            return Regex("<html(?:\\s|>)", RegexOption.IGNORE_CASE).containsMatchIn(html) &&
                Regex("</html\\s*>", RegexOption.IGNORE_CASE).containsMatchIn(html)
        }
    }

    private fun file(url: String) = File(directory, cacheKey(url) + ".html")

    suspend fun savedUrls(urls: List<String>): Set<String> = withContext(Dispatchers.IO) {
        urls.filter { acceptedUrl(it) }.distinct().filter {
            val target = file(it)
            target.isFile || File(target.path + ".bak").isFile
        }.toSet()
    }

    suspend fun remove(url: String) = withContext(Dispatchers.IO) {
        require(acceptedUrl(url))
        synchronized(writeLock) {
            val target = file(url)
            AtomicFile(target).delete()
            if (target.exists() || File(target.path + ".bak").exists() ||
                File(target.path + ".new").exists()) throw IOException("Cannot remove offline copy")
        }
    }

    suspend fun read(url: String): String? = readBytes(url)?.toString(Charsets.UTF_8)

    private suspend fun readBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!acceptedUrl(url)) return@withContext null
        val target = file(url)
        if (!target.exists() && !File(target.path + ".bak").exists()) return@withContext null
        synchronized(writeLock) { AtomicFile(target).openRead().use { input ->
            val bytes = NativeReaderFormats.readBounded(input, MAX_BYTES)
            if (!validHtml(bytes)) throw IOException("Invalid cached HTML")
            bytes
        } }
    }

    suspend fun documentBytes(url: String): ByteArray = readBytes(url) ?: downloadBytes(url)

    private suspend fun downloadBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        require(acceptedUrl(url))
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        val bytes = try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.setRequestProperty("Accept", "text/html")
            if (connection.responseCode != 200 ||
                !connection.contentType.orEmpty().substringBefore(';').trim().equals("text/html", true))
                throw IOException("Resource unavailable")
            connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16384)
                while (true) {
                    coroutineContext.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > MAX_BYTES) throw IOException("Resource too large")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally { connection.disconnect() }
        if (!validHtml(bytes)) throw IOException("Invalid HTML")
        bytes
    }

    suspend fun save(url: String) = withContext(Dispatchers.IO) {
        val bytes = downloadBytes(url)
        coroutineContext.ensureActive()
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) throw IOException("Cannot create resource cache")
        synchronized(writeLock) {
            val atomic = AtomicFile(file(url))
            val output = atomic.startWrite()
            try { output.write(bytes); atomic.finishWrite(output) }
            catch (error: Exception) { atomic.failWrite(output); throw error }
        }
        Unit
    }

    private object Lock
    private val writeLock = Lock
}
