package com.tifloacosta.nativeprototype

/** The Downloads action promises local playback, even during a retry. */
internal object NativePodcastPlaybackSource {
    enum class Choice { LOCAL, NETWORK, UNAVAILABLE }
    fun choose(hasLocal: Boolean, localOnly: Boolean): Choice = when {
        hasLocal -> Choice.LOCAL
        localOnly -> Choice.UNAVAILABLE
        else -> Choice.NETWORK
    }
}
