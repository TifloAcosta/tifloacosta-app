package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class NativeMusicResumeQueueTest {
    @Test fun shuffledQueueRestoresTheSameOccurrenceAndFollowingTrack() {
        val existing = NativeMusicQueue(Random(12))
        existing.reset(listOf("a", "b", "a", "c"), 2)
        existing.setShuffle(true)
        existing.repeat = NativeMusicRepeat.ALL
        val saved = existing.snapshot()
        val restored = NativeMusicQueue(Random(42))
        assertTrue(restored.restore(saved, setOf("a", "b", "c")))
        assertEquals(saved, restored.snapshot())
        assertEquals(existing.next(), restored.next())
    }

    @Test fun missingTracksAreRemovedAndMissingResumeTargetIsRejected() {
        val original = NativeMusicQueue()
        original.reset(listOf("first", "current", "next"), 1)
        val restored = NativeMusicQueue()
        assertTrue(restored.restore(original.snapshot(), setOf("current", "next")))
        assertEquals("current", restored.current)
        assertEquals("next", restored.next())
        assertFalse(restored.restore(original.snapshot(), setOf("first", "next")))
    }
}
