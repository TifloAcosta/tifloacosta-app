package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeReaderLayoutTest {
    @Test fun defaultsAreCompleteAndStable() {
        assertEquals(nativeReaderLayoutDefaults,nativeReaderLayoutOrder(""))
        assertEquals(nativeReaderLayoutDefaults.size,nativeReaderLayoutDefaults.toSet().size)
        assertTrue(nativeReaderLayoutHidden("").isEmpty())
    }

    @Test fun savedOrderPreservesExistingKeysAndAppendsNewControls() {
        val actual=nativeReaderLayoutOrder("sleep,speed,sleep,unknown")
        assertEquals(listOf("sleep","speed"),actual.take(2))
        assertEquals(nativeReaderLayoutDefaults.toSet(),actual.toSet())
        assertEquals(actual.size,actual.toSet().size)
    }

    @Test fun hiddenPreferencesIgnoreUnknownKeysAndNeverIncludePlayback() {
        assertEquals(setOf("sleep","navigation"),nativeReaderLayoutHidden("sleep,navigation,sleep,play,unknown"))
        assertFalse(nativeReaderLayoutDefaults.contains("play"))
    }
}
