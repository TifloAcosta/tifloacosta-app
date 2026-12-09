package com.tifloacosta.nativeprototype

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Single user-requested Gemini TTS segment. The API key never appears in URLs or logs. */
internal object NativeGeminiSpeech {
    const val MODEL = NativeGeminiInteraction.MODEL
    val voices = listOf("Kore", "Puck", "Aoede", "Charon", "Fenrir", "Leda", "Orus", "Zephyr")

    fun generate(context: Context, text: String, voice: String, request: NativeGeminiRequest = NativeGeminiRequest()): ByteArray {
        request.check()
        val key = NativeVoiceCredentials(context.applicationContext).read("gemini")
            ?.takeIf { it.isNotBlank() } ?: error("Configura primero la clave Gemini.")
        val fragment = text.take(1600).trim()
        require(fragment.isNotBlank()) { "No hay texto para leer." }
        val payload = NativeGeminiInteraction.payload(fragment, voice.takeIf { it in voices } ?: "Kore")
        val connection = URL(NativeGeminiInteraction.ENDPOINT).openConnection() as HttpURLConnection
        try {
            request.attach(connection)
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 90000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("x-goog-api-key", key)
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            request.check()
            val status = connection.responseCode
            request.check()
            NativeGeminiInteraction.status(status)?.let { throw NativeGeminiInteraction.SpeechFailure(it) }
            val body = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    request.check()
                    val n=input.read(buffer)
                    if(n<0)break
                    if(n>NativeGeminiInteraction.MAX_RESPONSE_BYTES-body.size())
                        throw NativeGeminiInteraction.SpeechFailure(NativeGeminiInteraction.Failure.INVALID_AUDIO)
                    body.write(buffer,0,n)
                }
            }
            val audio = try {
                Base64.decode(NativeGeminiInteraction.encodedAudio(JSONObject(body.toString("UTF-8"))),Base64.DEFAULT)
            } catch (_:Exception) {
                throw NativeGeminiInteraction.SpeechFailure(NativeGeminiInteraction.Failure.INVALID_AUDIO)
            }
            if(!NativeGeminiInteraction.validWav(audio))
                throw NativeGeminiInteraction.SpeechFailure(NativeGeminiInteraction.Failure.INVALID_AUDIO)
            request.check()
            return audio
        } catch (_:java.net.SocketTimeoutException) {
            request.check()
            throw NativeGeminiInteraction.SpeechFailure(NativeGeminiInteraction.Failure.TIMEOUT)
        } catch (e:NativeGeminiInteraction.SpeechFailure) {throw e}
        catch (_:java.io.IOException) {
            request.check()
            throw NativeGeminiInteraction.SpeechFailure(NativeGeminiInteraction.Failure.NETWORK)
        } finally {
            request.detach(connection)
            connection.disconnect()
        }
    }

    private fun wav(pcm: ByteArray, rate: Int = 24000): ByteArray {
        val out = ByteArrayOutputStream()
        fun word(value: Int) {
            for (i in 0..3) out.write((value ushr (8 * i)) and 255)
        }
        fun half(value: Int) {
            out.write(value and 255)
            out.write((value ushr 8) and 255)
        }
        out.write("RIFF".toByteArray())
        word(pcm.size + 36)
        out.write("WAVEfmt ".toByteArray())
        word(16); half(1); half(1)
        word(rate); word(rate * 2)
        half(2); half(16)
        out.write("data".toByteArray())
        word(pcm.size)
        out.write(pcm)
        return out.toByteArray()
    }
}

/** Preview only: no replacement of the existing reader's persistence or TTS engine. */
internal class NativeGeminiAudioPreview(private val context: Context) {
    private var player: MediaPlayer? = null
    private var file: File? = null

    fun play(wav: ByteArray) {
        stop()
        val temp = File.createTempFile("reader-gemini-", ".wav", context.cacheDir)
        try {
            temp.writeBytes(wav)
            file = temp
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(temp.absolutePath)
                setOnCompletionListener { stop() }
                prepare()
                start()
            }
        } catch (failure: Exception) {
            stop()
            throw failure
        }
    }

    fun stop() {
        player?.setOnCompletionListener(null)
        player?.release()
        player = null
        file?.delete()
        file = null
    }
}
