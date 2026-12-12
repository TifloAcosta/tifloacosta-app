package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeYouTubeMetadataTest {
    @Test fun expiryRejectsLegacyFutureAndThirtyDayOldTimestamps() {
        val now=NativeYouTubeMetadata.RETENTION*2
        assertFalse(NativeYouTubeMetadata.current(0,now))
        assertFalse(NativeYouTubeMetadata.current(now+1,now))
        assertFalse(NativeYouTubeMetadata.current(now-NativeYouTubeMetadata.RETENTION,now))
        assertTrue(NativeYouTubeMetadata.current(now-NativeYouTubeMetadata.RETENTION+1,now))
        assertTrue(NativeYouTubeMetadata.current(now,now))
    }
}
