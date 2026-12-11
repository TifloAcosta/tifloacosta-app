package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class NativeMusicQueueTest {
    @Test fun progressStatesRemainingAfterCurrentOccurrence() {
        assertEquals("Canción 37 de 150. Quedan 113 después de esta canción.",nativeMusicQueueProgress("es",37,150))
        assertEquals("Song 3 of 3. 0 remaining after this song.",nativeMusicQueueProgress("en",3,3))
        assertEquals(6,listOf("es","en","fr","de","it","pt").map { nativeMusicQueueProgress(it,2,5) }.toSet().size)
        assertTrue(runCatching { nativeMusicQueueProgress("es",0,10) }.isFailure)
        assertTrue(runCatching { nativeMusicQueueProgress("es",11,10) }.isFailure)
    }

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
