package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeEditorialNewsLogicTest {
    private val first = CatalogItem("first","Tecnología accesible","es","",listOf("android"),
        "Resumen breve","https://example.org/article",newsDate="2026-12-23",
        body="Texto completo sobre el botón de búsqueda. https://youtu.be/dQw4w9WgXcQ",sourceName="Medio A",
        publishedAt="2026-12-23T09:00:00Z")
    private val second = CatalogItem("second","Android","en","",listOf("android"),"Summary",
        "https://example.org/other",newsDate="2026-12-22",sourceName="Medio B")
    @Test fun filtersUseStableKeysAndOriginalLanguages() {
        val all=listOf(second,first)
        assertEquals(listOf(first),NativeEditorialNewsLogic.languageScope(all,"app","es"))
        assertEquals(all,NativeEditorialNewsLogic.languageScope(all,"all","es"))
        assertEquals(listOf(second),NativeEditorialNewsLogic.languageScope(all,"en","es"))
        assertEquals(listOf("Medio A","Medio B"),NativeEditorialNewsLogic.sources(all))
        assertTrue(NativeEditorialNewsLogic.matching(all,"","","").isEmpty())
        assertEquals(listOf(first,second),NativeEditorialNewsLogic.matching(all,"android","",""))
        assertEquals(listOf(first),NativeEditorialNewsLogic.matching(all,"android","Medio A","boton busqueda"))
        assertTrue(NativeEditorialNewsLogic.matching(all,"windows","Medio A","").isEmpty())
    }
    @Test fun readsFullBodyButLabelsSummaryAndUsesExplicitDate() {
        assertEquals(first.body,NativeEditorialNewsLogic.body(first))
        assertFalse(NativeEditorialNewsLogic.isSummaryOnly(first))
        assertEquals(second.summary,NativeEditorialNewsLogic.body(second))
        assertTrue(NativeEditorialNewsLogic.isSummaryOnly(second))
        assertNotNull(NativeEditorialNewsLogic.publication(first,"es"))
        assertNull(NativeEditorialNewsLogic.publication(second,"es"))
    }
    @Test fun recognizesOnlyActualYouTubeLinks() {
        assertEquals(listOf("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),NativeEditorialNewsLogic.linkedVideos(first))
        assertTrue(NativeEditorialNewsLogic.linkedVideos(second.copy(body="YouTube https://example.com/watch?v=dQw4w9WgXcQ")).isEmpty())
    }
    @Test fun translationActionIsOnlyAvailableForSupportedDifferentLanguagesWithBoundedText() {
        assertTrue(NativeEditorialNewsLogic.canTranslate(first,"en"))
        assertTrue(NativeEditorialNewsLogic.canTranslate(second,"es"))
        assertFalse(NativeEditorialNewsLogic.canTranslate(first,"es"))
        assertFalse(NativeEditorialNewsLogic.canTranslate(first,"xx"))
        assertFalse(NativeEditorialNewsLogic.canTranslate(first.copy(language="xx"),"es"))
        assertFalse(NativeEditorialNewsLogic.canTranslate(first.copy(body="",summary=""),"en"))
        assertTrue(NativeEditorialNewsLogic.canTranslate(first.copy(body="a".repeat(60_000)),"en"))
        assertFalse(NativeEditorialNewsLogic.canTranslate(first.copy(body="a".repeat(60_001)),"en"))
    }
}

