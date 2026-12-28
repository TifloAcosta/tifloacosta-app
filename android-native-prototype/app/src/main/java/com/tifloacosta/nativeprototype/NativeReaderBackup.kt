package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Explicit, user-owned portable safety copy for debug-signature changes.
 * No cloud account, broad storage permission or hidden automatic upload.
 */
object NativeReaderBackup {
    const val ARCHIVE_NAME = "Copia TifloLector.zip"
    private const val SIGNATURE = "TIFLOLECTOR-PORTABLE-BACKUP-V1"
    private val uuid = Regex("[a-f0-9-]{36}")
    private val source = Regex("[a-f0-9-]{36}\\.source\\.[a-z0-9]{2,8}")
    private val track = Regex("[a-f0-9-]{36}\\.\\d{3,}\\.[A-Za-z0-9]{2,5}")
    private val ocrRoot = Regex("[a-f0-9-]{36}\\.ocr-(pdf|images)")
    private val ocrPart = Regex("(total|source)\\.txt|page-\\d{5}\\.txt")

    /** Paths are relative to the private library root, never absolute. */
    fun safeDataPath(relative: String): Boolean {
        val path = relative.replace('\\', '/')
        if (path != relative || path.startsWith('/') || path.contains("//")) return false
        val pieces = path.split('/')
        if (pieces.any { it == "." || it == ".." || it.isEmpty() }) return false
        if (pieces.size == 1) {
            val id = path.substringBefore('.')
            val extension = path.substringAfterLast('.', "").lowercase()
            return uuid.matches(id) && (path == "$id.txt" ||
                (source.matches(path) &&
                    (extension in NativeReaderFormats.supported || extension == "bin")) ||
                (track.matches(path) && extension in NativeReaderFormats.AUDIO_EXTENSIONS))
        }
        if (pieces.size == 2) {
            val parent = pieces[0]
            return ocrRoot.matches(parent) && ocrPart.matches(pieces[1])
        }
        return false
    }

    private fun bookId(relative: String): String = relative.substringBefore('.')

    // Private journal of destinations proven absent before the interrupted restore.
    // Never use a path supplied directly by an imported archive for recovery.
    private const val RESTORE_JOURNAL = "restore-in-progress.json"

    internal fun uncommittedRestorePaths(paths: List<String>, indexedIds: Set<String>): List<String> {
        if (paths.distinct().size != paths.size || paths.any { !safeDataPath(it) })
            throw IOException("El registro de restauración no es válido. No se borrarán archivos.")
        return paths.filter { bookId(it) !in indexedIds }
    }

    private fun recoverInterruptedRestore(library: File, indexedIds: Set<String>) {
        val journal = File(library, RESTORE_JOURNAL)
        val raw = NativeReaderPersistence.read(journal) ?: return
        val entries = JSONArray(raw)
        val paths = (0 until entries.length()).map { i ->
            entries.get(i) as? String ?: throw IOException("Registro de restauración no válido.")
        }
        val candidates = uncommittedRestorePaths(paths, indexedIds).map { relative ->
            val dest = File(library, relative)
            // Reject symlinks or path aliases; never touch files outside this library.
            if (dest.canonicalFile != File(library.canonicalFile, relative))
                throw IOException("Ruta de recuperación no válida.")
            if (dest.exists() && !dest.isFile)
                throw IOException("No se puede recuperar un archivo de la biblioteca.")
            dest
        }
        for (dest in candidates) {
            if (dest.exists() && !dest.delete())
                throw IOException("No se pudo completar la recuperación de la copia.")
        }
        android.util.AtomicFile(journal).delete()
    }

    fun export(context: Context, uri: Uri, onProgress: (Int, Int) -> Unit,
        keepWorking: () -> Boolean = { true }) {
        val directory = File(context.filesDir, "tiflolector-native")
        val store = NativeReaderStore(context.applicationContext)
        val jsonNames = listOf("index.json", "folders.json", "reading-queue.json")
        // Capture the index, metadata and file inventory under the same library lock.
        // Do not hold it while writing to a potentially slow document provider.
        data class SnapshotFile(val name: String, val file: File, val size: Long, val modified: Long)
        fun inventory(allowed: Set<String>) = directory.walkTopDown().filter { it.isFile }
            .mapNotNull { file ->
                val relative = file.relativeTo(directory).invariantSeparatorsPath
                relative.takeIf { safeDataPath(it) && bookId(it) in allowed }
                    ?.let { SnapshotFile(it, file, file.length(), file.lastModified()) }
            }.sortedBy { it.name }.toList()
        fun metadataFor(allowed: Set<String>) = jsonNames.map { name ->
            name to (NativeReaderPersistence.read(File(directory, name)) ?: "[]")
        } + ("preferences.json" to exportPreferences(context, allowed))
        val (allowed, entries, metadata) = synchronized(NativeReaderPersistence.lock) {
            val ids = store.list().map { it.id }.toSet()
            Triple(ids, inventory(ids), metadataFor(ids))
        }
        if (!keepWorking()) throw InterruptedException("Copia cancelada.")
        val dest = context.contentResolver.openOutputStream(uri, "w")
            ?: throw IOException("No se concedió permiso para guardar la copia.")
        dest.use { output ->
            ZipOutputStream(output.buffered()).use { zip ->
                fun write(name: String, body: ByteArray) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(body)
                    zip.closeEntry()
                }
                metadata.forEach { (name, content) ->
                    if (!keepWorking()) throw InterruptedException("Copia cancelada.")
                    write(name, content.toByteArray(Charsets.UTF_8))
                }
                entries.forEachIndexed { i, (name, file) ->
                    if (!keepWorking()) throw InterruptedException("Copia cancelada.")
                    zip.putNextEntry(ZipEntry("data/$name"))
                    file.inputStream().buffered().use { input ->
                        val bytes = ByteArray(32768)
                        while (true) {
                            if (!keepWorking()) throw InterruptedException("Copia cancelada.")
                            val n = input.read(bytes)
                            if (n < 0) break
                            zip.write(bytes, 0, n)
                        }
                    }
                    zip.closeEntry()
                    if (i % 10 == 0 || i + 1 == entries.size)
                        onProgress(i + 1, entries.size)
                }
                // Refuse to certify a snapshot if the library changed during export.
                synchronized(NativeReaderPersistence.lock) {
                    if (!keepWorking()) throw InterruptedException("Copia cancelada.")
                    val current = store.list().map { it.id }.toSet()
                    if (current != allowed || inventory(current) != entries ||
                        metadataFor(current) != metadata)
                        throw IOException("La biblioteca cambió durante la copia. Vuelve a intentarlo.")
                    // A cancelled or failed export must never contain a valid manifest.
                    // Older backups with the manifest first remain readable.
                    write("manifest.txt", SIGNATURE.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    /** Explicit allowlist, shared by export and restore. Unknown keys and
     * malformed values never reach live preferences. No validation flags,
     * tokens, queue journals or credential stores are portable. */
    internal fun portablePreference(key: String, value: Any?, bookIds: Set<String>): Boolean {
        fun integer(range: IntRange) = value is Int && value in range
        fun rate(range: ClosedFloatingPointRange<Float>) = value is Float && value.isFinite() && value in range
        fun voice() = value is String && value.length <= 256 &&
            value.none { it.isISOControl() } && !value.contains("://")
        fun language() = value is String && NativeReaderTranslation.languages.any { it.tag == value }
        fun layout() = value is String && value.length <= 256 &&
            (value.isEmpty() || value.split(',').let { ids ->
                ids.distinct().size == ids.size && ids.all { it in nativeReaderLayoutDefaults }
            })
        if (key.startsWith("voice.profile.")) return NativeReaderVoiceProfiles.portable(key, value)
        return when (key) {
            "layout.order", "layout.hidden" -> layout()
            "rate" -> rate(.6f..2f)
            "pitch" -> rate(.6f..1.6f)
            "pause.comma" -> integer(0..2000)
            "pause.period" -> integer(0..3000)
            "mode", "bold" -> integer(0..1)
            NativeReaderPresentation.PREFERENCE -> integer(0..2)
            NativeReaderPresentation.BRAILLE_FOCUS -> value is Boolean
            NativeReaderPresentation.BRAILLE_UNIT -> integer(0..9)
            "unit" -> integer(0..9)
            "spacing", "talkback-library-details" -> integer(0..2)
            "font" -> integer(0..13)
            "pause.bookmark" -> value is Boolean
            NativeReaderFeedback.SOUNDS, NativeReaderFeedback.SPOKEN, NativeReaderFeedback.HAPTICS -> value is Boolean
            "voice", "phonon.voice" -> voice()
            "gemini.voice" -> value is String && value in NativeGeminiSpeech.voices
            "phonon.language" -> value is String && value in setOf("en","es","fr","de","pt","it")
            else -> {
                val id = key.substringAfterLast('.')
                if (id !in bookIds || runCatching { UUID.fromString(id).toString() != id }.getOrDefault(true))
                    return false
                when (key.substringBeforeLast('.')) {
                    "font" -> integer(0..13)
                    "spacing" -> integer(0..2)
                    "bold" -> integer(0..1)
                    "unit" -> integer(0..9) // Existing IDs plus real pages and headings.
                    "audio.navigation" -> integer(0..3)
                    "audio.speed" -> integer(0..4)
                    "speed" -> rate(.6f..2f)
                    "voice" -> voice()
                    "engine" -> integer(0..2)
                    "autoplay" -> integer(-1..1)
                    "translate.source", "translate.target" -> language()
                    else -> false
                }
            }
        }
    }

    private fun exportPreferences(context: Context, bookIds: Set<String>): String {
        val prefs = context.getSharedPreferences("native-reader-preferences", 0)
        val layout = context.getSharedPreferences("native-reader-control-layout-v1", 0)
        val snapshot = mutableMapOf<String, Any?>()
        snapshot.putAll(prefs.all.filterKeys { !it.startsWith("layout.") })
        for (key in listOf("order", "hidden")) {
            if (layout.contains(key)) snapshot["layout.$key"] = layout.all[key]
        }
        val json = JSONObject()
        for ((key, value) in snapshot.toSortedMap()) {
            if (!portablePreference(key, value, bookIds)) continue
            val entry = JSONObject()
            when (value) {
                is String -> entry.put("kind", "string").put("value", value)
                is Int -> entry.put("kind", "int").put("value", value)
                is Float -> entry.put("kind", "float").put("value", value.toDouble())
                is Boolean -> entry.put("kind", "bool").put("value", value)
                else -> continue
            }
            json.put(key, entry)
        }
        return json.toString()
    }

    internal fun canRestorePhononVoice(voice: String, installed: Collection<String>, runtimeAvailable: Boolean): Boolean =
        voice.isEmpty() || (runtimeAvailable && voice in installed)

    /** Parse before committing any library files; preserve existing settings. */
    private fun restorePreferences(context: Context, values: JSONObject, bookIds: Set<String>): Int {
        val prefs = context.getSharedPreferences("native-reader-preferences", 0)
        val editor = prefs.edit()
        val layout = context.getSharedPreferences("native-reader-control-layout-v1", 0)
        val layoutEditor = layout.edit()
        var omitted = 0
        val keys = values.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val entry = values.optJSONObject(key)
            val raw = entry?.opt("value")
            val value: Any? = when (entry?.optString("kind")) {
                "string" -> raw as? String
                "int" -> raw as? Int
                "float" -> (raw as? Number)?.toFloat()
                "bool" -> raw as? Boolean
                else -> null
            }
            if (!portablePreference(key,value,bookIds)) { omitted++; continue }
            if (key == "layout.order" || key == "layout.hidden") {
                val localKey = key.removePrefix("layout.")
                if (!layout.contains(localKey) && value is String)
                    layoutEditor.putString(localKey, value)
                continue
            }
            if (prefs.contains(key)) continue
            // A named local voice must exist in the destination model. A backup
            // cannot install a model or enable an unavailable engine.
            if (key == "phonon.voice" && value is String && value.isNotEmpty() &&
                !canRestorePhononVoice(value, NativePhononModelStore.voices(context),
                    NativePhononReader.isAvailable(context))) {
                omitted++; continue
            }
            // Restore cannot authorize a remote engine or install a model.
            if (key.startsWith("engine.") && value is Int &&
                ((value == 1 && !NativeVoiceCredentials(context).geminiReady()) ||
                 (value == 2 && !NativePhononReader.isAvailable(context)))) {
                omitted++; continue
            }
            when (value) {
                is String -> editor.putString(key,value)
                is Int -> editor.putInt(key,value)
                is Float -> editor.putFloat(key,value)
                is Boolean -> editor.putBoolean(key,value)
            }
        }
        if (!editor.commit() || !layoutEditor.commit())
            throw IOException("No se pudieron guardar los ajustes restaurados.")
        return omitted
    }

    data class RestoreResult(val added: Int, val skipped: Int, val folders: Int, val omittedSettings: Int = 0)

    /**
     * Restore as an ADDITIVE merge. Existing books and their files are never
     * overwritten. Validate the entire ZIP and stage into cache first.
     */
    fun restore(context: Context, uri: Uri, onProgress: (Int, Int) -> Unit,
        keepWorking: () -> Boolean = { true }): RestoreResult {
        val library = File(context.filesDir, "tiflolector-native").apply { mkdirs() }
        val staging = File(context.cacheDir, "reader-backup-" + UUID.randomUUID()).apply {
            if (!mkdirs()) throw IOException("No se pudo preparar la restauración.")
        }
        val blobs = HashMap<String, File>()
        val headers = HashMap<String, String>()
        var count = 0
        try {
            (context.contentResolver.openInputStream(uri)
                ?: throw IOException("No se pudo abrir la copia.")).use { stream ->
                ZipInputStream(stream.buffered()).use { zip ->
                    while (true) {
                        if (!keepWorking()) throw InterruptedException("Restauración cancelada.")
                        val entry = zip.nextEntry ?: break
                        count++
                        val name = entry.name
                        if (entry.isDirectory || name.startsWith("/") ||
                            name.contains("\\") || name.split('/').any { it == ".." || it == "." })
                            throw IOException("La copia incluye una ruta peligrosa.")
                        if (name in listOf("manifest.txt", "index.json",
                                "folders.json", "reading-queue.json", "preferences.json")) {
                            if (name in headers) throw IOException("La copia tiene metadatos duplicados.")
                            val bytes = NativeReaderFormats.readBounded(zip, 64 * 1024 * 1024)
                            headers[name] = bytes.toString(Charsets.UTF_8)
                        } else if (name.startsWith("data/")) {
                            val path = name.removePrefix("data/")
                            if (!safeDataPath(path) || path in blobs)
                                throw IOException("La copia contiene un archivo no permitido.")
                            val target = File(staging, path)
                            target.parentFile?.mkdirs()
                            target.outputStream().buffered().use { output ->
                                NativeReaderArchives.copyToDisk(zip, output, target, entry.size, keepWorking)
                            }
                            blobs[path] = target
                        } else throw IOException("Contenido desconocido en la copia.")
                        zip.closeEntry()
                        if (count % 10 == 0) onProgress(count, -1)
                    }
                }
            }
            if (headers["manifest.txt"] != SIGNATURE)
                throw IOException("El archivo no es una copia TifloLector compatible.")
            val incoming = JSONArray(headers["index.json"]
                ?: throw IOException("Falta el índice de libros en la copia."))
            val candidates = mutableListOf<JSONObject>()
            val seen = HashSet<String>()
            for (i in 0 until incoming.length()) {
                val obj = incoming.optJSONObject(i)
                    ?: throw IOException("Entrada de libro no válida en la copia.")
                val id = obj.optString("id")
                if (!uuid.matches(id) || !seen.add(id) || !blobs.containsKey("$id.txt"))
                    throw IOException("El índice de la copia contiene libros inválidos o incompletos.")
                val tracks = obj.optJSONArray("tracks") ?: JSONArray()
                for (n in 0 until tracks.length()) {
                    val name = tracks.optString(n)
                    if (!track.matches(name) || bookId(name) != id || !blobs.containsKey(name))
                        throw IOException("Faltan archivos de audio de un libro en esta copia.")
                }
                candidates.add(obj)
            }
            val incomingFolders = JSONArray(headers["folders.json"] ?: "[]")
            val incomingQueue = JSONArray(headers["reading-queue.json"] ?: "[]")
            val incomingPreferences = JSONObject(headers["preferences.json"] ?: "{}")
            return synchronized(NativeReaderPersistence.lock) {
                val store = NativeReaderStore(context.applicationContext)
                val existing = store.list().map { it.id }.toSet()
                recoverInterruptedRestore(library, existing)
                val toAdd = candidates.filterNot { it.optString("id") in existing }
                val selected = toAdd.map { it.optString("id") }.toSet()
                val destinations = blobs.keys.filter { bookId(it) in selected }.sorted()
                // Validate every destination before recording ownership or moving files.
                for (name in destinations) {
                    val dest = File(library, name)
                    if (dest.exists() || dest.canonicalFile != File(library.canonicalFile, name))
                        throw IOException("Ya existe un archivo con ese identificador o ruta no válida.")
                }
                val journal = File(library, RESTORE_JOURNAL)
                // Check existing metadata before changing any book files.
                val indexFile = File(library, "index.json")
                val current = JSONArray(NativeReaderPersistence.read(indexFile) ?: "[]")
                val folderFile = File(library, "folders.json")
                val originalFolders = JSONArray(NativeReaderPersistence.read(folderFile) ?: "[]")
                val queueFile = File(library, "reading-queue.json")
                val originalQueue = JSONArray(NativeReaderPersistence.read(queueFile) ?: "[]")
                if (!keepWorking()) throw InterruptedException("Restauración cancelada.")
                NativeReaderPersistence.write(journal, JSONArray(destinations).toString())
                try {
                    for (name in destinations) {
                        val staged = blobs.getValue(name)
                        if (!keepWorking()) throw InterruptedException("Restauración cancelada.")
                        val dest = File(library, name)
                        if (dest.exists()) throw IOException("Ya existe un archivo con ese identificador.")
                        dest.parentFile?.mkdirs()
                        if (!staged.renameTo(dest)) {
                            staged.inputStream().use { input ->
                                dest.outputStream().buffered().use { output ->
                                    NativeReaderArchives.copyToDisk(input, output, dest, staged.length(), keepWorking)
                                }
                            }
                            staged.delete()
                        }
                    }
                    if (!keepWorking()) throw InterruptedException("Restauración cancelada.")
                    for (entry in toAdd) current.put(entry)
                    NativeReaderPersistence.write(indexFile, current.toString())
                    val mergedFolders = mutableListOf<String>()
                    for (array in listOf(originalFolders, incomingFolders)) {
                        for (i in 0 until array.length()) {
                            val value = array.optString(i)
                            if (value.isNotBlank() && value.length <= 70 &&
                                mergedFolders.none { it.equals(value, ignoreCase = true) })
                                mergedFolders.add(value)
                        }
                    }
                    NativeReaderPersistence.write(folderFile, JSONArray(mergedFolders).toString())
                    val mergedQueue = mutableListOf<String>()
                    for (array in listOf(originalQueue, incomingQueue)) {
                        for (i in 0 until array.length()) {
                            val id = array.optString(i)
                            if (uuid.matches(id) && (id in existing || id in selected) &&
                                id !in mergedQueue) mergedQueue.add(id)
                        }
                    }
                    NativeReaderPersistence.write(queueFile, JSONArray(mergedQueue).toString())
                    val omitted = restorePreferences(context, incomingPreferences, existing + selected)
                    android.util.AtomicFile(journal).delete()
                    RestoreResult(toAdd.size, candidates.size - toAdd.size, mergedFolders.size, omitted)
                } catch (e: Exception) {
                    // Consult the durable index, not an in-memory commit flag.
                    // If the index was committed, retain every registered book.
                    // A retry can still merge folders, queue and missing settings.
                    try {
                        recoverInterruptedRestore(library, store.list().map { it.id }.toSet())
                    } catch (recovery: Exception) {
                        e.addSuppressed(recovery)
                    }
                    throw e
                }
            }
        } finally { staging.deleteRecursively() }
    }
}
