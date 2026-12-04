package com.tifloacosta.nativeprototype

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.time.OffsetDateTime
import javax.net.ssl.HttpsURLConnection

internal object NativeAcoustIdAccount {
    data class Link(val key: String, val url: String, val code: String, val expiresAt: Long) {
        override fun toString() = "AcoustID account link"
    }

    suspend fun requestLink(client: String): Link {
        val user = request("request_link", client).getJSONObject("user")
        val key = user.getString("apikey")
        val link = user.getJSONObject("link")
        val url = URI(link.getString("url"))
        val code = link.getString("code")
        require(NativeMusicRecognitionSettings.validKey(key))
        require(url.scheme == "https" && url.host == "acoustid.org" && url.path == "/link" &&
            url.userInfo == null && url.port == -1 && url.fragment == null)
        require(code.matches(Regex("[A-Za-z0-9-]{4,24}")) && url.rawQuery == "code=$code")
        return Link(key, url.toASCIIString(), code,
            OffsetDateTime.parse(link.getString("expires")).toInstant().toEpochMilli())
    }

    suspend fun status(client: String, user: String): String =
        request("link_status", client, user).getJSONObject("key").getString("state")

    private suspend fun request(operation: String, client: String, user: String? = null): JSONObject =
        runInterruptible(Dispatchers.IO) {
            val connection = URL("https://api.acoustid.org/v2/user/$operation?format=json")
                .openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.setRequestProperty("Acoustid-App-Key", client)
                user?.let { connection.setRequestProperty("Acoustid-User-Key", it) }
                check(connection.responseCode == 200)
                val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                    val buffer = CharArray(16385)
                    val count = it.readNCharsCompat(buffer)
                    check(count < buffer.size)
                    JSONObject(String(buffer, 0, count))
                }
                check(response.optString("status") == "ok")
                response
            } finally {
                connection.disconnect()
            }
        }

    private fun java.io.Reader.readNCharsCompat(buffer: CharArray): Int {
        var count = 0
        while (count < buffer.size) {
            val read = read(buffer, count, buffer.size - count)
            if (read < 0) break
            count += read
        }
        return count
    }
}
