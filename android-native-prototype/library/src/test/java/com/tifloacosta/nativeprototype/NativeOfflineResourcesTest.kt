package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeOfflineResourcesTest {
    @Test fun permitsOnlyHttpsEditorialHtml() {
        assertTrue(NativeOfflineResources.acceptedUrl("https://tifloacosta.com/docs/es/a.html"))
        for (url in listOf(
            "http://tifloacosta.com/docs/es/a.html",
            "https://tifloacosta.com.evil.example/docs/es/a.html",
            "https://tifloacosta.com@evil.example/docs/es/a.html",
            "https://tifloacosta.com:444/docs/es/a.html",
            "https://tifloacosta.com/docs/../a.html",
            "https://tifloacosta.com/docs/es/a.pdf",
            "file:///docs/es/a.html"
        )) assertFalse(url, NativeOfflineResources.acceptedUrl(url))
    }

    @Test fun acceptsCompleteHtmlAndRejectsTruncatedOrEmptyDocuments() {
        val html = "<!doctype html><html lang='es'><body><h1>Título</h1><a href='#final'>Ir</a><h2 id='final'>Fin</h2></body></html>"
        assertTrue(NativeOfflineResources.validHtml(html.toByteArray()))
        assertFalse(NativeOfflineResources.validHtml("<html><body>Incomplete".toByteArray()))
        assertFalse(NativeOfflineResources.validHtml(byteArrayOf()))
    }

    @Test fun usesStableIndependentCacheKeys() {
        val url = "https://tifloacosta.com/docs/es/a.html"
        assertEquals(64, NativeOfflineResources.cacheKey(url).length)
        assertEquals(NativeOfflineResources.cacheKey(url), NativeOfflineResources.cacheKey(url))
        assertNotEquals(NativeOfflineResources.cacheKey(url),
            NativeOfflineResources.cacheKey("https://tifloacosta.com/docs/en/a.html"))
    }
}
