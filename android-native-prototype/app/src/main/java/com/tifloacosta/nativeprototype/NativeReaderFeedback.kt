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

    enum class Outcome { IMPORTED, SAVED, DUPLICATE, ERROR }

    data class BookmarkUpdate<T>(val marks: List<T>, val outcome: Outcome)

    fun <T> appendBookmark(marks: List<T>, mark: T): BookmarkUpdate<T> =
        if (mark in marks) BookmarkUpdate(marks, Outcome.DUPLICATE)
        else BookmarkUpdate(marks + mark, Outcome.SAVED)

    fun bookmarkText(language: String, outcome: Outcome): String {
        val labels = when (language) {
            "en" -> listOf("Bookmark saved.", "A bookmark already exists at this position.", "Could not save the bookmark.")
            "fr" -> listOf("Signet enregistré.", "Un signet existe déjà à cette position.", "Impossible d’enregistrer le signet.")
            "de" -> listOf("Lesezeichen gespeichert.", "An dieser Position gibt es bereits ein Lesezeichen.", "Lesezeichen konnte nicht gespeichert werden.")
            "it" -> listOf("Segnalibro salvato.", "Esiste già un segnalibro in questa posizione.", "Impossibile salvare il segnalibro.")
            "pt" -> listOf("Marcador guardado.", "Já existe um marcador nesta posição.", "Não foi possível guardar o marcador.")
            else -> listOf("Marca guardada.", "Ya existe una marca en esta posición.", "No se pudo guardar la marca.")
        }
        return labels[when (outcome) {
            Outcome.SAVED -> 0
            Outcome.DUPLICATE -> 1
            Outcome.ERROR -> 2
            Outcome.IMPORTED -> error("Import is not a bookmark confirmation")
        }]
    }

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
        confirm(view, prefs, outcome)
    }

    fun confirmBookmark(view: View, prefs: SharedPreferences, outcome: Outcome) {
        require(outcome != Outcome.IMPORTED)
        if (!view.isAttachedToWindow) return
        confirm(view, prefs, outcome)
    }

    private fun confirm(view: View, prefs: SharedPreferences, outcome: Outcome) {
        val success = outcome == Outcome.IMPORTED || outcome == Outcome.SAVED
        if (prefs.getBoolean(HAPTICS, true) && view.isAttachedToWindow) {
            val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                when {
                    success -> HapticFeedbackConstants.CONFIRM
                    outcome == Outcome.DUPLICATE -> HapticFeedbackConstants.CLOCK_TICK
                    else -> HapticFeedbackConstants.REJECT
                }
            } else HapticFeedbackConstants.LONG_PRESS
            runCatching { view.performHapticFeedback(effect) }
        }
        if (prefs.getBoolean(SOUNDS, true)) playCue(outcome)
    }

    // Only the main-thread completion path calls this. Keep at most one brief cue
    // alive; a newer completion replaces the previous cue, and failures are optional.
    private var activeTone: ToneGenerator? = null
    private fun playCue(outcome: Outcome) {
        runCatching { activeTone?.release() }
        activeTone = null
        val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 25) }.getOrNull() ?: return
        activeTone = tone
        val started = runCatching {
            tone.startTone(when (outcome) {
                Outcome.IMPORTED, Outcome.SAVED -> ToneGenerator.TONE_PROP_ACK
                Outcome.DUPLICATE -> ToneGenerator.TONE_PROP_BEEP
                Outcome.ERROR -> ToneGenerator.TONE_PROP_NACK
            }, 140)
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
