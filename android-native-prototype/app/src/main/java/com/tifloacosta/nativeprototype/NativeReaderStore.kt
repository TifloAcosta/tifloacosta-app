package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Html
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.Charset
import java.util.Locale
import java.util.UUID

data class ReaderBook(
    val id: String,
    val title: String,
    val length: Int,
    val offset: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val marks: List<Int> = emptyList(),
    val format: String = "txt",
    val favorite: Boolean = false,
    val folder: String = "",
    val tracks: List<String> = emptyList(),
    val trackIndex: Int = 0,
    val audioPositionMs: Int = 0,
    val audioSegments: List<ReaderAudioSegment> = emptyList(),
    val audioMarks: List<ReaderAudioMark> = emptyList(),
    val daisyNavigation: List<ReaderDaisyNavPoint> = emptyList(),
    val lastReadAt: Long = 0L,
    val lastOpenedAt: Long = 0L,
    val finished: Boolean = false,
    val pausedTextOffset: Int? = null,
    val pausedAudioMark: ReaderAudioMark? = null
)

internal data class ReaderBookmarkWrite(val book: ReaderBook?, val outcome: NativeReaderFeedback.Outcome)

data class ReadingUnit(val start: Int, val end: Int, val text: String)

/** Offset-based navigation, so a change of unit never loses the saved position. */
/**
 * Suppress isolated layout/file markers in narration while retaining the
 * original document on disk and preserving exact character offsets.
 * Never remove numbers alone, chapter titles or incidental mentions of HTML.
 */
internal object ReaderSpeechMarkers {
    private val fileLine = Regex(
        """(?i)^(?:[\w .-]+[/\\])*[\w .-]+\.(?:x?html?|htm)(?:#[\w.-]+)?$"""
    )
    private val pageLine = Regex(
        """(?i)^(?:html(?:/xhtml)?\s*[,.:;—-]?\s*)?(?:página|pág\.?|page|pg\.?)\s*[:.#-]?\s*\d+(?:\s*(?:de|of)\s*\d+)?$"""
    )
    fun isTechnicalLine(value: String): Boolean {
        val text = value.trim()
        return text.length in 1..160 && (fileLine.matches(text) || pageLine.matches(text))
    }

    fun forNarration(fragment: String): String = fragment.lineSequence()
        .filterNot(::isTechnicalLine).joinToString("\n").trim()
}

object ReaderUnits {
    fun percent(offset: Int, length: Int): Int =
        if (length <= 0) 0 else (offset.coerceIn(0, length).toLong() * 100 / length).toInt()

    fun indexForOffset(units: List<ReadingUnit>, offset: Int): Int {
        if (units.isEmpty()) return 0
        return units.indexOfFirst { it.end > offset }.takeIf { it >= 0 } ?: units.lastIndex
    }

    fun split(text: String, mode: Int): List<ReadingUnit> {
        if (text.isBlank()) return emptyList()
        // Skip standalone technical page markers without altering the stored
        // text or its absolute offsets (bookmarks and saved positions survive).
        val pieces = Regex("[^\\r\\n]+").findAll(text)
            .map { it.range.first to (it.range.last + 1) }
            .filter { (start, end) ->
                val line = text.substring(start, end)
                line.isNotBlank() && !ReaderSpeechMarkers.isTechnicalLine(line)
            }.toList()
        if (pieces.isEmpty()) return emptyList()
        val spans = when (mode) {
            2 -> { // Sentences within each paragraph.
                pieces.flatMap { (pStart, pEnd) ->
                    Regex("[^.!?]+[.!?]*").findAll(text.substring(pStart, pEnd))
                        .map { (pStart + it.range.first) to (pStart + it.range.last + 1) }
                        .filter { (start, end) -> text.substring(start, end).isNotBlank() }.toList()
                }
            }
            1 -> pieces // Paragraphs.
            else -> { // Groups of up to three paragraphs, bounded for TTS.
                val grouped = mutableListOf<Pair<Int, Int>>()
                var first = pieces.first().first
                var last = first
                var count = 0
                for ((start, end) in pieces) {
                    if (count >= 3 || (count > 0 && end - first > 1800)) {
                        grouped.add(first to last)
                        first = start
                        count = 0
                    }
                    last = end
                    count++
                }
                grouped.add(first to last)
                grouped
            }
        }
        // Android TTS has a maximum input length. Very long paragraphs are
        // broken at word boundaries without dropping text from the document.
        val result = mutableListOf<ReadingUnit>()
        for ((start, end) in spans) {
            var cursor = start
            while (cursor < end) {
                var stop = (cursor + 1500).coerceAtMost(end)
                if (stop < end) {
                    val space = text.lastIndexOf(' ', stop - 1)
                    if (space > cursor + 300) stop = space + 1
                }
                val fragment = text.substring(cursor, stop)
                val narrated = ReaderSpeechMarkers.forNarration(fragment)
                if (narrated.isNotBlank()) result.add(ReadingUnit(cursor, stop, narrated))
                cursor = stop
            }
        }
        return result
    }
}

/** Private files owned by this prototype; never reads the released Android app's library. */
class NativeReaderStore(private val context: Context) {
    private val folder = File(context.filesDir, "tiflolector-native").apply { mkdirs() }
    private val index = File(folder, "index.json")
    private val ids = Regex("[a-f0-9\\-]{36}")

    @Synchronized fun list(): List<ReaderBook> = synchronized(NativeReaderPersistence.lock) {
        val json = NativeReaderPersistence.read(index) ?: return@synchronized emptyList()
        val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id")
                if (!ids.matches(id)) throw IOException("Identificador de libro inválido en la biblioteca.")
                if (!File(folder, id + ".txt").isFile) throw IOException(
                    "Falta el texto de un libro. Conserva los originales; no se modificará el índice."
                )
                val marks = obj.optJSONArray("marks") ?: JSONArray()
                ReaderBook(
                    id = id,
                    title = obj.optString("title", "Documento"),
                    length = obj.optInt("length", 0),
                    offset = obj.optInt("offset", 0).coerceAtLeast(0),
                    createdAt = obj.optLong("createdAt", 0),
                    lastReadAt = obj.optLong("lastReadAt", 0).coerceAtLeast(0),
                    lastOpenedAt = obj.optLong("lastOpenedAt", 0).coerceAtLeast(0),
                    finished = obj.optBoolean("finished", false),
                    pausedTextOffset = obj.optInt("pausedTextOffset", -1).takeIf { it in 0..obj.optInt("length", 0).coerceAtLeast(0) },
                    pausedAudioMark = obj.optJSONObject("pausedAudioMark")?.let { mark ->
                        val segment=mark.optInt("segmentIndex",-1)
                        val position=mark.optInt("positionMs",-1)
                        if(segment>=0 && position>=0) ReaderAudioMark(segment,position) else null
                    },
                    marks = (0 until marks.length()).map { marks.optInt(it, 0).coerceAtLeast(0) },
                    format = obj.optString("format", "txt"),
                    favorite = obj.optBoolean("favorite", false),
                    folder = obj.optString("folder", ""),
                    trackIndex = obj.optInt("trackIndex", 0).coerceAtLeast(0),
                    audioPositionMs = obj.optInt("audioPositionMs", 0).coerceAtLeast(0),
                    audioSegments = obj.optJSONArray("audioSegments")?.let { entries ->
                        (0 until entries.length()).mapNotNull { j ->
                            entries.optJSONObject(j)?.let { part ->
                                ReaderAudioSegment(
                                    part.optInt("fileIndex", 0).coerceAtLeast(0),
                                    part.optInt("startMs", 0).coerceAtLeast(0),
                                    part.optInt("endMs", -1),
                                    part.optString("label", "").take(150),
                                    part.optString("textRef", "").take(260),
                                    part.optString("synchronizedText", "").take(200)
                                )
                            }
                        }
                    } ?: emptyList(),
                    daisyNavigation = obj.optJSONArray("daisyNavigation")?.let { points ->
                        (0 until points.length()).mapNotNull { j ->
                            points.optJSONObject(j)?.let { p ->
                                val kind = p.optString("kind", "")
                                if (kind !in NativeDaisyNavigation.kinds) null
                                else ReaderDaisyNavPoint(kind, p.optInt("level", 0).coerceIn(0, 6),
                                    p.optString("label", "").take(200),
                                    p.optInt("segmentIndex", 0).coerceAtLeast(0),
                                    p.optString("target", "").take(250))
                            }
                        }
                    } ?: emptyList(),
                    audioMarks = obj.optJSONArray("audioMarks")?.let { entries ->
                        (0 until entries.length()).mapNotNull { j ->
                            entries.optJSONObject(j)?.let { mark ->
                                ReaderAudioMark(mark.optInt("segmentIndex", 0).coerceAtLeast(0),
                                    mark.optInt("positionMs", 0).coerceAtLeast(0))
                            }
                        }
                    } ?: emptyList(),
                    tracks = obj.optJSONArray("tracks")?.let { arr ->
                        (0 until arr.length()).mapNotNull { n ->
                            arr.optString(n).takeIf { value -> value.matches(Regex("[a-f0-9-]{36}\\.\\d{3}\\.[A-Za-z0-9]{2,5}")) }
                        }
                    } ?: emptyList()
                )
            }
    }

    @Synchronized private fun save(books: List<ReaderBook>) = synchronized(NativeReaderPersistence.lock) {
        val array = JSONArray()
        books.forEach { book ->
            array.put(JSONObject().put("id", book.id).put("title", book.title)
                .put("length", book.length).put("offset", book.offset)
                .put("createdAt", book.createdAt).put("lastReadAt", book.lastReadAt)
                .put("lastOpenedAt", book.lastOpenedAt)
                .put("finished", book.finished)
                .put("pausedTextOffset",book.pausedTextOffset ?: JSONObject.NULL)
                .put("pausedAudioMark",book.pausedAudioMark?.let { JSONObject().put("segmentIndex",it.segmentIndex).put("positionMs",it.positionMs) } ?: JSONObject.NULL)
                .put("marks", JSONArray(book.marks))
                .put("format", book.format).put("favorite", book.favorite)
                .put("folder", book.folder).put("tracks", JSONArray(book.tracks))
                .put("trackIndex", book.trackIndex).put("audioPositionMs", book.audioPositionMs)
                .put("audioSegments", JSONArray().apply {
                    book.audioSegments.forEach { part ->
                        put(JSONObject().put("fileIndex", part.fileIndex)
                            .put("startMs", part.startMs).put("endMs", part.endMs)
                            .put("label", part.label)
                            .put("textRef", part.textRef)
                            .put("synchronizedText", part.synchronizedText))
                    }
                }).put("daisyNavigation", JSONArray().apply {
                    book.daisyNavigation.forEach { p ->
                        put(JSONObject().put("kind", p.kind).put("level", p.level)
                            .put("label", p.label).put("segmentIndex", p.segmentIndex)
                            .put("target", p.target))
                    }
                }).put("audioMarks", JSONArray().apply {
                    book.audioMarks.forEach { mark ->
                        put(JSONObject().put("segmentIndex", mark.segmentIndex)
                            .put("positionMs", mark.positionMs))
                    }
                }))
        }
        NativeReaderPersistence.write(index, array.toString())
    }

    @Synchronized fun read(book: ReaderBook): String {
        require(ids.matches(book.id))
        return File(folder, book.id + ".txt").readText(Charsets.UTF_8)
    }

    @Synchronized fun update(book: ReaderBook) = synchronized(NativeReaderPersistence.lock) {
        val books = list().map { if (it.id == book.id) book else it }
        if (books.any { it.id == book.id }) save(books)
    }

    /** Atomically change only selected fields from the latest on-disk book metadata. */
    @Synchronized fun changeBook(id: String, change: (ReaderBook) -> ReaderBook): ReaderBook? =
        synchronized(NativeReaderPersistence.lock) {
            val books = list().toMutableList()
            val index = books.indexOfFirst { it.id == id }
            if (index < 0) return@synchronized null
            val next = change(books[index])
            require(next.id == id) { "No se puede modificar el identificador del libro." }
            books[index] = next
            save(books)
            next
        }

    /** An explicit text or audio bookmark, merged against the current on-disk list.
     * Report success only after the index write finishes; never change the reading position. */
    internal fun saveExplicitBookmark(id: String, textMark: Int? = null,
        audioMark: ReaderAudioMark? = null): ReaderBookmarkWrite {
        require((textMark != null) xor (audioMark != null))
        var outcome = NativeReaderFeedback.Outcome.ERROR
        val saved = changeBook(id) { latest ->
            if (audioMark != null) {
                require(latest.tracks.isNotEmpty())
                val old = latest.audioMarks.ifEmpty {
                    latest.marks.map { ReaderAudioMark(latest.trackIndex, it) }
                }
                val update = NativeReaderFeedback.appendBookmark(old, audioMark)
                outcome = update.outcome
                if (outcome == NativeReaderFeedback.Outcome.SAVED)
                    latest.copy(audioMarks = update.marks)
                else latest
            } else {
                require(latest.tracks.isEmpty())
                val update = NativeReaderFeedback.appendBookmark(latest.marks,
                    requireNotNull(textMark).coerceIn(0, latest.length))
                outcome = update.outcome
                if (outcome == NativeReaderFeedback.Outcome.SAVED)
                    latest.copy(marks = update.marks)
                else latest
            }
        } ?: return ReaderBookmarkWrite(null, NativeReaderFeedback.Outcome.ERROR)
        return ReaderBookmarkWrite(saved, outcome)
    }

    /** One atomic metadata write for all selected books, using the latest disk values. */
    @Synchronized fun changeSelectedBooks(ids: Set<String>, change: (ReaderBook) -> ReaderBook): Int =
        synchronized(NativeReaderPersistence.lock) {
            val updated = NativeReaderBulkSelection.transform(list(), ids, change)
            save(updated)
            ids.size
        }

    /** Update readable OCR content while preserving marks, folders and originals. */
    @Synchronized fun replaceAccessibleText(id: String, text: String, notice: String = "") {
        if (!ids.matches(id)) throw IOException("Identificador de libro incorrecto.")
        val existing = list().firstOrNull { it.id == id }
            ?: throw IOException("El libro ha sido eliminado durante el OCR.")
        val result = if (notice.isBlank()) text else notice + "\n\n" + text
        val document = File(folder, id + ".txt")
        val temp = File(folder, id + ".ocr.tmp")
        temp.writeText(result, Charsets.UTF_8)
        if (!temp.renameTo(document)) {
            temp.copyTo(document, overwrite = true)
            temp.delete()
        }
        changeBook(id) { latest -> latest.copy(length = result.length) }
    }

    @Synchronized fun replaceFolder(oldName: String, newName: String) =
        synchronized(NativeReaderPersistence.lock) {
            save(list().map {
                if (it.folder.equals(oldName, ignoreCase = true)) it.copy(folder = newName) else it
            })
        }

    @Synchronized fun audioFiles(book: ReaderBook): List<File> {
        return book.tracks.map { File(folder, it) }.filter { it.isFile }
    }

    @Synchronized fun textFile(book: ReaderBook): File {
        require(ids.matches(book.id))
        val file = File(folder, book.id + ".txt")
        if (!file.isFile) throw IOException("No se encontró el texto de la obra.")
        return file
    }

    @Synchronized fun originalFile(book: ReaderBook): File? {
        require(ids.matches(book.id))
        return folder.listFiles()?.firstOrNull { candidate ->
            candidate.isFile && candidate.name.startsWith(book.id + ".source.") &&
                candidate.name.substringAfterLast('.', "").matches(Regex("[a-z0-9]{2,8}"))
        }
    }

    @Synchronized fun import(uri: Uri,
        progress: ((Int, Int) -> Unit)? = null): ReaderBook =
        importWithId(uri, UUID.randomUUID().toString(), progress)

    // The inbox owns this UUID. A retry after process death must not duplicate a book.
    @Synchronized internal fun importShared(uri: Uri, id: String): ReaderBook {
        require(UUID.fromString(id).toString() == id)
        list().firstOrNull { it.id == id }?.let { return it }
        // Only orphaned sidecars of this reserved inbox UUID, never indexed books.
        folder.listFiles()?.filter { it.isFile && it.name.startsWith("$id.") }
            ?.forEach { check(it.delete()) }
        return importWithId(uri, id, null)
    }

    private fun importWithId(uri: Uri, id: String,
        progress: ((Int, Int) -> Unit)?): ReaderBook {
        val resolver = context.contentResolver
        var title = "Documento"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) title = cursor.getString(0) ?: title
        }
        title = title.substringAfterLast('/').take(180).ifBlank { "Documento" }
        val ext = title.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext == "pdf") return importPdfFile(uri, title, progress, id)
        if (ext in setOf("zip", "daisy", "7z", "rar")) {
            return importCompressed(title, ext, progress, resultId = id) {
                resolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el comprimido.")
            }
        }
        val bytes = resolver.openInputStream(uri)?.use { stream ->
            NativeReaderFormats.readBounded(stream, NativeReaderFormats.MAX_ARCHIVE_BYTES)
        } ?: throw IOException("No se pudo abrir el documento.")
        return importBytesWithId(title, ext, bytes, progress, id)
    }

    /**
     * Large PDFs are saved first on disk, not rejected because of the 40 MB/250-page
     * immediate OCR threshold. Users start/resume advanced OCR from Book tools.
     */
    @Synchronized private fun importPdfFile(uri: Uri, title: String,
        progress: ((Int, Int) -> Unit)?, id: String): ReaderBook {
        val original = File(folder, id + ".source.pdf")
        val document = File(folder, id + ".txt")
        try {
            (context.contentResolver.openInputStream(uri)
                ?: throw IOException("No se pudo abrir el PDF.")).use { input ->
                FileOutputStream(original).use { output ->
                    NativeReaderArchives.copyBounded(input, output,
                        NativeReaderAdvancedOcr.MAX_PDF_BYTES)
                }
            }
            val easyPdf = original.length() <= 40L * 1024 * 1024
            var text = if (easyPdf) {
                try { NativeReaderOcr.recognizePdf(context, original.readBytes(), progress) }
                catch (e: IOException) {
                    if (e.message.orEmpty().contains("más de 250 páginas") ||
                        e.message.orEmpty().contains("OCR por lotes"))
                        "OCR pendiente: abre Detalles y herramientas y pulsa Reconocer PDF por lotes."
                    else throw e
                }
            } else "OCR pendiente: abre Detalles y herramientas y pulsa Reconocer PDF por lotes."
            if (text.isBlank()) text = "PDF sin texto accesible todavía. Inicia el OCR avanzado."
            document.writeText(text, Charsets.UTF_8)
            val book = ReaderBook(id = id, title = title.take(180),
                length = text.length, format = "pdf")
            synchronized(NativeReaderPersistence.lock) { save(list() + book) }
            return book
        } catch (e: Exception) {
            original.delete(); document.delete()
            throw e
        }
    }

    /** A generated audio file is already staged and must not be loaded in RAM. */
    @Synchronized internal fun importGeneratedAudio(file:File,title:String,extension:String, resultId:String=UUID.randomUUID().toString(),keepWorking:()->Boolean):ReaderBook {
        require(UUID.fromString(resultId).toString()==resultId)
        list().firstOrNull{it.id==resultId}?.let{return it}
        require(file.isFile && file.length()>0 && extension in setOf("mp3","m4a","wav","zip"))
        if(extension=="zip"){
            NativeDaisyPackageVerifier.validateFile(file)
            if(!keepWorking())throw InterruptedException("Operación cancelada.")
            return importCompressed(title,"zip",resultId=resultId){file.inputStream()}
        }
        val metadata=android.media.MediaMetadataRetriever()
        try {
            metadata.setDataSource(file.absolutePath)
            require((metadata.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0)>0)
        }finally{metadata.release()}
        val id=resultId
        val name=id+".000."+extension
        val original=File(folder,id+".source."+extension)
        val track=File(folder,name)
        val body=File(folder,id+".txt")
        try{
            for(destination in listOf(original,track)){
                check(!destination.exists())
                val count=file.inputStream().use{input->destination.outputStream().use{output->
                    NativeReaderArchives.copyToDisk(input,output,destination,file.length(),keepWorking)
                }}
                require(count==file.length())
            }
            if(!keepWorking())throw InterruptedException("Operación cancelada.")
            body.writeText("",Charsets.UTF_8)
            val book=ReaderBook(id=id,title=title.take(180),length=0,format=extension,tracks=listOf(name))
            synchronized(NativeReaderPersistence.lock){save(list()+book)}
            return book
        }catch(e:Exception){
            original.delete();track.delete();body.delete();throw e
        }
    }

    @Synchronized fun importBytes(title: String, ext: String, bytes: ByteArray,
        progress: ((Int, Int) -> Unit)? = null): ReaderBook =
        importBytesWithId(title, ext, bytes, progress, UUID.randomUUID().toString())

    private fun importBytesWithId(title: String, ext: String, bytes: ByteArray,
        progress: ((Int, Int) -> Unit)?, id: String): ReaderBook {
        if (ext in setOf("zip", "daisy", "7z", "rar")) {
            return importCompressed(title, ext, progress, resultId = id) { bytes.inputStream() }
        }
        val payload = NativeReaderFormats.decode(context, ext, bytes, progress)
        if (payload.body.isBlank() && payload.audio.isEmpty()) {
            throw IOException("No se ha encontrado contenido accesible en el documento.")
        }
        val names = mutableListOf<String>()
        val files = mutableListOf<File>()
        try {
            // Keep the original bytes for future OCR retries, alternative
            // decoders and export. Never replace the original with OCR text.
            val suffix = ext.lowercase(Locale.ROOT).takeIf {
                it.matches(Regex("[a-z0-9]{2,8}"))
            } ?: "bin"
            val original = File(folder, id + ".source." + suffix)
            original.writeBytes(bytes)
            files.add(original)
            payload.audio.forEachIndexed { index, audio ->
                val safeExt = audio.first.substringAfterLast('.', "mp3")
                    .lowercase(Locale.ROOT).takeIf { it in NativeReaderFormats.AUDIO_EXTENSIONS } ?: "mp3"
                val name = id + "." + index.toString().padStart(3, '0') + "." + safeExt
                val file = File(folder, name)
                file.writeBytes(audio.second)
                names.add(name)
                files.add(file)
            }
            val body = File(folder, id + ".txt")
            body.writeText(payload.body, Charsets.UTF_8)
            files.add(body)
            val book = ReaderBook(
                id = id, title = title.take(180), length = payload.body.length,
                format = payload.format, tracks = names
            )
            synchronized(NativeReaderPersistence.lock) { save(list() + book) }
            return book
        } catch (e: Exception) {
            files.forEach { it.delete() }
            throw e
        }
    }

    /**
     * Audio books are staged on DISK. A 600 MB narrated DAISY never becomes
     * a 600 MB byte array and compressed entry names never reach the filesystem.
     */
    @Synchronized private fun importCompressed(
        title: String, ext: String,
        progress: ((Int, Int) -> Unit)? = null,
        source: () -> java.io.InputStream
    ): ReaderBook = importCompressed(title,ext,progress,UUID.randomUUID().toString(),source)

    private fun importCompressed(
        title: String, ext: String, progress: ((Int, Int) -> Unit)? = null,
        resultId: String, source: () -> java.io.InputStream
    ): ReaderBook {
        require(UUID.fromString(resultId).toString()==resultId)
        val id = resultId
        val stage = File(context.cacheDir, "reader-stage-" + UUID.randomUUID())
        if (!stage.mkdirs()) throw IOException("No se pudo preparar la importación.")
        val sourceFile = File(stage, "input." + ext)
        val written = mutableListOf<File>()
        try {
            source().use { input ->
                FileOutputStream(sourceFile).use { sink ->
                    if (ext.equals("zip", true) || ext.equals("daisy", true)) {
                        NativeReaderArchives.copyToDisk(input, sink, sourceFile)
                    } else NativeReaderArchives.copyBounded(input, sink, NativeReaderArchives.MAX_SOURCE_BYTES)
                }
            }
            val extracted = NativeReaderArchives.extract(
                sourceFile, ext, File(stage, "members")
            ) { count -> if (count == 1 || count % 10 == 0) progress?.invoke(count, -1) }
            val plan = NativeReaderDaisy.plan(extracted)
            // DAISY 3 text-only books use DTBook XML, not regular HTML.
            // Leave all narrated/audio imports on their established path.
            val dtbookText = if (plan.daisy && plan.audioPaths.isEmpty()) {
                NativeReaderTextDaisy.read(extracted, NativeReaderDaisy.smilOrder(extracted), NativeReaderDaisy::resolve)
            } else null
            val selected = mutableListOf<String>()
            var length = 0
            fun readable(path: String): Boolean {
                val base = path.substringAfterLast('/').lowercase(Locale.ROOT)
                return (base.endsWith(".txt") || base.endsWith(".md") ||
                    base.endsWith(".markdown") || base.endsWith(".html") ||
                    base.endsWith(".htm") || base.endsWith(".xhtml") ||
                    base.endsWith(".fb2") || base.endsWith(".rtf") ||
                    base.endsWith(".docx") || base.endsWith(".odt") ||
                    base.endsWith(".epub") || base.endsWith(".pdf") ||
                    base.endsWith(".doc") || base.endsWith(".xls") ||
                    base.endsWith(".ppt") || base.endsWith(".pps") ||
                    base.endsWith(".mobi") || base.endsWith(".prc") ||
                    base.endsWith(".pdb") || base.endsWith(".azw") ||
                    base.endsWith(".azw3")) &&
                    !base.startsWith("ncc.") && !base.startsWith("toc.") &&
                    !base.startsWith("nav.") && !base.contains("cover")
            }
            // A limited number of actual book-text members, not raw SMIL metadata.
            if (dtbookText == null) for ((path, file) in extracted.entries.sortedBy {
                NativeReaderArchives.naturalKey(it.key)
            }) {
                if (!readable(path) || file.length() > NativeReaderFormats.MAX_ARCHIVE_BYTES ||
                    length >= 6 * 1024 * 1024 || selected.size > 1200) continue
                try {
                    val kind = path.substringAfterLast('.').lowercase(Locale.ROOT)
                    val value = NativeReaderFormats.decode(context, kind, file.readBytes()).body
                    if (value.isNotBlank()) {
                        val fragment = value.take((6 * 1024 * 1024 - length).coerceAtLeast(0))
                        selected.add(fragment)
                        length += fragment.length
                    }
                } catch (_: Exception) {
                    // Broken optional text should never destroy usable audiobook audio.
                }
            }
            val text = dtbookText ?: selected.joinToString("\n\n")
            if (text.isBlank() && plan.audioPaths.isEmpty()) {
                throw IOException("El comprimido no contiene una obra legible o audio compatible.")
            }
            val original = File(folder, id + ".source." + ext)
            // An atomic move is preferred to copying large book archives.
            fun moveStaged(input: File, destination: File) {
                if (destination.exists()) throw IOException("El archivo de destino ya existe.")
                written.add(destination)
                if (!input.renameTo(destination)) {
                    input.inputStream().use { source ->
                        destination.outputStream().buffered().use { output ->
                            NativeReaderArchives.copyToDisk(source, output, destination, input.length())
                        }
                    }
                    input.delete()
                }
            }
            moveStaged(sourceFile, original)
            val copied = mutableListOf<String>()
            for ((i, logical) in plan.audioPaths.withIndex()) {
                val existing = extracted.getValue(logical)
                val suffix = logical.substringAfterLast('.').lowercase(Locale.ROOT)
                val name = id + "." + i.toString().padStart(3, '0') + "." + suffix
                val destination = File(folder, name)
                moveStaged(existing, destination)
                copied.add(name)
            }
            val document = File(folder, id + ".txt")
            written.add(document)
            document.writeText(text, Charsets.UTF_8)
            val book = ReaderBook(
                id = id, title = title.take(180), length = text.length,
                format = if (plan.daisy) "daisy" else ext,
                tracks = copied, audioSegments = plan.segments,
                daisyNavigation = plan.navigation
            )
            synchronized(NativeReaderPersistence.lock) { save(list() + book) }
            return book
        } catch (e: Exception) {
            written.forEach { it.delete() }
            throw if (e is IOException) e
                else IOException("No se pudo incorporar el libro comprimido.", e)
        } finally {
            NativeReaderDaisyText.clear()
            stage.deleteRecursively()
        }
    }

    @Synchronized fun folders(): List<String> = list().map { it.folder }
        .filter { it.isNotBlank() }.distinct().sorted()

    @Synchronized fun rename(book: ReaderBook, title: String) {
        val clean = title.trim().take(180)
        if (clean.isNotEmpty()) update(book.copy(title = clean))
    }

    @Synchronized fun delete(book: ReaderBook) =
        synchronized(NativeReaderPersistence.lock) {
            require(ids.matches(book.id))
            list().firstOrNull { it.id == book.id }?.let { current ->
                save(list().filterNot { it.id == book.id })
                ReaderPhononCheckpointStore.invalidate(context)
                File(folder, book.id + ".txt").delete()
                folder.listFiles()?.filter { it.name.startsWith(book.id + ".source.") }
                    ?.forEach { it.delete() }
                current.tracks.forEach { File(folder, it).delete() }
                // OCR checkpoints can contain substantial extracted text. Delete
                // only the fixed sidecars for THIS validated book id.
                for (kind in listOf("pdf", "images")) {
                    File(folder, book.id + ".ocr-" + kind).deleteRecursively()
                }
            }
        }

}
