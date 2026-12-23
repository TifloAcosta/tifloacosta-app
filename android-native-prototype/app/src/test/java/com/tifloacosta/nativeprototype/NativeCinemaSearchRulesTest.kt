package com.tifloacosta.nativeprototype

import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.*
import org.junit.Test

class NativeCinemaSearchRulesTest {
    @Test fun categoryClassificationUsesFolderAndProviderMetadataNotTitle() {
        val rules = NativeCinemaSearchRules
        assertEquals("series",rules.driveKind(listOf("Root","Películas","Series","Obra")))
        assertEquals("documentales",rules.driveKind(listOf("Root","Documentales","Aventura")))
        assertEquals("cortometrajes",rules.driveKind(listOf("Root","Cortos")))
        assertEquals("peliculas",rules.driveKind(listOf("Root","Cine por orden alfabético")))
        assertNull(rules.driveKind(listOf("Películas","A-Z")))
        assertEquals("peliculas",rules.arteKind("Téléfilm"))
        assertEquals("series",rules.arteKind("Série"))
        assertEquals("cortometrajes",rules.arteKind("Court métrage"))
        assertNull(rules.arteKind("Magazine"))
        assertTrue(rules.permitsKind("series",null))
        assertFalse(rules.permitsKind("series","peliculas"))
        assertTrue(rules.permitsKind("allKinds","peliculas"))
    }

    @Test fun sourceLanguageAndKindDetermineTheActualSearchScope() {
        fun ids(lang:String,kind:String) = NativeCinemaDirectory.searchable(lang,kind).map { it.id }.toSet()
        assertEquals(setOf("audesc-es","audesc-latino"),ids("spanish","series"))
        assertTrue(ids("english","series").isEmpty())
        assertEquals(setOf("tape-territory","movies-for-the-blind"),ids("english","peliculas"))
        assertTrue(ids("german","peliculas").isEmpty())
        assertEquals(setOf("arte"),ids("french","documentales"))
        val external = NativeCinemaDirectory.externalSearchable("german","series",false).map { it.id }
        assertTrue("ard" in external)
        assertFalse("arte" in external)
        assertFalse("nhb" in external)
        assertTrue("arte" in NativeCinemaDirectory.externalSearchable("french","peliculas",false).map { it.id })
        assertFalse("arte" in NativeCinemaDirectory.externalSearchable("french","peliculas",true).map { it.id })
        assertTrue(NativeCinemaDirectory.sources.all { NativeCinemaSearchRules.sourceSupports(it.id,"allKinds") })
        assertTrue(NativeCinemaSearchRules.audioLanguageMatches("spain","1"))
        assertFalse(NativeCinemaSearchRules.audioLanguageMatches("spain","2"))
        assertTrue(NativeCinemaSearchRules.audioLanguageMatches("latino","2"))
        assertFalse(NativeCinemaSearchRules.audioLanguageMatches("latino",""))
    }

    @Test fun externalUrlsEncodeTitlesAndScopeOnlyToKnownPlatformWebsites() {
        val rtp = NativeCinemaDirectory.sources.first { it.id=="rtp-play" }
        val nfb = NativeCinemaDirectory.sources.first { it.id=="nfb" }
        fun decoded(url:String) = URLDecoder.decode(URI(url).rawQuery,"UTF-8")
        val providerUrl = requireNotNull(NativeCinemaSearchRules.providerUrl(rtp,"Café & cine?"))
        assertEquals("www.google.com",URI(providerUrl).host)
        assertTrue(decoded(providerUrl).contains("site:www.rtp.pt/play"))
        assertTrue(decoded(providerUrl).contains("\"Café & cine?\""))
        assertNull(NativeCinemaSearchRules.providerUrl(rtp,"  "))
        val combined = requireNotNull(NativeCinemaSearchRules.combinedUrl(listOf(rtp,nfb,rtp),"Título"))
        assertTrue(decoded(combined).contains("site:www.nfb.ca"))
        assertEquals(1,Regex("site:www.rtp.pt/play").findAll(decoded(combined)).count())
        assertNull(NativeCinemaSearchRules.combinedUrl(emptyList(),"Título"))
        assertTrue(decoded(requireNotNull(NativeCinemaSearchRules.adpUrl("Café","Tubi"))).contains("provider_filter[Tubi]=Tubi"))
        assertNull(NativeCinemaSearchRules.adpUrl("Café","Unverified"))
        assertTrue(decoded(requireNotNull(NativeCinemaSearchRules.frenchUrl("Café",true))).contains("is_free=1"))
    }
}
