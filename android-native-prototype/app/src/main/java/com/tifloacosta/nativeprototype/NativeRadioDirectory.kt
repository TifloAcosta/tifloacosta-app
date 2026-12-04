package com.tifloacosta.nativeprototype

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class NativeRadioStation(val id: String, val name: String, val url: String, val country: String, val language: String)

internal object NativeRadioDirectory {
    private const val base = "https://all.api.radio-browser.info"
    private suspend fun request(path: String): String = withContext(Dispatchers.IO) {
        val connection = URL(base + path).openConnection() as HttpsURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", "TifloAcosta Android")
        try {
            check(connection.responseCode == 200)
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val out = StringBuilder()
                val buffer = CharArray(4096)
                while (true) {
                    ensureActive()
                    val count = reader.read(buffer)
                    if (count < 0) break
                    check(out.length + count <= 2_000_000)
                    out.append(buffer, 0, count)
                }
                out.toString()
            }
        } finally { connection.disconnect() }
    }

    suspend fun search(name: String, country: String, language: String, genre: String, offset: Int): List<NativeRadioStation> {
        require(offset >= 0)
        val query = listOf("name" to name, "country" to country, "language" to language, "tag" to genre)
            .filter { it.second.isNotBlank() }.joinToString("") { "&" + it.first + "=" + Uri.encode(it.second.trim()) }
        val rows = JSONArray(request("/json/stations/search?hidebroken=true&order=clickcount&reverse=true&limit=50&offset=$offset$query"))
        return buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val id = row.optString("stationuuid")
                val title = row.optString("name").trim()
                val url = row.optString("url_resolved").trim()
                if (id.isNotBlank() && title.isNotBlank() && Uri.parse(url).scheme == "https" && !Uri.parse(url).host.isNullOrBlank()) {
                    add(NativeRadioStation(id, title, url, row.optString("country"), row.optString("language")))
                }
            }
        }.distinctBy { it.id }
    }

    suspend fun countClick(id: String) {
        request("/json/url/" + Uri.encode(id))
    }
}
