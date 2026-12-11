package com.tifloacosta.nativeprototype

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class NativeCinemaHit(val source: String, val id: String, val name: String, val folders: List<String>, val video: Boolean, val folderIds: List<String> = emptyList())
internal data class NativeCinemaSnapshot(val generated: Long, val hits: List<NativeCinemaHit>, val stale: Boolean)
internal class NativeCinemaIndexRootMismatch : java.io.IOException("Published cinema index root differs from approved root")

internal fun nativeCinemaIndexIsFresh(generated: Long, now: Long): Boolean =
    generated <= now && now - generated < 12 * 3600 * 1000L

internal fun nativeCinemaRequireApprovedIndexRoot(snapshot: NativeCinemaSnapshot, approvedRoot: String?) {
    if (approvedRoot != null && snapshot.hits.firstOrNull()?.folderIds?.firstOrNull() != approvedRoot) {
        throw NativeCinemaIndexRootMismatch()
    }
}

/** Folder paths are derived only from the validated published index, not from personal Drive. */
internal data class NativeCinemaIndexedFolder(val id: String, val name: String)
internal data class NativeCinemaFolderListing(val folders: List<NativeCinemaIndexedFolder>, val titles: List<NativeCinemaHit>)

internal fun nativeCinemaFolderListing(hits: List<NativeCinemaHit>, relativePath: List<String>): NativeCinemaFolderListing {
    val folders = linkedMapOf<String, NativeCinemaIndexedFolder>()
    val titles = mutableListOf<NativeCinemaHit>()
    for (hit in hits) {
        if (hit.folderIds.size != hit.folders.size || hit.folderIds.isEmpty()) continue
        val path = hit.folderIds.drop(1)
        if (path.size < relativePath.size || path.take(relativePath.size) != relativePath) continue
        if (path.size == relativePath.size) {
            titles.add(hit)
        } else {
            val child = path[relativePath.size]
            folders.putIfAbsent(child, NativeCinemaIndexedFolder(child, hit.folders[relativePath.size + 1]))
        }
    }
    return NativeCinemaFolderListing(
        folders.values.sortedWith(compareBy<NativeCinemaIndexedFolder> { it.name.lowercase(Locale.ROOT) }.thenBy { it.id }),
        titles.sortedWith(compareBy<NativeCinemaHit> { it.name.lowercase(Locale.ROOT) }.thenBy { it.id })
    )
}

internal object NativeCinemaIndex {
    private val sources = setOf("audesc-es", "audesc-latino")
    private val idPattern = Regex("[A-Za-z0-9_-]{10,200}")
    private val extensions = setOf("mp3","m4a","m4b","aac","wav","aif","aiff","caf","flac","mp4","m4v","mov")
    private const val maxBytes = 64 * 1024 * 1024
    private val cache = mutableMapOf<String, Pair<Long, NativeCinemaSnapshot>>()
    private val diskLock = kotlinx.coroutines.sync.Mutex()
    internal data class CleanupResult(val remaining: Long, val removed: Long, val skipped: Boolean, val failed: Boolean)

    private fun cacheFiles(context: Context): List<java.io.File> = sources.map {
        java.io.File(context.cacheDir,"cinema-index-v1-$it.json")
    }.filter { it.isFile && runCatching { it.canonicalFile == it.absoluteFile }.getOrDefault(false) }

    /** Exact regenerable public index files only. Never touch personal or media directories. */
    suspend fun manageCache(context: Context, clear: Boolean): CleanupResult = withContext(Dispatchers.IO) {
        if (!diskLock.tryLock()) return@withContext CleanupResult(0,0,true,false)
        try {
            var removed = 0L
            var failed = false
            if (clear) {
                for (file in cacheFiles(context)) {
                    val bytes = file.length()
                    if (file.delete()) removed += bytes else failed = true
                }
                synchronized(cache) { cache.clear() }
            }
            CleanupResult(cacheFiles(context).sumOf { it.length() },removed,false,failed)
        } finally { diskLock.unlock() }
    }

    private fun date(value: String): Long {
        for (pattern in listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")) {
            try { return SimpleDateFormat(pattern, Locale.US).apply { isLenient = false; timeZone = TimeZone.getTimeZone("UTC") }.parse(value)?.time ?: error("date") }
            catch (_: Exception) {}
        }
        error("date")
    }
    fun decode(source: String, json: String, now: Long): NativeCinemaSnapshot {
        require(source in sources)
        val root = JSONObject(json)
        require(root.getInt("schema") == 1 && root.getBoolean("complete") && root.getString("sourceID") == source)
        val rootId = root.getString("rootID")
        require(idPattern.matches(rootId))
        val generated = date(root.getString("generatedAt"))
        require(generated <= now)
        val entries = root.getJSONArray("hits")
        require(entries.length() in 1..100000)
        val seen = HashSet<String>()
        fun validate(item: JSONObject): String {
            val id = item.getString("id")
            require(idPattern.matches(id) && item.getString("name").length in 1..499 && item.isNull("resourceKey"))
            return id
        }
        val hits = ArrayList<NativeCinemaHit>(entries.length())
        for (i in 0 until entries.length()) {
            val hit = entries.getJSONObject(i)
            require(hit.getString("sourceID") == source && hit.isNull("pageCursor"))
            val entry = hit.getJSONObject("entry")
            val id = validate(entry)
            val name = entry.getString("name")
            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            require(!entry.getBoolean("isFolder") && ext in extensions && seen.add(id))
            val path = hit.getJSONArray("path")
            require(path.length() in 1..100)
            val pathIds = HashSet<String>()
            val names = ArrayList<String>()
            val orderedIds = ArrayList<String>()
            for (p in 0 until path.length()) {
                val folder = path.getJSONObject(p)
                val fid = validate(folder)
                require(folder.getBoolean("isFolder") && pathIds.add(fid) && (p != 0 || fid == rootId))
                names.add(folder.getString("name"))
                orderedIds.add(fid)
            }
            hits.add(NativeCinemaHit(source,id,name,names,ext in setOf("mp4","m4v","mov"),orderedIds))
        }
        return NativeCinemaSnapshot(generated,hits,!nativeCinemaIndexIsFresh(generated,now))
    }
    private fun normalized(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    fun search(snapshot: NativeCinemaSnapshot, query: String): List<NativeCinemaHit> {
        val q = normalized(query)
        if (q.isEmpty()) return emptyList()
        val words = q.split(' ')
        return snapshot.hits.mapNotNull { h ->
            val title = normalized(h.name.substringBeforeLast('.'))
            if (!words.all { it in title }) null else Triple(h, if (title == q) 0 else if (title.startsWith(q)) 1 else if (q in title) 2 else 3,title)
        }.sortedWith(compareBy<Triple<NativeCinemaHit,Int,String>> { it.second }.thenBy { it.third }.thenBy { it.first.video }.thenBy { it.first.id }).map { it.first }
    }
    suspend fun load(context: Context, source: String, refresh: Boolean = false): NativeCinemaSnapshot = withContext(Dispatchers.IO) {
        diskLock.lock()
        try {
        require(source in sources)
        val now = System.currentTimeMillis()
        val approvedRoot = NativeCinemaDrive.approvedRoot(context,source)
        val previous = synchronized(cache) { cache[source] }?.takeIf {
            runCatching { nativeCinemaRequireApprovedIndexRoot(it.second,approvedRoot) }.isSuccess
        }
        if (!refresh && previous != null && now >= previous.first && now - previous.first < 15*60*1000L &&
            !previous.second.stale && nativeCinemaIndexIsFresh(previous.second.generated,now)) return@withContext previous.second
        val file = java.io.File(context.cacheDir,"cinema-index-v1-$source.json")
        try {
            val connection = URL("https://multicines.tifloacosta.com/multicines-indice/$source.json").openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                if (refresh) connection.setRequestProperty("Cache-Control","no-cache")
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                connection.setRequestProperty("Accept","application/json")
                connection.setRequestProperty("Accept-Encoding","gzip")
                check(connection.responseCode == 200)
                val raw = connection.inputStream
                val stream = if (connection.contentEncoding.equals("gzip",true)) GZIPInputStream(raw) else raw
                val bytes = stream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16384)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        require(out.size() + n <= maxBytes)
                        out.write(buffer,0,n)
                    }
                    out.toByteArray()
                }
                val fetchedAt = System.currentTimeMillis()
                val result = decode(source,bytes.toString(Charsets.UTF_8),fetchedAt)
                nativeCinemaRequireApprovedIndexRoot(result,approvedRoot)
                require(!result.stale)
                val atomic = android.util.AtomicFile(file)
                val output = atomic.startWrite()
                try { output.write(bytes); atomic.finishWrite(output) } catch (e: Exception) { atomic.failWrite(output); throw e }
                synchronized(cache) { cache[source] = fetchedAt to result }
                result
            } finally { connection.disconnect() }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            coroutineContext.ensureActive()
            val old = previous?.second ?: if (file.isFile && file.length() <= maxBytes) decode(source,file.readText(),System.currentTimeMillis()) else throw e
            nativeCinemaRequireApprovedIndexRoot(old,approvedRoot)
            old.copy(stale = true)
        }
        } finally { diskLock.unlock() }
    }
}
