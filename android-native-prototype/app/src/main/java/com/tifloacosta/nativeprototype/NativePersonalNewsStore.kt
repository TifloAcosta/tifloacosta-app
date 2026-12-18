package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import android.util.Xml
import androidx.core.text.HtmlCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.safety.Safelist
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale

internal data class NativeNewsSource(
    val url: String, val title: String, val folder: String = "", val enabled: Boolean = true
)

internal data class NativeNewsArticle(
    val id: String, val title: String, val url: String, val body: String, val published: Long,
    val html: String = ""
)

internal data class NativePersonalFeed(val title: String, val articles: List<NativeNewsArticle>)

private data class NewsResponse(val url: URI, val body: String)
private const val NEWS_RESPONSE_LIMIT = 2_000_000

internal fun newsWebUri(value: String, base: URI? = null): URI? = runCatching {
    val parsed = URI(value.trim())
    val url = base?.resolve(parsed) ?: parsed
    require(url.scheme?.lowercase() in setOf("https", "http") && !url.host.isNullOrBlank() &&
        url.rawUserInfo == null)
    url
}.getOrNull()

private suspend fun fetchNewsDocument(
    requested: URI, discovery: NativeNewsDiscoveryBudget? = null
): NewsResponse = withContext(Dispatchers.IO) {
    var url = requested
    var secured = url.scheme.equals("https", true)
    repeat(6) {
        coroutineContext.ensureActive()
        if (discovery != null) {
            discovery.beginRequest()
            checkPublicNewsDestination(url)
        }
        val connection = url.toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            val timeout = discovery?.remainingMillis()?.coerceAtMost(5_000) ?: 12_000
            connection.connectTimeout = timeout
            connection.readTimeout = timeout
            connection.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/feed+json, application/xml, text/html")
            when (connection.responseCode) {
                301, 302, 303, 307, 308 -> {
                    val location = checkNotNull(connection.getHeaderField("Location"))
                    val next = checkNotNull(newsWebUri(location, url))
                    require(!secured || next.scheme.equals("https", true))
                    secured = secured || next.scheme.equals("https", true)
                    url = next
                }
                in 200..299 -> return@withContext connection.inputStream.use { input ->
                    val bytes = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        coroutineContext.ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        val responseLimit = if (discovery == null) NEWS_RESPONSE_LIMIT else 8 * 1024 * 1024
                        if (bytes.size() + size > responseLimit) {
                            if (discovery != null) throw NativeNewsDiscoveryLimit()
                            error("News response exceeds limit")
                        }
                        discovery?.received(size)
                        bytes.write(buffer, 0, size)
                    }
                    val charset = connection.contentType?.substringAfter("charset=", "")?.substringBefore(';')
                        ?.trim()?.trim('"')?.takeIf { it.isNotBlank() }
                    val encoding = runCatching { charset?.let { java.nio.charset.Charset.forName(it) } }
                        .getOrNull() ?: Charsets.UTF_8
                    NewsResponse(url, bytes.toByteArray().toString(encoding).trimStart('\uFEFF'))
                }
                else -> throw NativeNewsHttpFailure(connection.responseCode)
            }
        } finally {
            connection.disconnect()
        }
    }
    error("Too many feed redirects")
}

private fun newsDigest(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

private fun newsPlainText(value: String): String =
    HtmlCompat.fromHtml(value, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()

private fun newsPublished(value: String): Long {
    for (pattern in listOf("EEE, dd MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd")) {
        val parser = SimpleDateFormat(pattern, Locale.US)
        parser.isLenient = false
        val parsed = runCatching { parser.parse(value.trim()) }.getOrNull()
        if (parsed != null) return parsed.time
    }
    return 0
}

internal data class NativeNewsDirectorySource(val title: String, val url: String, val topics: List<String>)

private fun newsSearchText(value: String): String = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

internal fun searchNewsDirectory(context: Context, query: String): List<NativeNewsDirectorySource> {
    val terms = newsSearchText(query).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
    if (terms.isEmpty()) return emptyList()
    val data = context.assets.open("personal-news-directory.json").bufferedReader().use { JSONArray(it.readText()) }
    return (0 until data.length()).mapNotNull { index ->
        val item = data.optJSONObject(index) ?: return@mapNotNull null
        val title = item.optString("title")
        val url = item.optString("url")
        val categories = item.optJSONArray("topics") ?: JSONArray()
        val topics = (0 until categories.length()).map { categories.optString(it) }
        val text = newsSearchText((listOf(title, url) + topics).joinToString(" "))
        if (newsWebUri(url) == null || !terms.all { it in text }) null
        else NativeNewsDirectorySource(title, url, topics)
    }.distinctBy { it.url }.take(30)
}

internal fun semanticNewsHtml(html: String, base: String): String {
    val document = Jsoup.parseBodyFragment(html, base)
    document.select("script, style, form, iframe, object, embed, video, audio, noscript, nav, [hidden], [aria-hidden=true]").remove()
    document.select("img").forEach { image ->
        val alt = image.attr("alt").trim()
        if (alt.isEmpty()) image.remove()
        else image.replaceWith(Element("span").text(alt))
    }
    val allowed = Safelist.basic().addTags(
        "article", "section", "main", "h1", "h2", "h3", "h4", "h5", "h6", "figure", "figcaption",
        "table", "caption", "thead", "tbody", "tfoot", "tr", "th", "td", "dl", "dt", "dd"
    ).addAttributes(":all", "lang", "dir")
        .addAttributes("th", "scope", "colspan", "rowspan")
        .addAttributes("td", "colspan", "rowspan")
        .addProtocols("a", "href", "https", "http", "mailto")
    return Jsoup.clean(document.body().html(), base, allowed)
}

internal fun newsReaderDocument(title: String, language: String, body: String): String {
    val heading = org.jsoup.nodes.Entities.escape(title)
    val lang = org.jsoup.nodes.Entities.escape(language)
    return "<!doctype html><html lang=\"$lang\"><head><meta charset=\"utf-8\">" +
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>$heading</title>" +
        "</head><body><main>$body</main></body></html>"
}

internal data class NativeNewsFullArticle(val base: String, val html: String)

internal suspend fun fetchFullNewsArticle(address: String): NativeNewsFullArticle =
    withContext(Dispatchers.IO) {
        val response = fetchNewsDocument(checkNotNull(newsWebUri(address)))
        val base = response.url.toASCIIString()
        val document = Jsoup.parse(response.body, base)
        val restricted = document.select("meta[itemprop=isAccessibleForFree], [itemprop=isAccessibleForFree]")
            .any { it.attr("content").equals("false", ignoreCase = true) ||
                it.text().trim().equals("false", ignoreCase = true) }
        val structuredRestriction = Regex(""""isAccessibleForFree"\\s*:\\s*(false|"false")""", RegexOption.IGNORE_CASE)
        require(!restricted && document.select("script[type=application/ld+json]").none {
            structuredRestriction.containsMatchIn(it.data())
        })
        document.select("nav, aside, footer, form, [role=navigation], [hidden], [aria-hidden=true]").remove()
        fun readable(selector: String): Element? = document.select(selector).toList().filter {
            it.select("p").isNotEmpty()
        }.maxByOrNull { element ->
            val textLength = element.select("p").sumOf { it.text().length }
            val linkLength = element.select("a").sumOf { it.text().length }
            textLength - linkLength
        }
        val candidate = readable("[itemprop=articleBody]") ?: readable("article")
            ?: readable("main, [role=main]") ?: error("No readable article")
        val html = semanticNewsHtml(candidate.html(), base)
        require(newsPlainText(html).length >= 120)
        NativeNewsFullArticle(base, html)
    }

private fun newsArticle(source: String, base: URI, key: String, title: String, link: String,
                        body: String, published: String): NativeNewsArticle? {
    val name = newsPlainText(title).take(300)
    val address = if (link.isBlank()) "" else newsWebUri(link, base)?.toASCIIString().orEmpty()
    val content = newsPlainText(body).take(24_000)
    val semantic = if ('<' in body && body.length <= 48_000) semanticNewsHtml(body, base.toASCIIString()) else ""
    if (name.isBlank() && content.isBlank()) return null
    return NativeNewsArticle(newsDigest(source + "\n" + key.ifBlank {
        address.ifBlank { name + "\n" + content }
    }), name.ifBlank { content.lineSequence().first().take(120) },
        address, content, newsPublished(published), semantic)
}

private fun parseJsonNews(response: NewsResponse, source: String): NativePersonalFeed {
    val json = JSONObject(response.body)
    require(json.optString("version").startsWith("https://jsonfeed.org/version/"))
    val items = json.getJSONArray("items")
    val articles = (0 until items.length()).mapNotNull { index ->
        val item = items.optJSONObject(index) ?: return@mapNotNull null
        newsArticle(source, response.url, item.optString("id"), item.optString("title"),
            item.optString("url").ifBlank { item.optString("external_url") },
            item.optString("content_html").ifBlank {
                item.optString("content_text").takeIf { it.isNotBlank() }?.let(android.text.TextUtils::htmlEncode)
                    ?: item.optString("summary")
            }, item.optString("date_published"))
    }
    return NativePersonalFeed(json.optString("title"), articles.distinctBy { it.id })
}

private fun XmlPullParser.newsText(): String {
    val parent = depth
    val result = StringBuilder()
    while (true) {
        when (next()) {
            XmlPullParser.END_DOCUMENT -> error("Incomplete feed")
            XmlPullParser.END_TAG -> if (depth == parent) return result.toString().trim()
            XmlPullParser.TEXT -> if (result.length < 48_000) {
                result.append(text.orEmpty().take(48_000 - result.length))
            }
        }
    }
}

private fun parseXmlNews(response: NewsResponse, source: String): NativePersonalFeed {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    parser.setInput(response.body.reader())
    parser.nextTag()
    val root = parser.name.lowercase()
    require(root in setOf("rss", "rdf", "feed"))
    val atom = root == "feed"
    var channelFound = atom
    var title = ""
    var itemDepth = 0
    var itemId = ""
    var itemName = ""
    var itemUrl = ""
    var itemBody = ""
    var itemDate = ""
    val articles = mutableListOf<NativeNewsArticle>()
    var event = parser.next()
    while (event != XmlPullParser.END_DOCUMENT) {
        if (event == XmlPullParser.START_TAG) {
            val name = parser.name
            when {
                itemDepth == 0 && name == "channel" && parser.depth == 2 -> channelFound = true
                itemDepth == 0 && name == (if (atom) "entry" else "item") && parser.depth in 2..3 -> {
                    itemDepth = parser.depth
                    itemId = ""
                    itemName = ""
                    itemUrl = ""
                    itemBody = ""
                    itemDate = ""
                }
                itemDepth > 0 && parser.depth == itemDepth + 1 -> when (name) {
                    "title" -> itemName = parser.newsText()
                    "guid", "id" -> itemId = parser.newsText()
                    "link" -> if (atom) {
                        val relation = parser.getAttributeValue(null, "rel")
                        if ((relation == null || relation == "alternate") && itemUrl.isBlank()) {
                            itemUrl = parser.getAttributeValue(null, "href").orEmpty()
                        }
                    } else itemUrl = parser.newsText()
                    "description", "summary" -> if (itemBody.isBlank()) itemBody = parser.newsText()
                    "encoded", "content" -> itemBody = parser.newsText().ifBlank { itemBody }
                    "pubDate", "published", "date" -> itemDate = parser.newsText()
                    "updated" -> { if (itemDate.isBlank()) itemDate = parser.newsText() }
                    else -> Unit
                }
                itemDepth == 0 && channelFound && name == "title" && title.isBlank()
                    && parser.depth == (if (atom) 2 else 3) -> title = parser.newsText()
            }
        } else if (event == XmlPullParser.END_TAG && itemDepth > 0 && parser.depth == itemDepth) {
            newsArticle(source, response.url, itemId, itemName, itemUrl, itemBody, itemDate)?.let(articles::add)
            itemDepth = 0
        }
        event = parser.next()
    }
    require(channelFound)
    return NativePersonalFeed(newsPlainText(title).take(200), articles.distinctBy { it.id })
}

private fun parseNews(response: NewsResponse, source: String): NativePersonalFeed =
    if (response.body.trimStart().startsWith("{")) parseJsonNews(response, source)
    else parseXmlNews(response, source)

internal fun newsSourceAddress(address:String):URI? {
    val value=address.trim()
    return newsWebUri(value) ?: if(value.matches(Regex("""^[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?::[0-9]+)?(?:/.*)?$""")))
        newsWebUri("https://"+value) else null
}

internal data class NativeNewsDiscoveryResult(
    val candidates: List<Pair<NativeNewsSource, NativePersonalFeed>>,
    val incomplete: Boolean
)

internal suspend fun discoverNewsSources(address: String): NativeNewsDiscoveryResult =
    withContext(Dispatchers.IO) {
        val requested = newsSourceAddress(address)
            ?: throw NativeNewsDiscoveryException(NativeNewsDiscoveryFailure.INVALID_ADDRESS)
        val budget = NativeNewsDiscoveryBudget()
        val response = try { fetchNewsDocument(requested, budget) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: NativeNewsHttpFailure) {
            throw NativeNewsDiscoveryException(if (e.status in setOf(401,403,429))
                NativeNewsDiscoveryFailure.RESTRICTED else NativeNewsDiscoveryFailure.UNREACHABLE)
        }
        catch (e: NativeNewsUnsafeDestination) {
            throw NativeNewsDiscoveryException(NativeNewsDiscoveryFailure.RESTRICTED)
        }
        catch (e: NativeNewsDiscoveryLimit) {
            throw NativeNewsDiscoveryException(NativeNewsDiscoveryFailure.INCOMPLETE)
        }
        catch (_: Exception) {
            coroutineContext.ensureActive()
            throw NativeNewsDiscoveryException(NativeNewsDiscoveryFailure.UNREACHABLE)
        }

        fun validate(document: NewsResponse): Pair<NativeNewsSource, NativePersonalFeed>? = try {
            val canonical = document.url.toASCIIString().substringBefore('#')
            val feed = parseNews(document, canonical)
            NativeNewsSource(canonical, feed.title.ifBlank { document.url.host ?: canonical }) to feed
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { coroutineContext.ensureActive(); null }

        validate(response)?.let { return@withContext NativeNewsDiscoveryResult(listOf(it), false) }

        val found = linkedMapOf<String, Pair<NativeNewsSource, NativePersonalFeed>>()
        val checked = mutableSetOf(requested, response.url)
        val scheduled = mutableSetOf<URI>()
        val pending = ArrayDeque<Pair<NativeNewsDiscoveredLink, Int>>()
        var incomplete = false
        var limitReached = false

        fun enqueue(links: List<NativeNewsDiscoveredLink>, depth: Int) {
            for (link in links) {
                if (link.uri in checked || link.uri in scheduled) continue
                if (response.url.scheme.equals("https", true) && !link.uri.scheme.equals("https", true)) continue
                // Keep queue memory bounded as well as requests. A very large
                // publisher directory can still be searched via a direct URL.
                if (scheduled.size >= 64) { incomplete = true; break }
                scheduled.add(link.uri)
                pending.addLast(link to depth)
            }
        }

        suspend fun inspectPending() {
            while (pending.isNotEmpty() && !limitReached) {
                coroutineContext.ensureActive()
                val (link, depth) = pending.removeFirst()
                if (!checked.add(link.uri)) continue
                try {
                    val document = fetchNewsDocument(link.uri, budget)
                    checked.add(document.url)
                    val value = validate(document)
                    if (value != null) {
                        found.putIfAbsent(value.first.url, value)
                    } else if (depth > 0 && link.directory && sameNewsSite(document.url, response.url)) {
                        enqueue(nativeNewsDiscoveredLinks(document.body, document.url), depth - 1)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: NativeNewsDiscoveryLimit) {
                    incomplete = true
                    limitReached = true
                }
                catch (e: NativeNewsHttpFailure) {
                    if (e.status !in setOf(404,410)) incomplete = true
                }
                catch (_: Exception) {
                    coroutineContext.ensureActive()
                    incomplete = true
                }
            }
        }

        enqueue(nativeNewsDiscoveredLinks(response.body, response.url), 1)
        inspectPending()
        if (found.isEmpty() && !limitReached) {
            enqueue(nativeNewsFallbackLinks(response.url), 1)
            inspectPending()
        }
        if (found.isEmpty()) throw NativeNewsDiscoveryException(
            if (incomplete) NativeNewsDiscoveryFailure.INCOMPLETE else NativeNewsDiscoveryFailure.NO_COMPATIBLE
        )
        NativeNewsDiscoveryResult(found.values.toList(), incomplete)
    }

internal suspend fun resolveNewsCandidates(address: String): List<Pair<NativeNewsSource, NativePersonalFeed>> =
    discoverNewsSources(address).candidates

internal suspend fun resolveNewsSource(address: String): Pair<NativeNewsSource, NativePersonalFeed> =
    resolveNewsCandidates(address).single()

internal suspend fun refreshNewsSource(source: NativeNewsSource): NativePersonalFeed =
    withContext(Dispatchers.IO) {
        val response = fetchNewsDocument(checkNotNull(newsWebUri(source.url)))
        parseNews(response, source.url)
    }

internal class NativePersonalNewsStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("native-personal-news-v1", Context.MODE_PRIVATE)

    fun sources(): List<NativeNewsSource> {
        val rows = JSONArray(prefs.getString("sources", "[]"))
        return (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val url = row.optString("url")
            if (newsWebUri(url) == null) null else NativeNewsSource(
                url, row.optString("title"), row.optString("folder"), row.optBoolean("enabled", true)
            )
        }
    }

    private fun saveSources(sources: List<NativeNewsSource>) {
        val rows = JSONArray()
        sources.forEach { rows.put(JSONObject().put("url", it.url).put("title", it.title)
            .put("folder", it.folder).put("enabled", it.enabled)) }
        check(prefs.edit().putString("sources", rows.toString()).commit())
    }

    fun add(source: NativeNewsSource, feed: NativePersonalFeed): Boolean = synchronized(sourceLock) {
        val existing = sources()
        if (existing.any { it.url == source.url }) return@synchronized false
        cache(source, feed)
        saveSources(existing + source)
        true
    }

    fun update(source: NativeNewsSource) = synchronized(sourceLock) {
        saveSources(sources().map { if (it.url == source.url) source else it })
    }

    fun remove(source: NativeNewsSource) = synchronized(sourceLock) {
        val articles = cached(source)
        saveSources(sources().filterNot { it.url == source.url })
        file(source).delete()
        articles.forEach { articleFile(it).delete() }
    }

    fun importOpml(document: Uri): Int {
        val imported = linkedMapOf<String, NativeNewsSource>()
        val input = checkNotNull(app.contentResolver.openInputStream(document))
        input.use { stream ->
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                require(bytes.size() + count <= NEWS_RESPONSE_LIMIT)
                bytes.write(buffer, 0, count)
            }
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            parser.setInput(bytes.toByteArray().inputStream(), null)
            parser.nextTag()
            require(parser.name == "opml")
            val folders = linkedMapOf<Int, String>()
            var event = parser.next()
            while (event != XmlPullParser.END_DOCUMENT) {
                if (parser.name == "outline") {
                    if (event == XmlPullParser.END_TAG) folders.remove(parser.depth)
                    if (event == XmlPullParser.START_TAG) {
                        val raw = parser.getAttributeValue(null, "xmlUrl").orEmpty().trim()
                        val title = parser.getAttributeValue(null, "text")
                            ?: parser.getAttributeValue(null, "title").orEmpty()
                        val url = raw.takeIf { it.isNotBlank() }?.let { newsWebUri(it)?.toASCIIString() }
                        if (raw.isEmpty() && title.isNotBlank()) folders[parser.depth] = title
                        if (url != null && url !in imported) {
                            imported[url] = NativeNewsSource(
                                url, title.trim().ifBlank { url }.take(200),
                                folders.values.joinToString(" / ").take(80)
                            )
                        }
                    }
                }
                event = parser.next()
            }
        }
        synchronized(sourceLock) {
            val current = sources()
            val existing = current.mapTo(hashSetOf()) { it.url }
            val added = imported.values.filterNot { it.url in existing }
            if (added.isNotEmpty()) saveSources(current + added)
            return added.size
        }
    }

    fun exportOpml(document: Uri) {
        val groups = sources().groupBy { it.folder }
        val output = checkNotNull(app.contentResolver.openOutputStream(document, "wt"))
        output.use { stream ->
            val xml = Xml.newSerializer()
            xml.setOutput(stream, "UTF-8")
            xml.startDocument("UTF-8", true)
            xml.startTag(null, "opml").attribute(null, "version", "2.0")
            xml.startTag(null, "head").startTag(null, "title").text("TifloAcosta")
                .endTag(null, "title").endTag(null, "head")
            xml.startTag(null, "body")
            for ((folder, sources) in groups) {
                if (folder.isNotBlank()) xml.startTag(null, "outline").attribute(null, "text", folder)
                for (source in sources) {
                    xml.startTag(null, "outline").attribute(null, "type", "rss")
                        .attribute(null, "text", source.title).attribute(null, "xmlUrl", source.url)
                        .endTag(null, "outline")
                }
                if (folder.isNotBlank()) xml.endTag(null, "outline")
            }
            xml.endTag(null, "body").endTag(null, "opml")
            xml.endDocument()
        }
    }

    fun readIds(): Set<String> = prefs.getStringSet("read", emptySet()).orEmpty().toSet()
    fun favoriteIds(): Set<String> = prefs.getStringSet("favorites", emptySet()).orEmpty().toSet()

    fun setRead(id: String, read: Boolean) = synchronized(sourceLock) {
        val current = readIds()
        prefs.edit().putStringSet("read", if (read) current + id else current - id).apply()
    }

    fun toggleFavorite(id: String) = synchronized(sourceLock) {
        val current = favoriteIds()
        prefs.edit().putStringSet("favorites", if (id in current) current - id else current + id).apply()
    }

    private fun file(source: NativeNewsSource): AtomicFile =
        AtomicFile(File(app.filesDir, "personal-feed-" + newsDigest(source.url) + ".json"))

    private fun articleFile(article: NativeNewsArticle): AtomicFile =
        AtomicFile(File(app.filesDir, "personal-article-" + article.id + ".json"))

    fun saveFullArticle(article: NativeNewsArticle, content: NativeNewsFullArticle) {
        val target = articleFile(article)
        val output = target.startWrite()
        try {
            val payload = JSONObject().put("base", content.base).put("html", content.html)
            output.write(payload.toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(output)
        } catch (error: Exception) {
            target.failWrite(output)
            throw error
        }
    }

    fun savedFullArticle(article: NativeNewsArticle): NativeNewsFullArticle? = runCatching {
        val data = JSONObject(articleFile(article).readFully().toString(Charsets.UTF_8))
        NativeNewsFullArticle(data.getString("base"), data.getString("html"))
    }.getOrNull()

    fun cache(source: NativeNewsSource, feed: NativePersonalFeed) = synchronized(sourceLock) {
        val previous = cached(source)
        val favorites = favoriteIds()
        val latest = feed.articles.associateBy { it.id }
        val preserved = previous.filter {
            it.id !in latest && (it.id in favorites || articleFile(it).baseFile.exists())
        }
        val rows = JSONArray()
        (feed.articles + preserved).forEach {
            rows.put(JSONObject().put("id", it.id).put("title", it.title).put("url", it.url)
                .put("body", it.body).put("published", it.published).put("html", it.html))
        }
        val cacheFile = file(source)
        val stream = cacheFile.startWrite()
        try {
            stream.write(rows.toString().toByteArray(Charsets.UTF_8))
            cacheFile.finishWrite(stream)
        } catch (error: Exception) {
            cacheFile.failWrite(stream)
            throw error
        }
    }

    fun cached(source: NativeNewsSource): List<NativeNewsArticle> = runCatching {
        val rows = JSONArray(file(source).readFully().toString(Charsets.UTF_8))
        (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            NativeNewsArticle(row.getString("id"), row.getString("title"),
                row.getString("url"), row.getString("body"), row.optLong("published"), row.optString("html"))
        }
    }.getOrDefault(emptyList())

    private companion object {
        val sourceLock = Any()
    }
}
