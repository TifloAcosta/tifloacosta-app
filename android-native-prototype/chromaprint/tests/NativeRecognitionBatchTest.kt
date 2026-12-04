package com.tifloacosta.nativeprototype

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class NativeRecognitionBatchTest {
    private fun track(id: String) = NativeMusicTrack(
        id = id, uri = "file:///test/$id.mp3", fileName = "$id.mp3", title = id
    )

    @Test fun batchDeduplicatesAndReportsOnlyReliableMatches() = runBlocking {
        val known = track("known")
        val match = NativeMusicRecognitionResult.Match("Song", "Artist")
        val progress = mutableListOf<Pair<Int, Int>>()
        val result = recognizeMusicBatch(
            listOf(known, track("unknown"), track("ambiguous"), track("offline"), known),
            {
                when (it.id) {
                    "known" -> match
                    "unknown" -> NativeMusicRecognitionResult.NoMatch
                    "ambiguous" -> NativeMusicRecognitionResult.Ambiguous
                    else -> throw IOException()
                }
            },
        ) { current, total -> progress.add(current to total) }
        assertEquals(listOf(NativeRecognizedTrack(known, match)), result.matches)
        assertEquals(1, result.unmatched)
        assertEquals(1, result.ambiguous)
        assertEquals(1, result.failed)
        assertNull(result.stopped)
        assertEquals((1..4).map { it to 4 }, progress)
    }

    @Test fun revocationInvalidAccountAndServiceLimitsStopFurtherRequests() = runBlocking {
        for (stop in listOf(NativeMusicRecognitionResult.ConsentRequired,
            NativeMusicRecognitionResult.AccountRequired, NativeMusicRecognitionResult.Unavailable)) {
            var requests = 0
            val result = recognizeMusicBatch(listOf(track("one"), track("two")), {
                requests++
                stop
            }) { _, _ -> }
            assertEquals(1, requests)
            assertEquals(stop, result.stopped)
            assertTrue(result.matches.isEmpty())
        }
    }

    @Test fun cancellationIsPropagatedAndDoesNotAdvanceTheBatch() = runBlocking {
        val state = runCatching {
            recognizeMusicBatch(listOf(track("one"), track("two")), {
                assertEquals("one", it.id)
                throw CancellationException()
            }) { _, _ -> }
        }
        assertTrue(state.exceptionOrNull() is CancellationException)
    }
}
