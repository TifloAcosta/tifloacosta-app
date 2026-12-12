package com.tifloacosta.nativeprototype

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeYouTubeSearchFiltersTest {
    @Test fun upcomingBroadcastFilterIsLocalizedAndDistinct() {
        assertEquals("Próximos directos", youtubeExtraSearchCopy("es", "upcoming"))
        for (language in listOf("es","en","fr","de","it","pt")) {
            val label = youtubeExtraSearchCopy(language, "upcoming")
            assertTrue(label.isNotBlank())
            assertTrue(label != youtubeExtraSearchCopy(language, "live"))
        }
    }
    @Test fun categoriesUseLocalizedExplicitLoad() {
        assertEquals("Consultar categorías de YouTube", youtubeExtraSearchCopy("es", "loadCategories"))
        for(language in listOf("es","en","fr","de","it","pt")){
            assertTrue(youtubeExtraSearchCopy(language,"category").isNotBlank())
            assertTrue(youtubeExtraSearchCopy(language,"loadCategories").isNotBlank())
        }
    }
}
