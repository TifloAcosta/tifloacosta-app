package com.tifloacosta.nativeprototype

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Base64
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.StandardIntegrityManager
import com.shazam.shazamkit.AudioSampleRateInHz
import com.shazam.shazamkit.DeveloperToken
import com.shazam.shazamkit.MatchResult
import com.shazam.shazamkit.ShazamKit
import com.shazam.shazamkit.ShazamKitResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal object NativeShazam {
    private const val RATE = 48000
    private const val CAPTURE_BYTES = RATE * 2 * 8

    private fun endpoint(context: Context): URI? {
        val uri = runCatching { URI(context.getString(R.string.tiflo_shazam_endpoint)) }.getOrNull()
        return uri?.takeIf { it.scheme == "https" && it.host != null && it.port == -1 &&
            it.userInfo == null && it.query == null && it.fragment == null && it.path == "/v1/shazam/token" }
    }

    fun available(context: Context) = endpoint(context) != null &&
        (context.getString(R.string.tiflo_shazam_project).toLongOrNull() ?: 0) > 0

    suspend fun identify(context: Context, language: String, matching: suspend () -> Unit): NativeShazamMatch? =
        withTimeout(45000) {
            val generator = when (val result = ShazamKit.createSignatureGenerator(AudioSampleRateInHz.SAMPLE_RATE_48000)) {
                is ShazamKitResult.Success -> result.data
                is ShazamKitResult.Failure -> error("Could not start ShazamKit")
            }
            capture { data, count, time -> generator.append(data, count, time) }
            matching()
            val developerToken = DeveloperToken(requestToken(context))
            val catalog = ShazamKit.createShazamCatalog({ developerToken }, Locale.forLanguageTag(language))
            val session = when (val result = ShazamKit.createSession(catalog)) {
                is ShazamKitResult.Success -> result.data
                is ShazamKitResult.Failure -> error("Could not start ShazamKit matching")
            }
            when (val result = session.match(generator.generateSignature())) {
                is MatchResult.Match -> result.matchedMediaItems.firstNotNullOfOrNull { item ->
                    NativeShazamMatch.create(item.title, item.artist, item.appleMusicID, item.appleMusicURL?.toExternalForm())
                }
                is MatchResult.NoMatch -> null
                is MatchResult.Error -> error("ShazamKit matching failed")
            }
        }

    @SuppressLint("MissingPermission")
    private suspend fun capture(append: (ByteArray, Int, Long) -> Unit) = withContext(Dispatchers.IO) {
        val channels = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(RATE, channels, encoding)
        check(minimum > 0)
        val audio = AudioRecord(MediaRecorder.AudioSource.DEFAULT, RATE, channels, encoding, maxOf(minimum, 8192))
        try {
            check(audio.state == AudioRecord.STATE_INITIALIZED)
            audio.startRecording()
            check(audio.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            val samples = ShortArray(2048)
            val buffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            val start = System.currentTimeMillis()
            val deadline = SystemClock.elapsedRealtime() + 12000
            var captured = 0
            while (captured < CAPTURE_BYTES) {
                ensureActive()
                check(SystemClock.elapsedRealtime() < deadline)
                val count = audio.read(samples, 0, minOf(samples.size, (CAPTURE_BYTES - captured) / 2),
                    AudioRecord.READ_NON_BLOCKING)
                check(count >= 0)
                if (count == 0) {
                    kotlinx.coroutines.delay(10)
                } else {
                    buffer.asShortBuffer().put(samples, 0, count)
                    append(buffer.array(), count * 2, start + captured * 1000L / (RATE * 2))
                    captured += count * 2
                }
            }
        } finally {
            if (audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) runCatching { audio.stop() }
            audio.release()
        }
    }

    private suspend fun requestToken(context: Context): String {
        val uri = requireNotNull(endpoint(context))
        val flags = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        val nonce = ByteArray(32).also { SecureRandom().nextBytes(it) }.let { Base64.encodeToString(it, flags) }
        val digest = MessageDigest.getInstance("SHA-256").digest("tifloacosta/shazam/v1:$nonce".toByteArray())
        val manager = IntegrityManagerFactory.createStandard(context)
        val provider = manager.prepareIntegrityToken(StandardIntegrityManager.PrepareIntegrityTokenRequest.builder()
            .setCloudProjectNumber(context.getString(R.string.tiflo_shazam_project).toLong()).build()).await()
        val integrity = provider.request(StandardIntegrityManager.StandardIntegrityTokenRequest.builder()
            .setRequestHash(Base64.encodeToString(digest, flags)).build()).await().token()
        return withContext(Dispatchers.IO) {
            val connection = uri.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.requestMethod = "POST"
                connection.connectTimeout = 7000
                connection.readTimeout = 9000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                val body = JSONObject().put("nonce", nonce).put("integrityToken", integrity).toString().toByteArray()
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
                check(connection.responseCode == 200)
                val response = connection.inputStream.bufferedReader().use { reader ->
                    val text = StringBuilder()
                    val buffer = CharArray(1024)
                    while (true) {
                        ensureActive()
                        val count = reader.read(buffer)
                        if (count < 0) break
                        check(text.length + count <= 4096)
                        text.append(buffer, 0, count)
                    }
                    JSONObject(text.toString())
                }
                val expires = response.getLong("expiresAt")
                val now = System.currentTimeMillis() / 1000
                check(expires in (now + 5)..(now + 330))
                response.getString("token").also { check(it.matches(Regex("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"))) }
            } finally {
                connection.disconnect()
            }
        }
    }
}
