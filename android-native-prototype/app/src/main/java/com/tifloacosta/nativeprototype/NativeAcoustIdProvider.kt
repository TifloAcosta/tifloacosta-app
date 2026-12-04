package com.tifloacosta.nativeprototype

import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

internal data class NativeAcousticFingerprint(val value: String, val durationSeconds: Int)
internal fun interface NativeAcousticFingerprinter {
    suspend fun fingerprint(uri: Uri): NativeAcousticFingerprint
}

/** Only an acoustic fingerprint and duration leave the device; never upload the recording. */
internal class NativeAcoustIdProvider(
    private val fingerprinter: NativeAcousticFingerprinter,
    private val clientKey: () -> String?,
    private val userKey: () -> String?,
    private val hasConsent: () -> Boolean
) : NativeMusicRecognitionProvider {
    override suspend fun identify(uri: Uri): NativeMusicRecognitionResult {
        if (!hasConsent()) return NativeMusicRecognitionResult.ConsentRequired
        val client = clientKey()?.takeIf { validKey(it) } ?: return NativeMusicRecognitionResult.Unavailable
        val user = userKey()
        if (user != null && !validKey(user)) return NativeMusicRecognitionResult.AccountRequired
        val sample = fingerprinter.fingerprint(uri)
        require(sample.durationSeconds > 0 && sample.value.length in 1..100000 &&
            sample.value.all { it.isLetterOrDigit() || it in "-_+/=" })
        return gate.withLock {
            if (!hasConsent()) return@withLock NativeMusicRecognitionResult.ConsentRequired
            if (userKey() != user || clientKey() != client) return@withLock NativeMusicRecognitionResult.AccountRequired
            val wait = nextRequest - SystemClock.elapsedRealtime()
            if (wait > 0) delay(wait)
            if (!hasConsent()) return@withLock NativeMusicRecognitionResult.ConsentRequired
            if (userKey() != user || clientKey() != client) return@withLock NativeMusicRecognitionResult.AccountRequired
            nextRequest = SystemClock.elapsedRealtime() + 1000
            val result = lookup(client, user, sample)
            if (!hasConsent()) NativeMusicRecognitionResult.ConsentRequired
            else if (userKey() != user || clientKey() != client) NativeMusicRecognitionResult.AccountRequired
            else result
        }
    }

    private suspend fun lookup(client: String, user: String?, sample: NativeAcousticFingerprint): NativeMusicRecognitionResult =
        withContext(Dispatchers.IO) {
            val connection = URL("https://api.acoustid.org/v2/lookup").openConnection() as HttpsURLConnection
            connection.requestMethod = "POST"
            connection.connectTimeout = 10000
            connection.readTimeout = 20000
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Acoustid-App-Key", client)
            if (user != null) connection.setRequestProperty("Acoustid-User-Key", user)
            val fields = mapOf("duration" to sample.durationSeconds.toString(), "fingerprint" to sample.value,
                "meta" to "recordings", "format" to "json")
            val body = fields.entries.joinToString("&") { (k, v) ->
                URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
            }.toByteArray(Charsets.UTF_8)
            try {
                ensureActive()
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
                val status = connection.responseCode
                if (status == 429) {
                    val retry = connection.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(1, 86400) ?: 30
                    nextRequest = maxOf(nextRequest, SystemClock.elapsedRealtime() + retry * 1000)
                    return@withContext NativeMusicRecognitionResult.Unavailable
                }
                if (status == 401 || status == 403) return@withContext NativeMusicRecognitionResult.AccountRequired
                val input = if (status == 200) connection.inputStream else connection.errorStream
                    ?: return@withContext NativeMusicRecognitionResult.Unavailable
                val response = input.bufferedReader(Charsets.UTF_8).use { reader ->
                    val text = StringBuilder()
                    val buffer = CharArray(4096)
                    while (true) {
                        ensureActive()
                        val n = reader.read(buffer)
                        if (n < 0) break
                        check(text.length + n <= 2000000)
                        text.append(buffer, 0, n)
                    }
                    JSONObject(text.toString())
                }
                ensureActive()
                if (status != 200 || response.optString("status") != "ok") {
                    return@withContext if (response.optJSONObject("error")?.optInt("code") in listOf(4, 21))
                        NativeMusicRecognitionResult.AccountRequired else NativeMusicRecognitionResult.Unavailable
                }
                val candidates = mutableListOf<NativeAcousticCandidate>()
                val results = response.optJSONArray("results")
                for (i in 0 until (results?.length() ?: 0)) {
                    val entry = results?.optJSONObject(i) ?: continue
                    val score = entry.optDouble("score")
                    val recordings = entry.optJSONArray("recordings")
                    for (j in 0 until (recordings?.length() ?: 0)) {
                        val record = recordings?.optJSONObject(j) ?: continue
                        val title = record.optString("title")
                        val artists = record.optJSONArray("artists")
                        val names = (0 until (artists?.length() ?: 0)).mapNotNull { k ->
                            artists?.optJSONObject(k)?.optString("name")?.trim()?.takeIf { it.isNotBlank() }
                        }
                        if (names.isNotEmpty()) candidates.add(NativeAcousticCandidate(score, title, names.joinToString(", ")))
                    }
                }
                NativeAcousticMatching.choose(candidates)
            } finally { connection.disconnect() }
        }

    companion object {
        private val gate = Mutex()
        private var nextRequest = 0L
        private fun validKey(value: String) = value.length in 1..256 && value.all { it.code in 33..126 }
    }
}
