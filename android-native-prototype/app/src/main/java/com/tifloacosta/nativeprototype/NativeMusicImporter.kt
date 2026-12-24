package com.tifloacosta.nativeprototype

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.Locale
import java.io.File
import java.util.UUID

internal class NativeMusicImporter(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    /** Copy temporary shared audio into private storage; never mutate the sender's file. */
    suspend fun importShared(uri: Uri, id: String = UUID.randomUUID().toString()): NativeMusicTrack = withContext(Dispatchers.IO) {
        require(UUID.fromString(id).toString() == id)
        require(uri.scheme == "content")
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "audio"
        val safeName = name.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").takeLast(180).trim('.',' ').ifBlank { "audio" }
        val dir = File(app.filesDir, "music-imports/" + id)
        check(dir.mkdirs())
        val target = File(dir, safeName)
        try {
            resolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        check(target.parentFile!!.usableSpace >= n.toLong()) { "Insufficient storage for audio" }
                        output.write(buffer, 0, n)
                    }
                }
            } ?: error("Unable to read shared audio")
            inspect(Uri.fromFile(target), owned = true)
        } catch (e: Throwable) {
            dir.deleteRecursively()
            throw e
        }
    }

    /** For SAF documents selected with ACTION_OPEN_DOCUMENT. No write permission is requested. */
    suspend fun inspect(uri: Uri, tree: Uri? = null, owned: Boolean = false): NativeMusicTrack = withContext(Dispatchers.IO) {
        require(uri.scheme == "content" || (owned && uri.scheme == "file")) { "Expected a content document" }
        val name = if (owned) File(requireNotNull(uri.path)).name else resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?.takeIf { it.isNotBlank() } ?: "audio"
        val type = if (owned) "" else resolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(type.startsWith("audio/") || extension in setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "aiff", "wma", "amr", "mka")) {
            "Unsupported audio document"
        }
        val digest = MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                ensureActive()
                val count = stream.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        } ?: error("Unable to read audio document")
        ensureActive()
        val metadata = MediaMetadataRetriever()
        val track = try {
            metadata.setDataSource(app, uri)
            fun field(key: Int) = metadata.extractMetadata(key).orEmpty().trim()
            NativeMusicTrack(
                uri = uri.toString(), fileName = name,
                title = field(MediaMetadataRetriever.METADATA_KEY_TITLE).ifBlank { name },
                artist = field(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = field(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                durationMs = field(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull()?.coerceAtLeast(0) ?: 0,
                sha256 = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            )
        } finally {
            runCatching { metadata.release() }
        }
        ensureActive()
        // Fail rather than save an entry that will become inaccessible after process death.
        if (owned) Unit
        else if (tree == null) resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        else require(resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }) { "Missing folder permission" }
        track
    }
}
