package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeMusicPresetsTest {
    @Test fun iosGainsRemainWithinExistingLimits() {
        assertEquals(listOf(
            listOf(0,0,0,0,0), listOf(4,2,-1,3,2), listOf(2,1,0,2,2),
            listOf(0,0,0,1,2), listOf(2,1,0,1,1), listOf(-2,-1,1,3,2),
            listOf(5,3,0,-1,-1)
        ), NativeMusicPresets.presets.map { it.gains })
        assertTrue(NativeMusicPresets.presets.all { p -> p.gains.size == 5 && p.gains.all { it in -10..10 } })
    }

    @Test fun recognizePresetAndCustomWithoutOverwritingGains() {
        NativeMusicPresets.presets.forEachIndexed { i,p -> assertEquals(i, NativeMusicPresets.matchingIndex(p.gains)) }
        assertEquals(7, NativeMusicPresets.matchingIndex(listOf(1,2,3,4,5)))
    }

    @Test fun selectorHasAllLocalizedLabels() {
        for(language in listOf("es","en","fr","de","it","pt","unknown")) {
            assertEquals(8, NativeMusicPresets.labels(language).size)
            assertTrue(NativeMusicPresets.labels(language).all { it.isNotBlank() })
            assertTrue(NativeMusicPresets.label(language).isNotBlank())
        }
        assertEquals("Claridad vocal", NativeMusicPresets.labels("es")[5])
        assertEquals("Custom", NativeMusicPresets.labels("en")[7])
    }
}
