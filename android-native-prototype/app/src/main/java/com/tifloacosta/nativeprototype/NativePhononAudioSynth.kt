package com.tifloacosta.nativeprototype

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException

/**
 * A model stays loaded for the entire export. Unlike the foreground reader,
 * this writes PCM/WAV to memory without touching an AudioTrack or Internet.
 */
internal class NativePhononAudioSynth(context: Context, language: String = "en") : Closeable {
    private val tts: PhononTTS

    init {
        if (!NativePhononReader.isAvailable(context)) {
            throw IOException("Falta el motor nativo Phonon o su modelo.")
        }
        try { android.system.Os.setenv("RAYON_NUM_THREADS", "2", false) }
        catch (_: Exception) {}
        tts = PhononTTS(NativePhononModelStore.directory(context).absolutePath, language)
    }

    val voices: List<String> get() = tts.voices

    fun render(text: String, voice: String): ByteArray {
        if (voice.isNotBlank()) tts.setVoice(voice)
        val pcm = ByteArrayOutputStream()
        tts.speak(text) { samples ->
            // Reject an oversized callback before copying it into the WAV.
            if (samples.size > (24_000 * 2 * 60 * 10 - pcm.size()) / 2)
                throw IOException("Un fragmento de audio supera diez minutos.")
            // 24 kHz mono floating PCM from Phonon -> signed LE 16-bit WAV.
            for (sample in samples) {
                if (!sample.isFinite()) throw IOException("Phonon no ha generado audio.")
                val clamped = sample.coerceIn(-1f, 1f)
                val value = (clamped * 32767).toInt().coerceIn(-32768, 32767)
                pcm.write(value and 255)
                pcm.write((value ushr 8) and 255)
            }
            true
        }
        if (pcm.size() == 0) throw IOException("Phonon no ha generado audio.")
        return NativeGeminiAudioExport.wav(pcm.toByteArray())
    }

    /** Bound accumulated WAV before copying samples; native callback allocation
     * is outside this budget. Throwing in onAudio is propagated by PhononTTS. */
    fun renderBounded(text: String, voice: String, budget: Int, cancelled: () -> Boolean): ByteArray {
        if (cancelled()) throw ReaderLocalPCM.Failure(ReaderLocalPCM.Reason.CANCELLED)
        require(voice.isNotBlank() && voice in tts.voices)
        tts.setVoice(voice)
        val pcm = ReaderLocalPCM(budget)
        tts.speak(text) { samples -> pcm.append(samples, cancelled); true }
        return pcm.finish(cancelled)
    }

    override fun close() { tts.close() }
}
