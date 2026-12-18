package com.tifloacosta.nativeprototype

import org.jsoup.Jsoup
import java.net.URI
import java.net.InetAddress
import java.io.IOException
import java.util.Locale

internal enum class NativeNewsDiscoveryFailure { INVALID_ADDRESS, UNREACHABLE, RESTRICTED, INCOMPLETE, NO_COMPATIBLE }
internal class NativeNewsDiscoveryException(val reason: NativeNewsDiscoveryFailure) : IOException()
internal class NativeNewsDiscoveryLimit : IOException()
internal class NativeNewsHttpFailure(val status: Int) : IOException()
internal class NativeNewsUnsafeDestination : IOException()

/** One shared budget for all requests, including redirects/directory traversal.
 * Individual connections retain bounded timeouts and the existing per-document limit. */
internal class NativeNewsDiscoveryBudget(
    private val requestLimit: Int = 32,
    private val byteLimit: Long = 16_000_000,
    durationMillis: Long = 50_000,
    private val clock: () -> Long = System::nanoTime
) {
    private val deadline = clock() + durationMillis * 1_000_000L
    private var requests = 0
    private var bytes = 0L
    fun remainingMillis(): Int {
        val remaining = (deadline - clock()) / 1_000_000L
        if (remaining <= 0L) throw NativeNewsDiscoveryLimit()
        return remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
    fun beginRequest() {
        remainingMillis()
        if (requests >= requestLimit) throw NativeNewsDiscoveryLimit()
        requests++
    }
    fun received(count: Int) {
        remainingMillis()
        bytes += count
        if (bytes > byteLimit) throw NativeNewsDiscoveryLimit()
    }
}

/** Only publicly routable hosts are accepted for automatic discovery. Check
 * each redirect too; no authentication is added by discovery. */
internal fun checkPublicNewsDestination(uri: URI) {
    val host = uri.host ?: throw NativeNewsUnsafeDestination()
    val addresses = InetAddress.getAllByName(host)
    if (addresses.isEmpty() || addresses.any { a ->
        if (a.isAnyLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress ||
            a.isSiteLocalAddress || a.isMulticastAddress) true
        else {
            val b = a.address.map { it.toInt() and 255 }
            when (b.size) {
                4 -> b[0] == 0 || b[0] >= 224 ||
                    (b[0] == 100 && b[1] in 64..127) ||
                    (b[0] == 198 && b[1] in 18..19)
                16 -> (b[0] and 0xfe) == 0xfc
                else -> true
            }
        }
    }) throw NativeNewsUnsafeDestination()
}

internal data class NativeNewsDiscoveredLink(val uri: URI, val directory: Boolean)

internal fun sameNewsSite(a: URI, b: URI): Boolean {
    fun normalized(u: URI) = u.host?.lowercase(Locale.ROOT)?.removePrefix("www.")
    return normalized(a) != null && normalized(a) == normalized(b)
}

private val newsFeedTypes = setOf("application/rss+xml", "application/atom+xml", "application/feed+json")
private val newsFeedSegments = setOf("rss", "feed", "feeds", "atom", "rss.xml", "feed.xml", "atom.xml", "feed.json")
private val newsFeedExtensions = listOf(".rss", ".atom", ".xml", ".json")

/** Parse HTML rather than matching raw markup, so entities, quoted attributes,
 * MIME parameters and relative links are handled consistently. Explicit feeds
 * are always checked before visible links and bounded same-site directories. */
internal fun nativeNewsDiscoveredLinks(html: String, page: URI): List<NativeNewsDiscoveredLink> {
    val document = Jsoup.parse(html)
    fun permitted(uri: URI?) = uri != null && (!page.scheme.equals("https", true) || uri.scheme.equals("https", true))
    val declaredBase = document.selectFirst("base[href]")?.attr("href")
        ?.let { newsWebUri(it, page) }
        ?.takeIf { permitted(it) && sameNewsSite(it, page) }
    val base = declaredBase ?: page
    fun resolve(raw: String): URI? {
        if (raw.isBlank() || raw.startsWith("#")) return null
        val uri = newsWebUri(raw, base)?.takeIf { permitted(it) } ?: return null
        return runCatching { URI(uri.toASCIIString().substringBefore('#')).normalize() }.getOrNull()
    }
    fun feedType(raw: String) = raw.substringBefore(';').trim().lowercase(Locale.ROOT) in newsFeedTypes
    fun explicitExtension(uri: URI): Boolean {
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        return newsFeedExtensions.any { path.endsWith(it) }
    }
    fun recognizable(uri: URI): Boolean {
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        val segments = uri.path.orEmpty().lowercase(Locale.ROOT).split('/')
        return host.startsWith("feeds.") || host.startsWith("rss.") ||
            segments.any { it in newsFeedSegments || it.endsWith(".rss") || it.endsWith(".atom") }
    }
    val advertised = linkedMapOf<URI, NativeNewsDiscoveredLink>()
    val visible = linkedMapOf<URI, NativeNewsDiscoveredLink>()
    document.select("link[href]").forEach { link ->
        val alternate = link.attr("rel").lowercase(Locale.ROOT).split(Regex("\\s+")).contains("alternate")
        if (alternate && feedType(link.attr("type"))) {
            resolve(link.attr("href"))?.let {
                advertised[it] = NativeNewsDiscoveredLink(it, sameNewsSite(it, page) && !explicitExtension(it))
            }
        }
    }
    document.select("a[href]:not([hidden]):not([aria-hidden=true])").forEach { link ->
        if (link.parents().any { it.hasAttr("hidden") || it.attr("aria-hidden") == "true" }) return@forEach
        val uri = resolve(link.attr("href")) ?: return@forEach
        val label = (link.text() + " " + link.attr("title") + " " + link.attr("aria-label")).trim()
        val labeledFeed = Regex("(?i)\\b(rss|atom|json feed|news feed|web feed)\\b").containsMatchIn(label)
        val typed = feedType(link.attr("type"))
        if (typed || recognizable(uri) || labeledFeed) {
            val directory = sameNewsSite(uri, page) && !explicitExtension(uri)
            visible[uri] = NativeNewsDiscoveredLink(uri, directory)
        }
    }
    return (advertised.values + visible.values.sortedBy { it.directory }).distinctBy { it.uri }
}

/** Only used when no declared/visible valid feed was found. The homepage can
 * advertise feeds for supplied article/subsection URLs. Never crawl a site. */
internal fun nativeNewsFallbackLinks(page: URI): List<NativeNewsDiscoveredLink> {
    val origin = URI(page.scheme, null, page.host, page.port, "/", null, null)
    val locale = page.path.orEmpty().split('/').firstOrNull { it.isNotBlank() }
        ?.takeIf { it.matches(Regex("(?i)[a-z]{2}(-[a-z]{2})?")) }
    val localizedDirect = locale?.let { listOf("/$it/rss.xml", "/$it/feed.xml") }.orEmpty()
    val localizedDirectories = locale?.let { listOf("/$it/", "/$it/rss/", "/$it/feed/") }.orEmpty()
    val direct = (localizedDirect + listOf("/feed/", "/rss", "/rss.xml", "/atom.xml", "/feed.xml", "/index.xml"))
        .map { NativeNewsDiscoveredLink(origin.resolve(it), it.endsWith("/") || it == "/rss") }
    val directories = (localizedDirectories + listOf("/", "/info/rss/", "/rss/", "/feeds/"))
        .map { NativeNewsDiscoveredLink(origin.resolve(it), true) }
    return (direct + directories).distinctBy { it.uri }.filter { it.uri != page }
}
