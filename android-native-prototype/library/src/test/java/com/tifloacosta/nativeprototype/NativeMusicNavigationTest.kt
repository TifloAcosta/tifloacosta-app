package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeMusicNavigationTest {
    @Test fun backFromSubpagesReturnsToTheirActualParent() {
        assertEquals("organize", nativeMusicParentPage("cloud"))
        assertEquals("organize", nativeMusicParentPage("collection"))
        for (page in listOf("platforms", "organize", "settings"))
            assertEquals("library", nativeMusicParentPage(page))
        assertNull(nativeMusicParentPage("library"))
        assertNull(nativeMusicParentPage("unknown"))
    }

    @Test fun allMenuLabelsArePresentInSixSupportedLanguages() {
        for (language in listOf("es", "en", "fr", "de", "it", "pt"))
            for (key in 0..8) assertTrue(nativeMusicMenuText(language, key).isNotBlank())
    }
}
