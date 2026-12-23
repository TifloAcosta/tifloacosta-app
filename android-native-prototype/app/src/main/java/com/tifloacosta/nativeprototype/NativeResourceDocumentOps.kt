package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shared original-document actions for Recursos and Novedades. */
internal object NativeResourceDocumentOps {
    private val lock = Any()

    /** Returns true only if the byte-identical HTML document was already in TifloLector. */
    suspend fun saveReader(context: Context, cache: NativeOfflineResources, entry: CatalogItem): Boolean {
        val bytes = cache.documentBytes(entry.readerUrl)
        return withContext(Dispatchers.IO) {
            synchronized(lock) {
                val store = NativeReaderStore(context.applicationContext)
                val exists = store.list().any { book ->
                    book.format == "html" && store.originalFile(book)?.let { file ->
                        file.length() == bytes.size.toLong() && file.readBytes().contentEquals(bytes)
                    } == true
                }
                if (!exists) store.importBytes(entry.title,"html",bytes)
                exists
            }
        }
    }

    suspend fun writeOriginal(context: Context, uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
        require(NativeOfflineResources.validHtml(bytes))
        val stream = context.contentResolver.openOutputStream(uri,"w") ?: error("No output stream")
        stream.use { it.write(bytes) }
    }
}
