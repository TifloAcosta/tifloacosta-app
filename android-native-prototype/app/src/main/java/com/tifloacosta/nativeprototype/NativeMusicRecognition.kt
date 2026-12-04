package com.tifloacosta.nativeprototype

import android.net.Uri
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** Recognition is explicit, transient, and independent of catalogue edits. */
internal interface NativeMusicRecognitionProvider {
    suspend fun identify(uri: Uri): NativeMusicRecognitionResult
}

internal sealed interface NativeMusicRecognitionResult {
    data class Match(val title: String, val artist: String) : NativeMusicRecognitionResult
    data object NoMatch : NativeMusicRecognitionResult
    data object Ambiguous : NativeMusicRecognitionResult
    data object AccountRequired : NativeMusicRecognitionResult
    data object Unavailable : NativeMusicRecognitionResult
    data object ConsentRequired : NativeMusicRecognitionResult
}

/** No network or decoding occurs without the caller's current explicit consent. */
internal class NativeMusicRecognition(
    private val provider: NativeMusicRecognitionProvider?,
    private val hasConsent: () -> Boolean
) {
    suspend fun identify(uri: Uri): NativeMusicRecognitionResult {
        if (!hasConsent()) return NativeMusicRecognitionResult.ConsentRequired
        require(uri.scheme == "content" || uri.scheme == "file")
        val active = provider ?: return NativeMusicRecognitionResult.Unavailable
        coroutineContext.ensureActive()
        val result = active.identify(uri)
        coroutineContext.ensureActive()
        return if (hasConsent()) result else NativeMusicRecognitionResult.ConsentRequired
    }
}
