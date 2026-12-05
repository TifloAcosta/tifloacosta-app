package com.tifloacosta.nativeprototype

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.io.IOException
import javax.net.ssl.HttpsURLConnection

internal class NativeOnlineMusicException(val textKey: String) : IOException(textKey)

internal data class NativeOnlineMusicItem(val id: String, val title: String, val artist: String = "", val url: String = "")

/** Read-only catalogues; no downloads, private tokens or provider account data. */
internal object NativeOnlineMusicDirectory {
    private val identifier = Regex("[A-Za-z0-9._-]+")
    private val trackId = Regex("[A-Za-z0-9_-]+")
    private fun safeUrl(value: String): Boolean {
        val uri = Uri.parse(value)
        return uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
    }
    private suspend fun request(url: String): JSONObject = withContext(Dispatchers.IO) {
        require(safeUrl(url))
        val connection = URL(url).openConnection() as HttpsURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 20000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", "TifloAcosta Android")
        try {
            when (connection.responseCode) {
                200 -> Unit
                401, 403 -> throw NativeOnlineMusicException("onlineRestricted")
                429, in 500..599 -> throw NativeOnlineMusicException("onlineBusy")
                else -> error("Unexpected provider response")
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val out = StringBuilder()
                val buffer = CharArray(8192)
                while (true) {
                    ensureActive()
                    val n = reader.read(buffer)
                    if (n < 0) break
                    check(out.length + n <= 8000000)
                    out.append(buffer, 0, n)
                }
                JSONObject(out.toString())
            }
        } catch (e: NativeOnlineMusicException) {
            throw e
        } catch (e: IOException) {
            throw NativeOnlineMusicException("onlineNetwork")
        } finally { connection.disconnect() }
    }

    suspend fun jamendo(query: String, genre: String, offset: Int): List<NativeOnlineMusicItem> {
        require(offset >= 0)
        // Existing public read-only client identifier, shared with the iOS implementation.
        val url = Uri.parse("https://api.jamendo.com/v3.0/tracks/").buildUpon()
            .appendQueryParameter("client_id", "7e385841")
            .appendQueryParameter("format", "json").appendQueryParameter("audioformat", "mp32")
            .appendQueryParameter("limit", "30").appendQueryParameter("offset", offset.toString())
            .apply {
                if (query.isNotBlank()) appendQueryParameter("search", query.trim())
                if (genre.isNotBlank()) appendQueryParameter("tags", genre)
                if (query.isBlank() && genre.isBlank()) appendQueryParameter("order", "popularity_week")
            }.build().toString()
        val data = request(url)
        check(data.getJSONObject("headers").optString("status") == "success")
        val rows = data.getJSONArray("results")
        return buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optString("id")
                val title = row.optString("name")
                val stream = row.optString("audio")
                if (id.isNotBlank() && title.isNotBlank() && safeUrl(stream))
                    add(NativeOnlineMusicItem(id, title, row.optString("artist_name"), stream))
            }
        }.distinctBy { it.id }
    }

    suspend fun audius(query: String, offset: Int): List<NativeOnlineMusicItem> {
        require(offset >= 0)
        val path = if (query.isBlank()) "trending" else "search"
        val url = Uri.parse("https://api.audius.co/v1/tracks/" + path).buildUpon()
            .appendQueryParameter("app_name", "TifloAcosta").appendQueryParameter("limit", "30")
            .appendQueryParameter("offset", offset.toString())
            .apply { if (query.isNotBlank()) appendQueryParameter("query", query.trim()) }.build().toString()
        val rows = request(url).getJSONArray("data")
        return buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optString("id")
                val title = row.optString("title")
                // Do not play gated or expressly unavailable tracks.
                if (row.optJSONObject("access")?.optBoolean("stream", false) != true) continue
                if (trackId.matches(id) && title.isNotBlank())
                    add(NativeOnlineMusicItem(id, title, row.optJSONObject("user")?.optString("name").orEmpty(),
                        "https://api.audius.co/v1/tracks/" + id + "/stream?app_name=TifloAcosta"))
            }
        }.distinctBy { it.id }
    }

    suspend fun archive(query: String, offset: Int): List<NativeOnlineMusicItem> {
        require(offset >= 0)
        val term = query.filter { it.isLetterOrDigit() || it.isWhitespace() }.trim()
        val search = if (term.isEmpty()) "collection:etree" else "collection:etree AND (title:($term) OR creator:($term))"
        val url = Uri.parse("https://archive.org/advancedsearch.php").buildUpon()
            .appendQueryParameter("q", search).appendQueryParameter("fl[]", "identifier")
            .appendQueryParameter("fl[]", "title").appendQueryParameter("rows", "30")
            .appendQueryParameter("page", (offset / 30 + 1).toString())
            .appendQueryParameter("sort[]", "downloads desc").appendQueryParameter("output", "json")
            .build().toString()
        val rows = request(url).getJSONObject("response").getJSONArray("docs")
        return buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optString("identifier")
                if (identifier.matches(id) && id != "." && id != "..")
                    add(NativeOnlineMusicItem(id, row.optString("title").ifBlank { id }))
            }
        }.distinctBy { it.id }
    }

    suspend fun archiveTracks(id: String): List<NativeOnlineMusicItem> {
        require(identifier.matches(id) && id != "." && id != "..")
        val data = request("https://archive.org/metadata/" + Uri.encode(id))
        val metadata = data.optJSONObject("metadata")
        if (metadata?.optBoolean("access-restricted-item", false) == true ||
            metadata?.optString("access-restricted-item") == "true" || data.optBoolean("is_dark", false)) return emptyList()
        val rows = data.getJSONArray("files")
        return buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                if (row.optBoolean("private", false) || row.optString("private") == "true") continue
                val name = row.optString("name")
                if (name.isBlank() || name.split('/').any { it.isBlank() || it == "." || it == ".." } || name.contains('\\')) continue
                if (name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) !in setOf("mp3","m4a","aac","wav","flac","ogg","opus")) continue
                val url = "https://archive.org/download/" + Uri.encode(id) + "/" + name.split('/').joinToString("/") { Uri.encode(it) }
                add(NativeOnlineMusicItem(name, row.optString("title").ifBlank { name }, url = url))
            }
        }.distinctBy { it.id }
    }
}
