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
    val id: String, val title: String, val url: String, val body: String, val published: Long
)

internal data class NativePersonalFeed(val title: String, val articles: List<NativeNewsArticle>)

private data class NewsResponse(val url: URI, val body: String)
private const val NEWS_RESPONSE_LIMIT = 2_000_000

private fun newsWebUri(value: String, base: URI? = null): URI? = runCatching {
    val parsed = URI(value.trim())
    val url = base?.resolve(parsed) ?: parsed
    require(url.scheme?.lowercase() in setOf("https", "http") && !url.host.isNullOrBlank() &&
        url.rawUserInfo == null)
    url
}.getOrNull()

private suspend fun fetchNewsDocument(requested: URI): NewsResponse = withContext(Dispatchers.IO) {
    var url = requested
    var secured = url.scheme.equals("https", true)
    repeat(6) {
        coroutineContext.ensureActive()
        val connection = url.toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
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
                        require(bytes.size() + size <= NEWS_RESPONSE_LIMIT)
                        bytes.write(buffer, 0, size)
                    }
                    val charset = connection.contentType?.substringAfter("charset=", "")?.substringBefore(';')
                        ?.trim()?.trim('"')?.takeIf { it.isNotBlank() }
                    val encoding = runCatching { charset?.let { java.nio.charset.Charset.forName(it) } }
                        .getOrNull() ?: Charsets.UTF_8
                    NewsResponse(url, bytes.toByteArray().toString(encoding).trimStart('\uFEFF'))
                }
                else -> error("Feed request failed")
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

private fun newsArticle(source: String, base: URI, key: String, title: String, link: String,
                        body: String, published: String): NativeNewsArticle? {
    val name = newsPlainText(title).take(300)
    val address = if (link.isBlank()) "" else newsWebUri(link, base)?.toASCIIString().orEmpty()
    val content = newsPlainText(body).take(24_000)
    if (name.isBlank() && content.isBlank()) return null
    return NativeNewsArticle(newsDigest(source + "\n" + key.ifBlank {
        address.ifBlank { name + "\n" + content }
    }), name.ifBlank { content.lineSequence().first().take(120) },
        address, content, newsPublished(published))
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

private fun discoverNewsLinks(response: NewsResponse): Sequence<URI> {
    val tag = Regex("""<link\b[^>]*>""", RegexOption.IGNORE_CASE)
    val attribute = Regex("""([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
    return tag.findAll(response.body).mapNotNull { match ->
        val fields = attribute.findAll(match.value).associate {
            it.groupValues[1].lowercase() to it.groupValues.drop(2).firstOrNull(String::isNotEmpty).orEmpty()
        }
        val rel = fields["rel"].orEmpty().lowercase().split(Regex("\\s+"))
        val type = fields["type"].orEmpty().substringBefore(';').lowercase()
        if ("alternate" in rel && type in setOf("application/rss+xml", "application/atom+xml", "application/feed+json")) {
            fields["href"]?.let { newsWebUri(newsPlainText(it), response.url) }
        } else null
    }.distinct()
}

internal suspend fun resolveNewsSource(address: String): Pair<NativeNewsSource, NativePersonalFeed> =
    withContext(Dispatchers.IO) {
        val requested = checkNotNull(newsWebUri(address))
        val response = fetchNewsDocument(requested)
        val candidates = sequenceOf(response.url) + discoverNewsLinks(response).filter { it != response.url }.take(6)
        for (candidate in candidates) {
            coroutineContext.ensureActive()
            try {
                val document = if (candidate == response.url) response else fetchNewsDocument(candidate)
                val canonical = document.url.toASCIIString()
                val feed = parseNews(document, canonical)
                val title = feed.title.ifBlank { document.url.host ?: canonical }
                return@withContext NativeNewsSource(canonical, title) to feed
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // A web page can advertise more than one candidate feed.
            }
        }
        error("No supported feed found")
    }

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
        saveSources(sources().filterNot { it.url == source.url })
        file(source).delete()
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

    fun cache(source: NativeNewsSource, feed: NativePersonalFeed) = synchronized(sourceLock) {
        val previous = cached(source)
        val favorites = favoriteIds()
        val latest = feed.articles.associateBy { it.id }
        val preserved = previous.filter { it.id in favorites && it.id !in latest }
        val rows = JSONArray()
        (feed.articles + preserved).forEach {
            rows.put(JSONObject().put("id", it.id).put("title", it.title).put("url", it.url)
                .put("body", it.body).put("published", it.published))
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
                row.getString("url"), row.getString("body"), row.optLong("published"))
        }
    }.getOrDefault(emptyList())

    private companion object {
        val sourceLock = Any()
    }
}
