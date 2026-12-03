package com.tifloacosta.nativeprototype

/**
 * In-process exclusive playback ownership. Calls run on the main thread.
 * A new owner synchronously pauses the previous one, including pending
 * preparation. Releasing an old lease cannot clear the current owner.
 * This coordinates app players, not Android's system audio focus.
 */
internal class NativePlaybackArbiter {
    enum class Source { READER, PODCAST, NEWS, MUSIC, CINEMA, RADIO, AUDIUS, JAMENDO, APPLE_MUSIC, YOUTUBE, PREVIEW }
    class Lease internal constructor(val source: Source, internal val pause: () -> Unit)
    private var current: Lease? = null

    fun claim(lease: Lease) {
        if (current === lease) return
        val previous = current
        current = lease
        previous?.pause?.invoke()
    }

    fun owns(lease: Lease): Boolean = current === lease
    fun release(lease: Lease) { if (current === lease) current = null }
}

internal object NativePlaybackOwner {
    val arbiter = NativePlaybackArbiter()
}
