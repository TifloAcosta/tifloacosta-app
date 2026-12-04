package com.tifloacosta.nativeprototype

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class NativeMusicImportResult(
    val imported: Int, val existing: Int, val failed: Int
)

internal class NativeMusicBatchImport(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val importer = NativeMusicImporter(app)

    suspend fun folderDocuments(tree: Uri): List<Uri> = withContext(Dispatchers.IO) {
        require(DocumentsContract.isTreeUri(tree))
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val pending = ArrayDeque<String>()
        val visited = mutableSetOf<String>()
        val files = linkedSetOf<Uri>()
        pending.add(DocumentsContract.getTreeDocumentId(tree))
        while (pending.isNotEmpty()) {
            ensureActive()
            val parent = pending.removeFirst()
            if (!visited.add(parent)) continue
            check(visited.size <= 10000) { "Folder limit exceeded" }
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            resolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    ensureActive()
                    val id = cursor.getString(0)
                    val mime = cursor.getString(1).orEmpty()
                    val name = cursor.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) pending.add(id)
                    else if (mime.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in
                        setOf("mp3","m4a","aac","wav","flac","ogg","opus","aiff","wma","amr","mka")) {
                        files.add(DocumentsContract.buildDocumentUriUsingTree(tree, id))
                        check(files.size <= 20000) { "Music file limit exceeded" }
                    }
                }
            } ?: error("Unable to read folder")
        }
        files.toList()
    }

    /** Per-file commits retain successful imports if later items fail or the user cancels. */
    suspend fun importDocuments(uris: List<Uri>, tree: Uri? = null,
        progress: suspend (Int, Int) -> Unit = { _, _ -> }): NativeMusicImportResult =
        withContext(Dispatchers.IO) {
            val unique = uris.distinct()
            var imported = 0
            var existing = 0
            var failed = 0
            NativeMusicStore(app).use { store ->
                val known = store.tracks().map { it.uri }.toMutableSet()
                for ((index, uri) in unique.withIndex()) {
                    ensureActive()
                    try {
                        if (uri.toString() in known) existing++
                        else if (store.insert(importer.inspect(uri, tree))) {
                            imported++
                            known.add(uri.toString())
                        } else existing++
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed++
                    }
                    progress(index + 1, unique.size)
                }
            }
            NativeMusicImportResult(imported, existing, failed)
        }
}
