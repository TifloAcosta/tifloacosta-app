package com.tifloacosta.nativeprototype

import java.text.Normalizer
import java.util.Locale

internal data class NativeAcousticCandidate(val score: Double, val title: String, val artist: String)

internal object NativeAcousticMatching {
    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFC).lowercase(Locale.ROOT)
            .trim().replace(Regex("\\s+"), " ")

    fun choose(candidates: List<NativeAcousticCandidate>): NativeMusicRecognitionResult {
        val matches = candidates.filter { it.score.isFinite() && it.score in 0.90..1.0 &&
            it.title.isNotBlank() && it.artist.isNotBlank() }
            .distinctBy { normalize(it.title) to normalize(it.artist) }
        return when (matches.size) {
            0 -> NativeMusicRecognitionResult.NoMatch
            1 -> NativeMusicRecognitionResult.Match(matches.first().title.trim(), matches.first().artist.trim())
            else -> NativeMusicRecognitionResult.Ambiguous
        }
    }
}
