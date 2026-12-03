package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativePlaybackArbiterTest {
    @Test fun handoffPausesPreviousAndOldReleaseCannotClearNewOwner() {
        val arbiter = NativePlaybackArbiter()
        var pauses = 0
        lateinit var reader: NativePlaybackArbiter.Lease
        reader = NativePlaybackArbiter.Lease(NativePlaybackArbiter.Source.READER) {
            pauses++
            arbiter.release(reader)
        }
        val podcast = NativePlaybackArbiter.Lease(NativePlaybackArbiter.Source.PODCAST) {}
        arbiter.claim(reader)
        arbiter.claim(podcast)
        assertEquals(1, pauses)
        assertFalse(arbiter.owns(reader))
        assertTrue(arbiter.owns(podcast))
        arbiter.release(reader)
        assertTrue(arbiter.owns(podcast))
    }

    @Test fun repeatedClaimDoesNotPauseAndReleasedLeaseCannotAutoplay() {
        val arbiter = NativePlaybackArbiter()
        var pauses = 0
        val preview = NativePlaybackArbiter.Lease(NativePlaybackArbiter.Source.PREVIEW) { pauses++ }
        arbiter.claim(preview)
        arbiter.claim(preview)
        assertEquals(0, pauses)
        arbiter.release(preview)
        assertFalse(arbiter.owns(preview))
        assertEquals(0, pauses)
    }

    @Test fun differentPlayersOfSameSourceRemainExclusive() {
        val arbiter = NativePlaybackArbiter()
        var pauses = 0
        val first = NativePlaybackArbiter.Lease(NativePlaybackArbiter.Source.MUSIC) { pauses++ }
        val second = NativePlaybackArbiter.Lease(NativePlaybackArbiter.Source.MUSIC) {}
        arbiter.claim(first)
        arbiter.claim(second)
        assertEquals(1, pauses)
        assertTrue(arbiter.owns(second))
        assertFalse(arbiter.owns(first))
    }
}
