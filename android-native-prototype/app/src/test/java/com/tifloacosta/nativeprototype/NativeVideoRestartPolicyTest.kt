package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeVideoRestartPolicyTest {
    private val request = NativeVideoRestartPolicy.Request(2L, 8100L, 7L, 4L, true)
    private fun outcome(generation: Long = 2L, now: Long = 500L,
                        session: Long = 7L, consent: Long = 4L, ready: Boolean = true,
                        error: Int = 0, playerState: Int = 2, seconds: Double = 0.0,
                        duration: Double = 120.0) =
        NativeVideoRestartPolicy.outcome(request, generation, now, session, consent,
            ready, error, playerState, seconds, duration)

    @Test fun onlyConfirmedActualBeginningCanClearProgress() {
        assertEquals(NativeVideoRestartPolicy.Outcome.CONFIRMED, outcome())
        assertEquals(NativeVideoRestartPolicy.Outcome.CONFIRMED, outcome(seconds=1.2, playerState=1))
        assertEquals(NativeVideoRestartPolicy.Outcome.WAIT, outcome(seconds=42.0))
        assertEquals(NativeVideoRestartPolicy.Outcome.WAIT, outcome(seconds=Double.NaN))
        assertEquals(NativeVideoRestartPolicy.Outcome.WAIT, outcome(duration=0.0))
        assertEquals(NativeVideoRestartPolicy.Outcome.WAIT, outcome(seconds=-1.0))
        assertEquals(NativeVideoRestartPolicy.Outcome.WAIT, outcome(seconds=5.0))
        assertEquals(NativeVideoRestartPolicy.Outcome.WAIT, outcome(playerState=0))
        assertEquals(NativeVideoRestartPolicy.Outcome.WAIT, outcome(ready=false))
        assertEquals(NativeVideoRestartPolicy.Outcome.WAIT, outcome(playerState=-99))
    }

    @Test fun aPausedVideoMustRemainPausedBeforeAcknowledgingRestart() {
        val paused=request.copy(wasPlaying=false)
        for (state in listOf(1,3)) {
            assertEquals(NativeVideoRestartPolicy.Outcome.WAIT,
                NativeVideoRestartPolicy.outcome(paused,2L,500L,7L,4L,true,0,state,0.0,120.0))
        }
        assertEquals(NativeVideoRestartPolicy.Outcome.CONFIRMED,
            NativeVideoRestartPolicy.outcome(paused,2L,500L,7L,4L,true,0,2,0.0,120.0))
    }

    @Test fun staleSnapshotCannotAcknowledgeASeek() {
        assertEquals(NativeVideoRestartPolicy.Outcome.STALE, outcome(generation=1L))
    }

    @Test fun timeoutAndConsentChangesAndPlayerErrorsFailWithoutDeletingProgress() {
        assertEquals(NativeVideoRestartPolicy.Outcome.FAILED, outcome(now=8100L))
        assertEquals(NativeVideoRestartPolicy.Outcome.FAILED, outcome(session=8L))
        assertEquals(NativeVideoRestartPolicy.Outcome.FAILED, outcome(consent=5L))
        assertEquals(NativeVideoRestartPolicy.Outcome.FAILED, outcome(error=150))
    }

    @Test fun localizationProvidesNonemptyDistinctActionsAndStatuses() {
        for(language in listOf("es","en","fr","de","it","pt")) {
            val strings=(0..4).map { NativeVideoRestartCopy.get(language,it) }
            assertEquals(5, strings.distinct().size)
            assertTrue(strings.all { it.isNotBlank() })
        }
    }
}
