package com.tifloacosta.nativeprototype

import java.security.MessageDigest

/** Optional, engine-scoped system TTS overrides. Existing global preferences
 * remain the fallback and an explicit book speed retains priority. */
internal object NativeReaderVoiceProfiles {
    private const val PREFIX = "voice.profile."
    private val keyPattern = Regex("voice\\.profile\\.[0-9a-f]{64}")
    data class Profile(val rate: Float, val pitch: Float, val volume: Float, val style: Int, val pauses: List<Int>)
    data class Segment(val text: String, val pause: Long)
    val NATURAL = Profile(1f, 1f, 1f, 0, listOf(150,250,250,400,600))
    val rates = (15..30).map { it / 20f }
    val pitches = listOf(.8f,.9f,1f,1.1f,1.2f)
    val volumes = (0..20).map { it / 20f }
    val durations = (0..30).map { it * 50 }

    fun key(engine: String, voice: String): String? {
        if (engine.isBlank() || engine.length > 256 || !engine.matches(Regex("[A-Za-z0-9_.]+")) ||
            voice.isBlank() || voice.length > 256 || voice.any { it.isISOControl() } || voice.contains("://")) return null
        val digest = MessageDigest.getInstance("SHA-256").digest((engine + "\u0000" + voice).toByteArray(Charsets.UTF_8))
        return PREFIX + digest.joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    private fun valid(p: Profile) = p.rate.isFinite() && p.rate in .75f..1.5f &&
        p.pitch.isFinite() && p.pitch in .8f..1.2f && p.volume.isFinite() && p.volume in 0f..1f &&
        p.style in 0..3 && p.pauses.size == 5 && p.pauses.all { it in 0..1500 }
    fun encode(profile: Profile): String {
        require(valid(profile))
        return (listOf("1", profile.rate.toString(), profile.pitch.toString(), profile.volume.toString(), profile.style.toString()) +
            profile.pauses.map { it.toString() }).joinToString("|")
    }
    fun decode(value: Any?): Profile? {
        if (value !is String || value.length > 128) return null
        val f = value.split('|')
        if (f.size != 10 || f[0] != "1") return null
        val p = Profile(f[1].toFloatOrNull() ?: return null, f[2].toFloatOrNull() ?: return null,
            f[3].toFloatOrNull() ?: return null, f[4].toIntOrNull() ?: return null,
            f.drop(5).map { it.toIntOrNull() ?: return null })
        return p.takeIf(::valid)
    }
    fun portable(key: String, value: Any?): Boolean = keyPattern.matches(key) && decode(value) != null
    fun read(prefs: Map<String,*>, engine: String, voice: String): Profile? =
        key(engine, voice)?.let { decode(prefs[it]) }
    fun rate(profile: Profile?, override: Float?, fallback: Float): Float =
        (override?.takeIf { it.isFinite() } ?: profile?.rate ?: fallback.takeIf { it.isFinite() } ?: 1f).coerceIn(.6f,2f)
    fun pause(profile: Profile, sign: Char): Long {
        val i = when(sign) { ',' -> 0; ';' -> 1; ':' -> 2; '.', '!', '?' -> 3; '\n','\r' -> 4; else -> return 0L }
        return when(profile.style) {
            1 -> listOf(180,280,280,480,650)[i].toLong()
            2 -> listOf(320,480,480,800,1100)[i].toLong()
            3 -> profile.pauses.getOrElse(i) { 0 }.coerceIn(0,1500).toLong()
            else -> 0L
        }
    }
    fun boundarySign(text: String, end: Int): Char {
        if (end !in 1..text.length) return ' '
        val last = text[end-1]
        if (last == '\n' || last == '\r') return '\n'
        var next = end
        while (next < text.length && text[next].isWhitespace()) {
            if (text[next] == '\n' || text[next] == '\r') return '\n'
            next++
        }
        return last
    }
    fun profileBoundary(text: String, from: Int, limit: Int): Int =
        (from until limit).firstOrNull { i ->
            text[i] == '\n' || text[i] == '\r' ||
                (text[i] in ",;:.!?" && (i+1 == text.length || text[i+1].isWhitespace()))
        }?.plus(1) ?: limit
    fun segments(text: String, profile: Profile): List<Segment> {
        val results = mutableListOf<Segment>()
        var from = 0
        while (from < text.length) {
            val end = profileBoundary(text,from,text.length)
            val fragment = text.substring(from,end).trim()
            if (fragment.isNotBlank()) {
                val hasMore = text.substring(end).isNotBlank()
                results.add(Segment(fragment, if (hasMore) pause(profile,boundarySign(text,end)) else 0))
            }
            from = end
        }
        return results
    }
}
