package com.tifloacosta.nativeprototype

import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class NativeNewsFeedDiscoveryTest {
    @Test fun resolvesAdvertisedVisibleAndDirectoryLinksWithoutDowngrade() {
        val html = """
            <html><head><base href="/es/">
            <link REL="alternate" TYPE="APPLICATION/RSS+XML; charset=utf-8" href="rss/last-news/news.xml?a=1&amp;b=2">
            <link rel="alternate" type="application/atom+xml" href="https://feeds.example.net/sport/atom.xml">
            <link rel="alternate" type="application/feed+json" href="/feed.json">
            <link rel="alternate" type="application/rss+xml" href="http://example.org/insecure.rss">
            </head><body>
            <a href="/es/rss/">Directorio RSS</a>
            <a href="/es/rss/opinion/news.xml">Opinión</a>
            <a href="https://feeds.example.net/other">Otro canal</a>
            <a href="/es/rss/last-news/news.xml?a=1&amp;b=2#top">Duplicado RSS</a>
            <a href="/news/article">Noticia normal</a>
            <div hidden><a href="/hidden/rss.xml">RSS oculto</a></div>
            <a href="javascript:alert(1)">RSS</a>
            </body></html>
        """.trimIndent()
        val links = nativeNewsDiscoveredLinks(html, URI("https://www.example.org/portada"))
        assertEquals(listOf(
            "https://www.example.org/es/rss/last-news/news.xml?a=1&b=2",
            "https://feeds.example.net/sport/atom.xml",
            "https://www.example.org/feed.json",
            "https://www.example.org/es/rss/opinion/news.xml",
            "https://feeds.example.net/other",
            "https://www.example.org/es/rss/"
        ), links.map { it.uri.toASCIIString() })
        assertEquals(listOf(false, false, false, false, false, true), links.map { it.directory })
    }

    @Test fun rejectsUntrustedBaseAndExternalHtmlDirectoryTraversal() {
        val html = """
            <base href="https://unrelated.example/"/>
            <a href="/rss/">RSS</a>
            <a href="https://other.example/rss/">RSS externo</a>
        """.trimIndent()
        val links = nativeNewsDiscoveredLinks(html, URI("https://example.org/es/noticia"))
        assertEquals("https://other.example/rss/", links[0].uri.toASCIIString())
        assertFalse(links[0].directory)
        assertEquals("https://example.org/rss/", links[1].uri.toASCIIString())
        assertTrue(links[1].directory)
    }

    @Test fun exposesMoreThanSixAdvertisedSourcesBeforeApplyingSharedBudget() {
        val html = (1..12).joinToString("") {
            "<link rel='alternate' type='application/rss+xml' href='/rss/channel$it.xml'>"
        }
        val links = nativeNewsDiscoveredLinks(html, URI("https://example.org"))
        assertEquals(12, links.size)
        assertEquals("https://example.org/rss/channel12.xml", links.last().uri.toASCIIString())
    }

    @Test fun suppliesBoundedHomepageAndDirectoryFallbackForArticleAddress() {
        val article = URI("https://www.example.org/es/noticia")
        val links = nativeNewsFallbackLinks(article)
        assertTrue(links.any { it.uri.toASCIIString() == "https://www.example.org/" && it.directory })
        assertTrue(links.any { it.uri.toASCIIString() == "https://www.example.org/info/rss/" && it.directory })
        assertTrue(links.all { it.uri.host == article.host && it.uri.scheme == article.scheme })
        assertTrue(links.any { it.uri.toASCIIString() == "https://www.example.org/es/rss/" && it.directory })
        assertTrue(links.size <= 15)
        assertEquals(links.size, links.map { it.uri }.distinct().size)
    }

    @Test fun enforcesSharedRequestByteAndTimeBudget() {
        var clock = 0L
        val budget = NativeNewsDiscoveryBudget(requestLimit=2, byteLimit=8, durationMillis=100, clock={clock})
        budget.beginRequest(); budget.beginRequest()
        assertThrows(NativeNewsDiscoveryLimit::class.java) { budget.beginRequest() }
        budget.received(8)
        assertThrows(NativeNewsDiscoveryLimit::class.java) { budget.received(1) }
        clock = 101_000_000L
        assertThrows(NativeNewsDiscoveryLimit::class.java) { budget.remainingMillis() }
    }

    @Test fun rejectsLiteralPrivateAndLoopbackTargetsWithoutNetworkRequests() {
        for (host in listOf("127.0.0.1","10.0.0.1","192.168.0.1","169.254.169.254","100.64.0.1","[::1]","[fc00::1]")) {
            assertThrows(NativeNewsUnsafeDestination::class.java) {
                checkPublicNewsDestination(URI("https://$host/rss"))
            }
        }
    }
}
