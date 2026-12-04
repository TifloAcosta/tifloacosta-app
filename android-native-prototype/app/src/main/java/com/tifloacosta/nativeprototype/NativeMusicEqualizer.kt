package com.tifloacosta.nativeprototype

import android.content.Context
import android.media.audiofx.Equalizer
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

internal object NativeMusicEqualizer {
    val frequencies = listOf(60, 250, 1000, 4000, 12000)
    val flat = List(5) { 0 }
    fun normalized(values: List<Int>): List<Int> = List(5) { values.getOrNull(it)?.coerceIn(-10, 10) ?: 0 }
    fun key(scope: String, id: String = "") = "$scope:$id"
    fun gainAt(hz: Double, values: List<Int>): Int {
        val safe = normalized(values)
        val index = frequencies.indices.minByOrNull { abs(ln(hz.coerceAtLeast(1.0) / frequencies[it])) } ?: 0
        return safe[index] * 100
    }
    fun read(context: Context, key: String): List<Int>? {
        val raw = context.getSharedPreferences("native-music-eq", Context.MODE_PRIVATE).getString(key, null) ?: return null
        return normalized(raw.split(",").map { it.toIntOrNull() ?: 0 })
    }
    fun write(context: Context, key: String, values: List<Int>) {
        context.getSharedPreferences("native-music-eq", Context.MODE_PRIVATE).edit().putString(key, normalized(values).joinToString(",")).apply()
    }
    fun remove(context: Context, key: String) {
        context.getSharedPreferences("native-music-eq", Context.MODE_PRIVATE).edit().remove(key).apply()
    }
    fun resolve(context: Context, track: NativeMusicTrack?, playlist: String): List<Int> =
        track?.let { read(context, key("track", it.id)) }
            ?: playlist.takeIf { it.isNotBlank() }?.let { read(context, key("playlist", it)) }
            ?: track?.takeIf { it.album.isNotBlank() }?.let { read(context, key("album", it.artist + "\u0000" + it.album)) }
            ?: read(context, key("general")) ?: flat

    /** Attach only to this MediaPlayer session, never the device-wide output. */
    fun apply(effect: Equalizer, values: List<Int>) {
        val range = effect.bandLevelRange
        for (i in 0 until effect.numberOfBands.toInt()) {
            val band = i.toShort()
            val hz = effect.getCenterFreq(band) / 1000.0
            effect.setBandLevel(band, gainAt(hz, values).coerceIn(range[0].toInt(), range[1].toInt()).toShort())
        }
        effect.enabled = true
    }
}
