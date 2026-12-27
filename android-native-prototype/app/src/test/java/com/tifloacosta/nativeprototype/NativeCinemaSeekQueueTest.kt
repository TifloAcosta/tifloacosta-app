package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeCinemaSeekQueueTest {
    @Test fun rapidJumpsOnlySendFirstAndLatestTarget() {
        val queue = NativeCinemaSeekQueue()
        assertEquals(30_000, queue.request(30_000))
        assertNull(queue.request(60_000))
        assertNull(queue.request(90_000))
        assertEquals(90_000, queue.target)
        assertEquals(90_000, queue.complete())
        assertEquals(90_000, queue.target)
        assertNull(queue.complete())
        assertNull(queue.target)
    }

    @Test fun returningToActiveTargetCancelsAQueuedSeek() {
        val queue = NativeCinemaSeekQueue()
        assertEquals(30_000, queue.request(30_000))
        assertNull(queue.request(60_000))
        assertNull(queue.request(30_000))
        assertEquals(30_000, queue.target)
        assertNull(queue.complete())
        assertNull(queue.target)
    }

    @Test fun releaseDiscardsPendingCommands() {
        val queue = NativeCinemaSeekQueue()
        queue.request(30_000)
        queue.request(60_000)
        queue.reset()
        assertNull(queue.target)
        assertNull(queue.complete())
        assertEquals(0, queue.request(0))
    }
}
