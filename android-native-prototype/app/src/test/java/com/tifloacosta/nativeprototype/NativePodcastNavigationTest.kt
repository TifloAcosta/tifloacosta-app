package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativePodcastNavigationTest {
    private fun episode(id: Int) = NativeEpisode("Episode $id","https://example.org/$id.mp3")
    @Test fun continuousPlaybackUsesOnlyTheRemainingCollection() {
        val a=episode(1); val b=episode(2); val c=episode(3)
        val invalid=NativeEpisode("Invalid","http://example.org/invalid.mp3")
        assertEquals(listOf(c),NativePodcastNavigation.upcoming(b,listOf(a,b,c,c,invalid,b)))
        assertTrue(NativePodcastNavigation.upcoming(a,listOf(b,c)).isEmpty())
        assertTrue(NativePodcastNavigation.upcoming(c,listOf(a,b,c)).isEmpty())
        assertEquals(100,NativePodcastNavigation.upcoming(a,(1..200).map(::episode)).size)
    }
    @Test fun platformsAreExplicitAndLabelsCoverSixLanguages() {
        assertEquals(listOf("Spotify","Apple Podcasts","iVoox","Podimo","radio.es"),NativePodcastNavigation.platforms.map { it.first })
        assertTrue(NativePodcastNavigation.platforms.all { MediaLogic.validWebUrl(it.second) })
        for(key in listOf("player","continue","downloads","continuous","recent","subscriptions","platforms","position","stop","share")) {
            for(language in listOf("es","en","pt","fr","it","de"))
                assertTrue(NativePodcastNavigation.text(language,key).isNotBlank())
        }
    }
}
