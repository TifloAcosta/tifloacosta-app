package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeShazamMatchTest {
    @Test fun resultRetainsExactAppleMusicLink() {
        val link = "https://music.apple.com/es/album/example/123?i=456"
        assertEquals(NativeShazamMatch("Canción — Artista", link), NativeShazamMatch.create("Canción", "Artista", "456", link))
    }
    @Test fun catalogMatchWithoutValidLinkIsNotDisplayed() {
        for (link in listOf(null, "http://music.apple.com/es/song/456", "https://music.apple.com.invalid/song/456",
            "https://music.apple.com@invalid.example/song/456", "javascript:alert(1)", "https://music.apple.com:444/song/456",
            "https://music.apple.com/")) {
            assertNull(NativeShazamMatch.create("Canción", "Artista", "456", link))
        }
    }
    @Test fun nonAppleMusicMatchDoesNotInventLink() {
        assertEquals(NativeShazamMatch("Canción", null), NativeShazamMatch.create("Canción", null, null, null))
        assertNull(NativeShazamMatch.create(null, "", null, null))
    }
    @Test fun buttonAndFailureAreLocalized() {
        for (lang in listOf("es","en","pt","fr","de","it")) {
            assertNotEquals("shazamOpenAppleMusic", NativeMusicText.get(lang, "shazamOpenAppleMusic"))
            assertNotEquals("shazamOpenFailed", NativeMusicText.get(lang, "shazamOpenFailed"))
        }
    }
}
