package com.tifloacosta.nativeprototype

import android.content.SharedPreferences
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

/** Optional confirmation cues, independent of the playback service and its audio focus. */
internal object NativeReaderFeedback {
    const val SOUNDS = "feedback.sounds"
    const val SPOKEN = "feedback.spoken"
    const val HAPTICS = "feedback.haptics"

    enum class Outcome { IMPORTED, ERROR }

    fun importOutcome(attempted: Int, imported: Int): Outcome? {
        require(attempted >= 0 && imported in 0..attempted)
        return when {
            attempted == 0 -> null
            imported == attempted -> Outcome.IMPORTED
            else -> Outcome.ERROR
        }
    }

    /** Keep status text visible and discoverable even if automatic speech is disabled. */
    fun announcementModifier(prefs: SharedPreferences): Modifier =
        if (prefs.getBoolean(SPOKEN, true)) Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        else Modifier

    fun confirmImport(view: View, prefs: SharedPreferences, attempted: Int, imported: Int) {
        val outcome = importOutcome(attempted, imported) ?: return
        val success = outcome == Outcome.IMPORTED
        if (prefs.getBoolean(HAPTICS, true) && view.isAttachedToWindow) {
            val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (success) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT
            } else HapticFeedbackConstants.LONG_PRESS
            runCatching { view.performHapticFeedback(effect) }
        }
        if (prefs.getBoolean(SOUNDS, true)) playCue(success)
    }

    // Only the main-thread completion path calls this. Keep at most one brief cue
    // alive; a newer completion replaces the previous cue, and failures are optional.
    private var activeTone: ToneGenerator? = null
    private fun playCue(success: Boolean) {
        runCatching { activeTone?.release() }
        activeTone = null
        val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 25) }.getOrNull() ?: return
        activeTone = tone
        val started = runCatching {
            tone.startTone(if (success) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK, 140)
        }.getOrDefault(false)
        if (!started) {
            activeTone = null
            runCatching { tone.release() }
            return
        }
        Handler(Looper.getMainLooper()).postDelayed({
            if (activeTone === tone) {
                activeTone = null
                runCatching { tone.release() }
            }
        }, 250L)
    }
}

internal fun nativeReaderFeedbackText(language: String, key: Int): String {
    val labels = when (language) {
        "en" -> listOf("Sounds and announcements", "TifloLector confirmations", "TifloLector sounds", "Spoken announcements", "Vibration for announcements")
        "fr" -> listOf("Sons et annonces", "Confirmations de TifloLector", "Sons de TifloLector", "Annonces vocales", "Vibration des annonces")
        "de" -> listOf("Töne und Ansagen", "TifloLector-Bestätigungen", "TifloLector-Töne", "Gesprochene Ansagen", "Vibration bei Ansagen")
        "it" -> listOf("Suoni e avvisi", "Conferme di TifloLector", "Suoni di TifloLector", "Avvisi vocali", "Vibrazione per gli avvisi")
        "pt" -> listOf("Sons e avisos", "Confirmações do TifloLector", "Sons do TifloLector", "Avisos falados", "Vibração nos avisos")
        else -> listOf("Sonidos y avisos", "Confirmaciones de TifloLector", "Sonidos de TifloLector", "Avisos hablados", "Vibración en avisos")
    }
    return labels[key]
}
