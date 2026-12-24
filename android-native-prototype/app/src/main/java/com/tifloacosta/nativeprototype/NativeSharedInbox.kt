package com.tifloacosta.nativeprototype

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URI
import java.util.Locale
import java.util.UUID

/** Incoming data is independent of Android's temporary URI permission and library indexes. */
internal data class NativeSharedItem(val id: String, val name: String, val mime: String,
    val kind: String, val created: Long, val file: File, val preview: String = "") {
    val extension get() = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val audio get() = mime.startsWith("audio/") || extension in NativeReaderFormats.AUDIO_EXTENSIONS ||
        extension in setOf("wma", "aiff", "amr", "mka")
    val readable get() = kind == "text" || extension in NativeReaderFormats.supported
    val autoReader get() = kind == "file" && readable && !audio
}

internal object NativeInboxRules {
    const val MAX_ITEMS = 40
    const val MAX_TEXT_BYTES = 1024 * 1024
    const val MAX_FILE_BYTES = 4L * 1024 * 1024 * 1024
    fun safeName(value: String): String {
        var clean = value.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").takeLast(150).trim('.', ' ')
        while (clean.toByteArray(Charsets.UTF_8).size > 180) clean = clean.drop(1)
        return clean.trim('.', ' ').ifBlank { "shared-file" }
    }
    fun validId(value: String): Boolean = runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)
    fun isWebLink(value: String): Boolean = runCatching {
        require(value.length <= 8192)
        val uri = URI(value)
        uri.scheme?.lowercase(Locale.ROOT) in setOf("http", "https") &&
            !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)
}

internal class NativeSharedInbox(context: Context) {
    private val app = context.applicationContext
    private val root = File(app.filesDir, "shared-inbox-v1")
    private val resolver = app.contentResolver

    private fun read(dir: File): NativeSharedItem {
        require(NativeInboxRules.validId(dir.name))
        val meta = JSONObject(File(dir, "manifest.json").readText(Charsets.UTF_8))
        val name = meta.getString("name")
        require(name == NativeInboxRules.safeName(name))
        val kind = meta.getString("kind")
        require(kind in setOf("file", "text", "link"))
        val file = File(File(dir, "payload"), name)
        require(file.isFile && file.length() == meta.getLong("size"))
        val preview = if (kind == "file") "" else file.bufferedReader(Charsets.UTF_8).use { reader ->
            val chars = CharArray(160)
            val length = reader.read(chars)
            if (length > 0) String(chars, 0, length).replace(Regex("\\s+"), " ").trim() else ""
        }
        return NativeSharedItem(dir.name, name, meta.getString("mime"), kind, meta.getLong("created"), file, preview)
    }

    /** Corrupt committed manifests are not deleted or silently treated as an empty inbox. */
    fun list(): List<NativeSharedItem> = (root.listFiles() ?: emptyArray())
        .filter { it.isDirectory && NativeInboxRules.validId(it.name) }
        .map { read(it) }.sortedBy { it.created }

    fun clearIncomplete() {
        root.listFiles()?.filter { it.name.startsWith(".part-") &&
            NativeInboxRules.validId(it.name.removePrefix(".part-")) }?.forEach { it.deleteRecursively() }
    }

    private fun publish(name: String, mime: String, kind: String, input: InputStream,
        limit: Long): NativeSharedItem {
        val id = UUID.randomUUID().toString()
        val stage = File(root, ".part-$id")
        val dir = File(root, id)
        val payload = File(stage, "payload")
        check(payload.mkdirs())
        try {
            val file = File(payload, name)
            var size = 0L
            FileOutputStream(file).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException()
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    size += count
                    check(size <= limit && payload.usableSpace >= count + 64L * 1024 * 1024)
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
            check(size > 0)
            val manifest = JSONObject().put("name", name).put("mime", mime)
                .put("kind", kind).put("size", size).put("created", System.currentTimeMillis())
            FileOutputStream(File(stage, "manifest.json")).use {
                it.write(manifest.toString().toByteArray(Charsets.UTF_8))
                it.fd.sync()
            }
            check(stage.renameTo(dir))
            return read(dir)
        } finally { if (stage.exists()) stage.deleteRecursively() }
    }

    fun capture(uri: Uri, fallbackMime: String?): NativeSharedItem {
        // Never allow an exported receiving Activity to read arbitrary private file paths
        // or act as a confused deputy for this application's non-exported providers.
        require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
        val authority = requireNotNull(uri.authority).substringAfterLast('@')
        require(authority != app.packageName + ".readerprovider")
        val provider = app.packageManager.resolveContentProvider(authority, 0)
        require(provider?.applicationInfo?.uid != android.os.Process.myUid())
        require(app.checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
            Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED)
        val mime = resolver.getType(uri)?.take(120) ?: fallbackMime?.take(120) ?: "application/octet-stream"
        var name = NativeInboxRules.safeName(resolver.query(uri,
            arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "shared-file")
        if ('.' !in name) {
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            if (!ext.isNullOrBlank() && ext.matches(Regex("[a-zA-Z0-9]{1,10}"))) name += "." + ext
        }
        return resolver.openInputStream(uri)?.use { publish(NativeInboxRules.safeName(name), mime, "file", it, NativeInboxRules.MAX_FILE_BYTES) }
            ?: error("No stream")
    }

    fun captureText(text: String): NativeSharedItem {
        val kind = if (NativeInboxRules.isWebLink(text.trim())) "link" else "text"
        val bytes = (if (kind == "link") text.trim() else text).toByteArray(Charsets.UTF_8)
        require(bytes.size <= NativeInboxRules.MAX_TEXT_BYTES)
        val name = if (kind == "link") "shared-link.txt"
            else NativeInboxRules.safeName(text.trim().take(50)) + ".txt"
        return publish(NativeInboxRules.safeName(name),
            "text/plain", kind, bytes.inputStream(), NativeInboxRules.MAX_TEXT_BYTES.toLong())
    }

    fun uri(item: NativeSharedItem): Uri = FileProvider.getUriForFile(app,
        app.packageName + ".readerprovider", item.file)

    fun remove(item: NativeSharedItem) {
        require(NativeInboxRules.validId(item.id))
        val dir = File(root, item.id)
        if (!dir.exists()) return
        // Rename before cleanup: a crash cannot leave a half-deleted committed record.
        val gone = File(root, ".part-" + item.id)
        check(!gone.exists() && dir.renameTo(gone))
        gone.deleteRecursively()
    }

    fun importReader(item: NativeSharedItem): String {
        val book = NativeReaderStore(app).importShared(uri(item), item.id)
        remove(item) // only after the reader index is committed
        return book.id
    }

    suspend fun importMusic(item: NativeSharedItem) {
        val dir = File(app.filesDir, "music-imports/" + item.id)
        val name = item.name.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").takeLast(180).trim('.', ' ').ifBlank { "audio" }
        val targetUri = Uri.fromFile(File(dir, name)).toString()
        NativeMusicStore(app).use { store ->
            if (!store.containsUri(targetUri)) {
                if (dir.exists()) check(dir.deleteRecursively()) // reserved UUID, not indexed
                val track = NativeMusicImporter(app).importShared(uri(item), item.id)
                check(track.uri == targetUri)
                check(store.insert(track) || store.containsUri(targetUri))
            }
        }
        remove(item) // only after SQLite confirms the copied file is indexed
    }
}

/** Capture work is serialized and survives Activity recreation within the same process. */
internal object NativeIncomingShares {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val captureLock = Mutex()
    val operations = Mutex()
    var request by mutableStateOf<String?>(null)
        private set
    var capturing by mutableStateOf(0)
        private set
    var failures by mutableStateOf(0)
        private set
    private val auto = linkedSetOf<String>()

    fun takeAutoIds(): Set<String> = auto.toSet().also { auto.clear() }
    fun clearFailures() { failures = 0 }

    @Suppress("DEPRECATION")
    fun accept(context: Context, incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_SEND && incoming?.action != Intent.ACTION_SEND_MULTIPLE) return
        val intent = incoming ?: return
        val app = context.applicationContext
        val collected = linkedSetOf<Uri>()
        var bad = 0
        fun add(uri: Uri?) {
            if (uri == null || uri in collected) return
            if (collected.size < NativeInboxRules.MAX_ITEMS) collected.add(uri) else bad++
        }
        val texts = linkedSetOf<String>()
        fun addText(text: CharSequence?) {
            if (text == null || text.isBlank()) return
            if (text.length > NativeInboxRules.MAX_TEXT_BYTES) { bad++; return }
            if (texts.size >= NativeInboxRules.MAX_ITEMS) { bad++; return }
            texts.add(text.toString())
        }
        try {
            intent.clipData?.let { clip ->
                if (clip.itemCount > NativeInboxRules.MAX_ITEMS) bad += clip.itemCount - NativeInboxRules.MAX_ITEMS
                for (i in 0 until clip.itemCount.coerceAtMost(NativeInboxRules.MAX_ITEMS)) {
                    val entry = clip.getItemAt(i)
                    add(entry.uri); if (entry.uri == null) addText(entry.text)
                }
            }
            if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
                val streams = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                if (streams.size > NativeInboxRules.MAX_ITEMS) bad += streams.size - NativeInboxRules.MAX_ITEMS
                streams.take(NativeInboxRules.MAX_ITEMS).forEach { add(it) }
            } else add(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            add(intent.data)
            addText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT))
        } catch (_: Exception) { bad++ }
        if (collected.isEmpty() && texts.isEmpty()) bad++
        val mime = intent.type
        capturing++
        request = UUID.randomUUID().toString()
        scope.launch {
            try {
                val result = captureLock.withLock {
                    withContext(Dispatchers.IO) {
                        val inbox = NativeSharedInbox(app)
                        val accepted = mutableListOf<NativeSharedItem>()
                        var rejected = bad
                        // Only capture staging dirs (not import/delete staging) under the shared lock.
                        operations.withLock {
                            inbox.clearIncomplete()
                            for (uri in collected) try { accepted.add(inbox.capture(uri, mime)) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { rejected++ }
                            for (value in texts) try { accepted.add(inbox.captureText(value)) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { rejected++ }
                        }
                        accepted to rejected
                    }
                }
                auto.addAll(result.first.filter { it.autoReader }.map { it.id })
                failures += result.second
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failures++ }
            finally {
                capturing--
                request = UUID.randomUUID().toString()
            }
        }
    }
}
