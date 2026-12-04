package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class NativeMusicQueueTest {
    @Test fun orderedPlaybackAndRepeat() {
        val q = NativeMusicQueue()
        q.reset(listOf("a", "b", "a"))
        assertEquals("a", q.current)
        assertEquals("b", q.next())
        assertEquals("a", q.next())
        assertNull(q.next())
        q.repeat = NativeMusicRepeat.ALL
        assertEquals("a", q.next())
        assertEquals(1, q.index)
        q.repeat = NativeMusicRepeat.ONE
        assertEquals("a", q.next(completed = true))
        assertEquals("b", q.next())
    }

    @Test fun shuffleKeepsCurrentOccurrenceAndAllEntries() {
        val q = NativeMusicQueue(Random(42))
        q.reset(listOf("a", "b", "a", "c"), 2)
        q.setShuffle(true)
        assertEquals("a", q.current)
        val seen = mutableListOf(q.current)
        repeat(3) { seen.add(q.next()) }
        assertEquals(2, seen.count { it == "a" })
        assertTrue(seen.containsAll(listOf("b", "c")))
        assertNull(q.next())
        q.setShuffle(false)
        assertEquals(4, q.size)
        q.clear()
        assertNull(q.current)
    }
}
