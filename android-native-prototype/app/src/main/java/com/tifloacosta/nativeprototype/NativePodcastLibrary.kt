package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import android.util.Xml
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

data class NativeFollowedPodcast(val title: String, val url: String, val folder: String = "")

/** Local podcast subscriptions and favorite episodes; no remote account required. */
internal class NativePodcastLibrary(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("native-podcast-library-v1", Context.MODE_PRIVATE)

    fun favorites(): Set<String> = prefs.getStringSet("favorites", emptySet()).orEmpty().toSet()
    fun isFavorite(url: String): Boolean = url in favorites()

    fun savedEpisodes(): List<NativeFollowedPodcast> {
        val entries = JSONArray(prefs.getString("favorite-episodes", "[]"))
        return (0 until entries.length()).mapNotNull { index ->
            val item = entries.optJSONObject(index) ?: return@mapNotNull null
            val url = item.optString("url")
            if (url !in favorites()) null else NativeFollowedPodcast(item.optString("title"), url)
        }
    }

    fun toggleFavoriteEpisode(title: String, url: String): Boolean = synchronized(favoriteLock) {
        val next = favorites().toMutableSet()
        val added = next.add(url)
        if (!added) next.remove(url)
        val existing = savedEpisodes().filterNot { it.url == url }.toMutableList()
        if (added) existing.add(0, NativeFollowedPodcast(title, url))
        val payload = JSONArray()
        existing.forEach { payload.put(JSONObject().put("title", it.title).put("url", it.url)) }
        check(prefs.edit().putStringSet("favorites", next)
            .putString("favorite-episodes", payload.toString()).commit()) {
            "No se pudieron guardar los episodios favoritos."
        }
        added
    }

    fun toggleFavorite(url: String): Boolean = synchronized(favoriteLock) {
        val next = favorites().toMutableSet()
        if (!next.add(url)) next.remove(url)
        check(prefs.edit().putStringSet("favorites", next).commit()) { "No se guardaron los favoritos." }
        url in next
    }

    fun subscriptions(): List<NativeFollowedPodcast> {
        val data = JSONArray(prefs.getString("followed", "[]"))
        return (0 until data.length()).mapNotNull { i ->
            val item = data.optJSONObject(i) ?: return@mapNotNull null
            val url = item.optString("url")
            if (!validFeed(url)) null else NativeFollowedPodcast(item.optString("title"), url, item.optString("folder"))
        }
    }

    private fun validFeed(url: String): Boolean {
        val uri = Uri.parse(url)
        return uri.scheme in setOf("https", "http") && !uri.host.isNullOrBlank()
    }

    /** The first check establishes a baseline; only subsequent feed updates count as new. */
    fun recordFeedCheck(feedUrl: String, episodeUrls: List<String>): Int {
        val newest = episodeUrls.firstOrNull() ?: return 0
        val key = "latest:" + feedUrl
        val previous = prefs.getString(key, null)
        val count = if (previous == null) 0 else
            episodeUrls.indexOf(previous).takeIf { it >= 0 } ?: 0
        check(prefs.edit().putString(key, newest).commit()) {
            "No se pudo guardar el seguimiento del podcast."
        }
        return count
    }

    fun follow(title: String, url: String): Boolean = synchronized(subscriptionLock) {
        if (!validFeed(url)) return false
        val previous = subscriptions()
        if (previous.any { it.url == url }) return false
        save(previous + NativeFollowedPodcast(title.take(200), url))
        return true
    }

    fun unfollow(url: String) = synchronized(subscriptionLock) {
        save(subscriptions().filterNot { it.url == url })
    }

    fun moveSubscription(url: String, folder: String) = synchronized(subscriptionLock) {
        save(subscriptions().map { if (it.url == url) it.copy(folder = folder.trim().take(80)) else it })
    }

    private fun save(items: List<NativeFollowedPodcast>) {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("title", it.title).put("url", it.url).put("folder", it.folder)) }
        check(prefs.edit().putString("followed", array.toString()).commit()) {
            "No se guardaron las suscripciones."
        }
    }

    fun exportOPML(destination: Uri) {
        val items = subscriptions()
        val output = app.contentResolver.openOutputStream(destination, "wt")
            ?: error("No se puede escribir OPML.")
        output.use {
            val xml = Xml.newSerializer()
            xml.setOutput(it, "UTF-8")
            xml.startDocument("UTF-8", true)
            xml.startTag(null, "opml").attribute(null, "version", "2.0")
            xml.startTag(null, "head").startTag(null, "title")
                .text("TifloAcosta").endTag(null, "title").endTag(null, "head")
            xml.startTag(null, "body")
            for ((folder, subscriptions) in items.groupBy { it.folder }) {
                if (folder.isNotEmpty()) xml.startTag(null, "outline").attribute(null, "text", folder)
                for (item in subscriptions) {
                    xml.startTag(null, "outline")
                        .attribute(null, "type", "rss")
                        .attribute(null, "text", item.title)
                        .attribute(null, "xmlUrl", item.url)
                        .endTag(null, "outline")
                }
                if (folder.isNotEmpty()) xml.endTag(null, "outline")
            }
            xml.endTag(null, "body").endTag(null, "opml")
            xml.endDocument()
        }
    }

    fun importOPML(source: Uri): Int {
        val input = app.contentResolver.openInputStream(source) ?: error("No se puede abrir OPML.")
        val imported = linkedMapOf<String, NativeFollowedPodcast>()
        input.use { stream ->
            val bounded = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                require(bounded.size() + n <= 2_000_000) { "El OPML supera 2 MB." }
                bounded.write(buffer, 0, n)
            }
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            parser.setInput(bounded.toByteArray().inputStream(), null)
            var event = parser.nextTag()
            require(parser.name == "opml") { "Formato OPML no válido." }
            val folders = linkedMapOf<Int, String>()
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.END_TAG && parser.name == "outline") folders.remove(parser.depth)
                if (event == XmlPullParser.START_TAG && parser.name == "outline") {
                    val feed = parser.getAttributeValue(null, "xmlUrl")?.trim().orEmpty()
                    val title = parser.getAttributeValue(null, "title")
                        ?: parser.getAttributeValue(null, "text") ?: feed
                    if (feed.isEmpty() && title.isNotBlank()) {
                        folders[parser.depth] = title.trim()
                    } else if (validFeed(feed) && feed !in imported) {
                        imported[feed] = NativeFollowedPodcast(
                            title.take(200), feed, folders.values.joinToString(" / ").take(80)
                        )
                    }
                }
                event = parser.next()
            }
        }
        synchronized(subscriptionLock) {
            val previous = subscriptions()
            val existing = previous.mapTo(hashSetOf()) { it.url }
            val additions = imported.values.filterNot { it.url in existing }
            if (additions.isNotEmpty()) save(previous + additions)
            return additions.size
        }
    }

    fun queuedEpisodes(): List<NativeEpisode> {
        val items = JSONArray(prefs.getString("episode-queue", "[]"))
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val url = item.optString("url")
            if (!MediaLogic.validWebUrl(url)) null else NativeEpisode(item.optString("title"), url)
        }
    }

    fun enqueue(episode: NativeEpisode) = synchronized(queueLock) {
        val current = queuedEpisodes()
        if (MediaLogic.validWebUrl(episode.url) && current.none { it.url == episode.url }) {
            saveQueue(current + episode)
        }
    }

    fun removeQueued(url: String) = synchronized(queueLock) {
        val current = queuedEpisodes()
        val remaining = current.filterNot { it.url == url }
        if (remaining.size != current.size) saveQueue(remaining)
    }

    fun completeQueued(url: String): NativeEpisode? = synchronized(queueLock) {
        val current = queuedEpisodes()
        if (current.firstOrNull()?.url != url) return@synchronized null
        val remaining = current.drop(1)
        saveQueue(remaining)
        remaining.firstOrNull()
    }

    private fun saveQueue(items: List<NativeEpisode>) {
        val payload = JSONArray()
        items.forEach { payload.put(JSONObject().put("title", it.title).put("url", it.url)) }
        check(prefs.edit().putString("episode-queue", payload.toString()).commit())
        queueRevision.value++
    }

    fun saveEpisodeDetails(episode: NativeEpisode) {
        val details = episode.details ?: return
        val data = JSONObject().put("notes", details.notes).put("chapters", details.chapters)
            .put("transcript", details.transcript).put("transcriptType", details.transcriptType)
        prefs.edit().putString("details:" + episode.url, data.toString()).apply()
    }

    fun episodeDetails(url: String): NativePodcastDetails? {
        val record = prefs.getString("details:$url", null) ?: return null
        return runCatching {
            val data = JSONObject(record)
            NativePodcastDetails(data.optString("notes"), data.optString("chapters"),
                data.optString("transcript"), data.optString("transcriptType"))
        }.getOrNull()
    }

    fun pendingEpisodes(): List<NativeEpisode> = readEpisodeList("pending-episodes")

    fun togglePending(episode: NativeEpisode): Boolean = synchronized(pendingLock) {
        val current = pendingEpisodes()
        val add = current.none { it.url == episode.url }
        val next = if (add) listOf(episode) + current else current.filterNot { it.url == episode.url }
        writeEpisodeList("pending-episodes", next)
        pendingRevision.value++
        add
    }

    fun removePending(url: String) = synchronized(pendingLock) {
        val current = pendingEpisodes()
        if (current.any { it.url == url }) {
            writeEpisodeList("pending-episodes", current.filterNot { it.url == url })
            pendingRevision.value++
        }
    }

    fun playbackHistory(): List<NativeEpisode> = readEpisodeList("playback-history")

    private fun readEpisodeList(key: String): List<NativeEpisode> {
        val records = JSONArray(prefs.getString(key, "[]"))
        return (0 until records.length()).mapNotNull { index ->
            val item = records.optJSONObject(index) ?: return@mapNotNull null
            val url = item.optString("url")
            if (MediaLogic.validWebUrl(url)) NativeEpisode(item.optString("title"), url) else null
        }
    }

    fun removeHistory(context: Context, requested: Set<String>): Int = synchronized(historyLock) {
        val current = playbackHistory()
        val active = NativeStreamPlaybackService.state.value.url
        val targets = current.map { it.url }.filter { it in requested && it != active }.toSet()
        if (targets.isEmpty()) return@synchronized 0
        val positions = context.getSharedPreferences("native-stream-positions", Context.MODE_PRIVATE)
        val editor = positions.edit()
        targets.forEach { url -> editor.remove(NativeCinemaSaved.key(url)) }
        val removeResume = positions.getString("podcast-resume-url", null).orEmpty() in targets
        if (removeResume) editor.remove("podcast-resume-url").remove("podcast-resume-title").remove("podcast-resume-queued")
        check(editor.commit())
        if (removeResume) NativeStreamPlaybackService.podcastResumeRevision.value++
        val data = JSONArray()
        current.filterNot { it.url in targets }.forEach { data.put(JSONObject().put("title", it.title).put("url", it.url)) }
        check(prefs.edit().putString("playback-history",data.toString()).commit())
        historyRevision.value++
        targets.size
    }

    fun recordPlayback(episode: NativeEpisode) = synchronized(historyLock) {
        val current = playbackHistory()
        if (current.firstOrNull() == episode) return@synchronized
        val entries = (listOf(episode) + current.filterNot { it.url == episode.url }).take(250)
        writeEpisodeList("playback-history", entries)
        historyRevision.value++
    }

    private fun writeEpisodeList(key: String, episodes: List<NativeEpisode>) {
        val data = JSONArray()
        episodes.forEach { data.put(JSONObject().put("title", it.title).put("url", it.url)) }
        prefs.edit().putString(key, data.toString()).apply()
    }

    fun markers(url: String): List<Int> =
        prefs.getStringSet("markers:$url", emptySet()).orEmpty()
            .mapNotNull { it.toIntOrNull()?.takeIf { position -> position >= 0 } }.sorted()

    fun addMarker(url: String, position: Int) = synchronized(markerLock) {
        require(MediaLogic.validWebUrl(url) && position >= 0)
        val current = markers(url)
        if (position !in current) saveMarkers(url, current + position)
    }

    fun removeMarker(url: String, position: Int) = synchronized(markerLock) {
        val current = markers(url)
        if (position in current) saveMarkers(url, current - position)
    }

    private fun saveMarkers(url: String, positions: List<Int>) {
        val editor = prefs.edit()
        if (positions.isEmpty()) editor.remove("markers:$url")
        else editor.putStringSet("markers:$url", positions.mapTo(hashSetOf()) { it.toString() })
        check(editor.commit())
    }

    companion object {
        private val favoriteLock = Any()
        private val markerLock = Any()
        private val historyLock = Any()
        private val pendingLock = Any()
        val pendingRevision = MutableStateFlow(0)
        val historyRevision = MutableStateFlow(0)
        private val subscriptionLock = Any()
        private val queueLock = Any()
        val queueRevision = MutableStateFlow(0)
    }
}
