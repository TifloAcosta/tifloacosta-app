package com.tifloacosta.nativeprototype

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** Separate permission, encrypted keys, and no automatic changes to the library. */
internal class NativeMusicRecognitionSettings(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("native-music-recognition", Context.MODE_PRIVATE)
    private val keys = NativeVoiceCredentials(app)
    fun consent() = prefs.getBoolean("consent", false)
    fun setConsent(value: Boolean) { check(prefs.edit().putBoolean("consent", value).commit()) }
    fun clientKey(): String? = app.getString(R.string.tiflo_acoustid_client).takeIf { it.isNotBlank() }
        ?: keys.read("acoustid-client")
    fun hasClient() = clientKey() != null
    fun hasConfiguredClient() = app.getString(R.string.tiflo_acoustid_client).isNotBlank()
    fun hasUser() = keys.hasKey("acoustid-user")
    fun save(client: String, user: String) {
        require(client.isBlank() || validKey(client))
        require(user.isBlank() || validKey(user))
        if (client.isNotBlank()) keys.save("acoustid-client", client)
        if (user.isNotBlank()) keys.save("acoustid-user", user)
    }
    fun unlink() {
        setConsent(false)
        keys.delete("acoustid-client")
        keys.delete("acoustid-user")
    }
    fun recognition(): NativeMusicRecognition {
        val provider = if (NativeChromaprint.available() && hasClient())
            NativeAcoustIdProvider(NativeChromaprint(app),
                ::clientKey, { keys.read("acoustid-user") }, ::consent)
        else null
        return NativeMusicRecognition(provider, ::consent)
    }
    companion object {
        fun validKey(value: String) = value.length in 1..256 && value.all { it.code in 33..126 }
    }
}

internal data class NativeRecognizedTrack(val track: NativeMusicTrack, val match: NativeMusicRecognitionResult.Match)
internal data class NativeRecognitionBatch(val matches: List<NativeRecognizedTrack>, val unmatched: Int,
    val ambiguous: Int, val failed: Int, val stopped: NativeMusicRecognitionResult?)

/** Sequential requests, no writes, and stop on revoked permission or invalid account. */
internal suspend fun recognizeMusicBatch(tracks: List<NativeMusicTrack>,
    identify: suspend (NativeMusicTrack) -> NativeMusicRecognitionResult,
    progress: (Int, Int) -> Unit): NativeRecognitionBatch {
    val unique = tracks.distinctBy { it.id }
    val matches = mutableListOf<NativeRecognizedTrack>()
    var unmatched = 0
    var ambiguous = 0
    var failed = 0
    var stopped: NativeMusicRecognitionResult? = null
    for ((index, track) in unique.withIndex()) {
        coroutineContext.ensureActive()
        progress(index + 1, unique.size)
        val result = try { identify(track) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed++; continue }
        when (result) {
            is NativeMusicRecognitionResult.Match -> matches.add(NativeRecognizedTrack(track, result))
            NativeMusicRecognitionResult.NoMatch -> unmatched++
            NativeMusicRecognitionResult.Ambiguous -> ambiguous++
            else -> { stopped = result; break }
        }
    }
    coroutineContext.ensureActive()
    return NativeRecognitionBatch(matches, unmatched, ambiguous, failed, stopped)
}
