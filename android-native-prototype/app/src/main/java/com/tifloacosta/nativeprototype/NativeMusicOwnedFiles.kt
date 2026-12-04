package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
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
        check(target.createNewFile())
        // Copy before changing the catalogue: a failed transaction leaves the original intact.
        try {
            old.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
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
