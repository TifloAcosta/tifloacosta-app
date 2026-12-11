package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File

internal object NativeMusicOwnedFiles {
    fun file(context: Context, track: NativeMusicTrack): File? {
        val uri = Uri.parse(track.uri)
        if (uri.scheme != "file") return null
        val root = File(context.filesDir, "music-imports").canonicalFile
        val path = uri.path ?: return null
        val file = File(path).canonicalFile
        return file.takeIf { it.parentFile?.parentFile == root && it.isFile }
    }

    data class Removal(val removed: Int, val bytes: Long, val skipped: Int, val failed: Int)

    /** Explicitly delete only a private imported copy with no other catalogue reference. */
    @Synchronized
    fun removeSelected(context: Context, ids: Set<String>): Removal {
        var removed=0
        var bytes=0L
        var skipped=0
        var failed=0
        NativeMusicStore(context).use { store ->
            for(id in ids) {
                if(NativeStreamPlaybackService.state.value.musicId.isNotBlank()) { skipped++; continue }
                val track=store.tracksByIds(listOf(id))[id]
                val owned=track?.let { file(context,it) }
                if(track==null || owned==null || Uri.parse(track.uri).path!=owned.absolutePath ||
                    store.tracks().any { other -> other.id!=id && file(context,other)==owned }) {
                    skipped++;continue
                }
                // Stage in the same private directory, then remove the reference.
                // A failed catalogue operation restores the original filename.
                val size=owned.length()
                val staged=File(owned.parentFile,".pending-delete-"+java.util.UUID.randomUUID())
                if(!owned.renameTo(staged)) { failed++;continue }
                val unreferenced=runCatching { store.remove(id) }.getOrDefault(false)
                if(!unreferenced) {
                    if(!staged.renameTo(owned)) throw java.io.IOException("Could not restore private copy")
                    failed++;continue
                }
                if(staged.delete()) { removed++;bytes+=size;owned.parentFile?.delete() }
                else { failed++ }
            }
        }
        return Removal(removed,bytes,skipped,failed)
    }

    fun validBaseName(name: String): Boolean =
        name.isNotBlank() && name == name.trim() && name != "." && name != ".." &&
            name.toByteArray(Charsets.UTF_8).size <= 180 &&
            name.none { it == '/' || it == '\\' || it.isISOControl() }

    /** Only app-owned copies; external documents remain read-only. */
    @Synchronized
    fun rename(context: Context, track: NativeMusicTrack, baseName: String,
        match: NativeMusicRecognitionResult.Match? = null) {
        require(validBaseName(baseName))
        val old = requireNotNull(file(context, track))
        val ext = old.extension
        val target = File(old.parentFile, if (ext.isBlank()) baseName else "$baseName.$ext")
        if (old == target) {
            if (match != null) NativeMusicStore(context).use { store ->
                check(store.relocate(track.id, track.uri, track.uri, track.fileName, match))
            }
            return
        }
        // A hard link reserves the new name atomically, without copying audio bytes.
        // Keep the old name until the catalogue update succeeds.
        val linked = try {
            Os.link(old.absolutePath, target.absolutePath)
            true
        } catch (e: ErrnoException) {
            if (e.errno != OsConstants.EOPNOTSUPP && e.errno != OsConstants.ENOSYS &&
                e.errno != OsConstants.EPERM && e.errno != OsConstants.EXDEV) throw e
            false
        }
        if (!linked) {
            check(old.length() <= old.parentFile!!.usableSpace) { "Insufficient storage for audio" }
            check(target.createNewFile())
        }
        try {
            if (!linked) old.inputStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        check(target.parentFile!!.usableSpace >= count.toLong()) { "Insufficient storage for audio" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            NativeMusicStore(context).use { store ->
                check(store.relocate(track.id, track.uri, Uri.fromFile(target).toString(), target.name, match))
            }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        // A failed cleanup leaves a harmless private copy; never delete the new catalogue target.
        old.delete()
    }
}
