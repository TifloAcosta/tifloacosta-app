package com.tifloacosta.nativeprototype

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativePersonalNewsReaderTest {
    @Test fun preservesReadingStructureAndResolvesLinks() {
        val html = semanticNewsHtml(
            """
            <h2>Información</h2><ul><li>Primer punto</li></ul>
            <a href="../documento">Documento</a>
            <figure><img src="photo.jpg" alt="Una persona leyendo"><figcaption>Pie</figcaption></figure>
            """.trimIndent(),
            "https://example.org/news/story"
        )
        val body = Jsoup.parseBodyFragment(html).body()
        assertEquals("Información", body.selectFirst("h2")?.text())
        assertEquals("Primer punto", body.selectFirst("ul li")?.text())
        assertEquals("https://example.org/documento", body.selectFirst("a")?.attr("href"))
        assertTrue(body.text().contains("Una persona leyendo"))
        assertEquals("Pie", body.selectFirst("figcaption")?.text())
        assertTrue(body.select("img").isEmpty())
    }

    @Test fun removesInteractiveContentAndUnsafeLinks() {
        val html = semanticNewsHtml(
            """
            <nav>Menú de navegación</nav><script>window.alert(1)</script>
            <p onclick="load()">Texto</p>
            <a href="javascript:load()">Enlace inseguro</a>
            <a href="file:///private.txt">Archivo local</a>
            <iframe src="https://example.org/embed">Marco</iframe>
            """.trimIndent(),
            "https://example.org/news/story"
        )
        val body = Jsoup.parseBodyFragment(html).body()
        assertTrue(body.select("nav, script, iframe, [onclick], a[href]").isEmpty())
        assertTrue(body.select("p").text().contains("Texto"))
    }

    @Test fun websiteAddressNormalizationIsRestrictedToExplicitSourceEntry() {
        assertEquals("https://example.org",newsSourceAddress("example.org")?.toASCIIString())
        assertEquals("https://example.org/news",newsSourceAddress("example.org/news")?.toASCIIString())
        assertEquals("https://example.org/rss",newsSourceAddress("https://example.org/rss")?.toASCIIString())
        assertEquals(null,newsSourceAddress("javascript:alert(1)"))
        assertEquals(null,newsSourceAddress("not a host"))
        assertEquals(null,newsWebUri("example.org"))
    }

    @Test fun multipleFeedCandidatesRequireExplicitChoice() {
        fun source(name:String):String {
            val relative="src/main/java/com/tifloacosta/nativeprototype/"+name
            return requireNotNull(listOf(java.io.File(relative),java.io.File("app",relative),java.io.File("android-native-prototype/app",relative)).firstOrNull{it.isFile}).readText()
        }
        val store=source("NativePersonalNewsStore.kt")
        val screen=source("NativePersonalNewsScreen.kt")
        assertTrue(store.contains("resolveNewsCandidates(address).single()"))
        assertTrue(store.contains("found.putIfAbsent(value.first.url, value)"))
        assertTrue(store.contains("enqueue(nativeNewsDiscoveredLinks(response.body, response.url), 1)"))
        assertTrue(store.contains("if (found.isEmpty() && !limitReached)"))
        assertTrue(screen.contains("if(candidates.size>1 || result.incomplete)"))
        assertTrue(screen.contains("pendingFeeds=candidates"))
        assertTrue(screen.contains("saveFeed(candidate,group)"))
        assertTrue(screen.contains("Text(candidate.first.url)"))
    }
}
