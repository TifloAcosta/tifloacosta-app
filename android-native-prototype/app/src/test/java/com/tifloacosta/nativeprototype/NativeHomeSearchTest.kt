package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeHomeSearchTest {
    private fun item(id: String, title: String, lang: String = "es", body: String = "") =
        CatalogItem(id, title, lang, "", emptyList(), "", "", body = body)

    @Test fun queriesAreTrimmedAndBlankIsNotSubmitted() {
        assertNull(NativeHomeSearch.submittedQuery(" \t "))
        assertEquals("braille", NativeHomeSearch.submittedQuery("  braille  "))
        assertEquals("a", NativeHomeSearch.submittedQuery("a"))
        assertEquals(160, NativeHomeSearch.submittedQuery("x".repeat(300))!!.length)
    }

    @Test fun resultsAreGroupedInIosOrderAndEmptyGroupsAreOmitted() {
        val catalog = Catalog(news = listOf(item("n", "Guía de Braille")),
            resources = listOf(item("r", "Braille básico")), videos = listOf(item("v", "Braille en Android")))
        assertEquals(listOf("resource", "video", "news"),
            NativeHomeSearch.groups(catalog, "braille", "es").map { it.kind })
        assertEquals(listOf("resource"), NativeHomeSearch.groups(catalog, "básico", "es").map { it.kind })
    }

    @Test fun exactThenPrefixThenOtherMatchesAndPreferredLanguageFirst() {
        val catalog = Catalog(resources = listOf(item("z", "Curso de Braille"),
            item("b", "Braille básico", "en"), item("a", "Braille avanzado"),
            item("e", "Bráille", "en"), item("d", "Braille")))
        assertEquals(listOf("d", "e", "a", "b", "z"),
            NativeHomeSearch.groups(catalog, "braille", "es").single().items.map { it.id })
    }

    @Test fun multiwordAccentsAndBodySearchPreserveAllLanguages() {
        val catalog = Catalog(news = listOf(item("n", "Actualidad", "en", "Información de tecnología accesible")),
            resources = listOf(item("r", "Tecnología y accesibilidad", "es")))
        assertEquals(listOf("n"), NativeHomeSearch.groups(catalog, "tecnologia accesible", "es").single().items.map { it.id })
    }
}
