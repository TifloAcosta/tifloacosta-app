package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import com.tifloacosta.nativeprototype.NativeMusicAudioFocusPolicy.Change
import com.tifloacosta.nativeprototype.NativeMusicAudioFocusPolicy.Action

class NativeMusicAudioFocusPolicyTest {
    private val policy = NativeMusicAudioFocusPolicy()

    @Test fun notificationDucksWithoutSuspendingAndGainRestores() {
        assertEquals(Action.DUCK, policy.change(Change.CAN_DUCK, true, true))
        assertFalse(policy.waitingForGain)
        assertEquals(Action.NONE, policy.change(Change.CAN_DUCK, true, true))
        assertEquals(Action.RESTORE_VOLUME, policy.change(Change.GAIN, true, true))
        assertEquals(Action.NONE, policy.change(Change.GAIN, true, true))
    }

    @Test fun repeatedTransientLossResumesExactlyOnce() {
        assertEquals(Action.SUSPEND, policy.change(Change.TRANSIENT_LOSS, true, true))
        assertTrue(policy.waitingForGain)
        assertEquals(Action.NONE, policy.change(Change.TRANSIENT_LOSS, true, true))
        assertEquals(Action.NONE, policy.change(Change.CAN_DUCK, true, true))
        assertTrue(policy.waitingForGain)
        assertEquals(Action.RESUME, policy.change(Change.GAIN, true, true))
        assertFalse(policy.waitingForGain)
        assertEquals(Action.NONE, policy.change(Change.GAIN, true, true))
    }

    @Test fun duckFollowedByTransientLossResumesAtNormalVolume() {
        assertEquals(Action.DUCK, policy.change(Change.CAN_DUCK, true, true))
        assertEquals(Action.SUSPEND, policy.change(Change.TRANSIENT_LOSS, true, true))
        assertEquals(Action.RESUME, policy.change(Change.GAIN, true, true))
        assertEquals(Action.NONE, policy.change(Change.GAIN, true, true))
    }

    @Test fun explicitPauseOrStopCancelsPendingResume() {
        assertEquals(Action.SUSPEND, policy.change(Change.TRANSIENT_LOSS, true, true))
        policy.cancel()
        assertFalse(policy.waitingForGain)
        assertEquals(Action.NONE, policy.change(Change.GAIN, false, true))
    }

    @Test fun permanentLossCancelsPendingResume() {
        assertEquals(Action.SUSPEND, policy.change(Change.TRANSIENT_LOSS, true, true))
        assertEquals(Action.STOP, policy.change(Change.LOSS, true, true))
        assertFalse(policy.waitingForGain)
        assertEquals(Action.NONE, policy.change(Change.GAIN, true, true))
    }

    @Test fun anotherPlaybackOwnerPreventsLateResume() {
        assertEquals(Action.SUSPEND, policy.change(Change.TRANSIENT_LOSS, true, true))
        assertEquals(Action.NONE, policy.change(Change.GAIN, true, false))
        assertFalse(policy.waitingForGain)
        assertEquals(Action.NONE, policy.change(Change.GAIN, true, true))
    }

    @Test fun noPlaybackIntentNeverCreatesResume() {
        assertEquals(Action.NONE, policy.change(Change.TRANSIENT_LOSS, false, true))
        assertFalse(policy.waitingForGain)
        assertEquals(Action.NONE, policy.change(Change.CAN_DUCK, false, true))
        assertEquals(Action.NONE, policy.change(Change.GAIN, false, true))
    }

    @Test fun lossOfPlaybackIntentWhileSuspendedPreventsResume() {
        assertEquals(Action.SUSPEND, policy.change(Change.TRANSIENT_LOSS, true, true))
        assertEquals(Action.NONE, policy.change(Change.GAIN, false, true))
        assertFalse(policy.waitingForGain)
    }
    @Test fun duckIntentSurvivesPlayerReplacementUntilFocusGain() {
        assertEquals(Action.DUCK, policy.change(Change.CAN_DUCK, true, true))
        assertTrue(policy.ducked)
        // The service replaces its physical player but keeps the focus policy.
        assertEquals(Action.NONE, policy.change(Change.CAN_DUCK, true, true))
        assertTrue(policy.ducked)
        assertEquals(Action.RESTORE_VOLUME, policy.change(Change.GAIN, true, true))
        assertFalse(policy.ducked)
    }

    @Test fun explicitPauseClearsDuckIntentForNextTrack() {
        assertEquals(Action.DUCK, policy.change(Change.CAN_DUCK, true, true))
        policy.cancel()
        assertFalse(policy.ducked)
        assertEquals(Action.NONE, policy.change(Change.GAIN, false, true))
    }
}
