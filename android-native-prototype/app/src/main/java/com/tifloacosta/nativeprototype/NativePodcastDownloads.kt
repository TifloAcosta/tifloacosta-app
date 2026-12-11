package com.tifloacosta.nativeprototype

import android.app.DownloadManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class NativePodcastDownload(
    val episode: NativeEpisode,
    val id: Long,
    val status: Int = DownloadManager.STATUS_PENDING
)

internal class NativePodcastDownloads(context: Context) {
    private val app = context.applicationContext
    private val manager = checkNotNull(app.getSystemService(DownloadManager::class.java))
    private val prefs: SharedPreferences = app.getSharedPreferences("native-podcast-downloads-v1", Context.MODE_PRIVATE)

    var wifiOnly: Boolean
        get() = prefs.getBoolean("wifi-only", true)
        set(value) { prefs.edit().putBoolean("wifi-only", value).apply() }

    var removeAfterListening: Boolean
        get() = prefs.getBoolean("remove-after-listening", false)
        set(value) { prefs.edit().putBoolean("remove-after-listening", value).apply() }

    private fun records(): List<NativePodcastDownload> {
        val records = JSONArray(prefs.getString("downloads", "[]"))
        return (0 until records.length()).mapNotNull { index ->
            val item = records.optJSONObject(index) ?: return@mapNotNull null
            val url = item.optString("url")
            val id = item.optLong("id", -1)
            if (id > 0 && MediaLogic.validWebUrl(url)) {
                NativePodcastDownload(NativeEpisode(item.optString("title"), url), id)
            } else null
        }
    }

    private fun save(records: List<NativePodcastDownload>) {
        val data = JSONArray()
        records.forEach { record ->
            data.put(JSONObject().put("title", record.episode.title)
                .put("url", record.episode.url).put("id", record.id))
        }
        check(prefs.edit().putString("downloads", data.toString()).commit())
        revision.value++
    }

    fun list(): List<NativePodcastDownload> {
        val records = records()
        if (records.isEmpty()) return records
        val statuses = mutableMapOf<Long, Int>()
        manager.query(DownloadManager.Query().setFilterById(*records.map { it.id }.toLongArray()))?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            val statusColumn = cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            while (cursor.moveToNext()) statuses[cursor.getLong(idColumn)] = cursor.getInt(statusColumn)
        }
        return records.map { it.copy(status = statuses[it.id] ?: DownloadManager.STATUS_FAILED) }
    }

    fun enqueue(episode: NativeEpisode) = synchronized(lock) {
        require(MediaLogic.validWebUrl(episode.url))
        val current = records()
        if (current.any { it.episode.url == episode.url }) return@synchronized
        val request = DownloadManager.Request(Uri.parse(episode.url))
            .setTitle(episode.title)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(app, Environment.DIRECTORY_PODCASTS, UUID.randomUUID().toString())
            .setAllowedOverMetered(!wifiOnly)
        if (wifiOnly) request.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI)
        val id = manager.enqueue(request)
        check(id > 0)
        try {
            save(current + NativePodcastDownload(episode, id))
        } catch (error: Exception) {
            manager.remove(id)
            throw error
        }
    }

    fun remove(id: Long) = synchronized(lock) {
        val current = records()
        if (current.none { it.id == id }) return@synchronized
        val removed = manager.remove(id)
        if (removed == 0) {
            val query = DownloadManager.Query().setFilterById(id)
            check(manager.query(query)?.use { !it.moveToFirst() } == true)
        }
        save(current.filterNot { it.id == id })
    }

    fun removeFinished(record: NativePodcastDownload): Boolean = synchronized(lock) {
        if (records().none { it.id == record.id && it.episode.url == record.episode.url }) return@synchronized false
        if (NativeStreamPlaybackService.state.value.url == record.episode.url) return@synchronized false
        val safe = manager.query(DownloadManager.Query().setFilterById(record.id))?.use { cursor ->
            !cursor.moveToFirst() || cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) in
                setOf(DownloadManager.STATUS_SUCCESSFUL, DownloadManager.STATUS_FAILED)
        } == true
        if (!safe) return@synchronized false
        remove(record.id)
        true
    }

    fun removePlayedCopy(url: String) {
        if (!removeAfterListening) return
        val match = records().firstOrNull { it.episode.url == url } ?: return
        if (manager.getUriForDownloadedFile(match.id) != null) remove(match.id)
    }

    fun localUri(url: String): Uri? {
        val match = records().firstOrNull { it.episode.url == url } ?: return null
        return manager.getUriForDownloadedFile(match.id)?.takeIf { it.scheme == "content" }
    }

    companion object {
        private val lock = Any()
        val revision = MutableStateFlow(0)
    }
}
