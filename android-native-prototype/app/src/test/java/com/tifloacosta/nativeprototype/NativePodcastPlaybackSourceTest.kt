package com.tifloacosta.nativeprototype

import org.junit.Assert.assertEquals
import org.junit.Test

class NativePodcastPlaybackSourceTest {
    @Test fun downloadsNeverFallBackToNetwork() {
        assertEquals(NativePodcastPlaybackSource.Choice.LOCAL, NativePodcastPlaybackSource.choose(true,true))
        assertEquals(NativePodcastPlaybackSource.Choice.UNAVAILABLE, NativePodcastPlaybackSource.choose(false,true))
    }
    @Test fun ordinaryPlaybackStillPrefersAValidDownload() {
        assertEquals(NativePodcastPlaybackSource.Choice.LOCAL, NativePodcastPlaybackSource.choose(true,false))
        assertEquals(NativePodcastPlaybackSource.Choice.NETWORK, NativePodcastPlaybackSource.choose(false,false))
    }
}
