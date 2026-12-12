package com.tifloacosta.nativeprototype

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativePodcastChoiceLabelsTest {
    @Test fun selectorsHaveLocalizedLabels() {
        assertEquals("Velocidad de reproducción", podcastChoiceCopy("es",0))
        assertEquals("Carpeta", podcastChoiceCopy("es",3))
        for(language in listOf("es","en","fr","de","it","pt")) {
            for(key in 0..3) assertTrue(podcastChoiceCopy(language,key).isNotBlank())
        }
    }
}
