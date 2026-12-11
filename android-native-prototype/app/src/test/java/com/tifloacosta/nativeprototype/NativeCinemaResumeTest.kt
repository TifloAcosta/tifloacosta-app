package com.tifloacosta.nativeprototype

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeCinemaResumeTest {
    @Test fun preserveLegacyUntilDeletion() {
        assertEquals(8200, cinemaResumePosition(null, 8200, false))
        assertEquals(0, cinemaResumePosition(null, 8200, true))
        assertEquals(0, cinemaResumePosition(null, -1, false))
    }
    @Test fun explicitReplayWinsOverOldProgress() {
        assertEquals(1000, cinemaResumePosition(1000, 8200, true))
        assertEquals(0, cinemaResumePosition(0, 8200, false))
    }
    @Test fun videoControlsAreTranslated() {
        for (lang in listOf("es","en","fr","de","it","pt"))
            for (index in 0..4) check(videoLabel(lang,index).isNotBlank())
    }
}
