package com.tifloacosta.nativeprototype

import android.app.DownloadManager
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.util.Xml
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL

private fun limitedResponse(url: String, post: JSONObject? = null): String {
    val connection = (URL(url).openConnection() as HttpURLConnection)
    connection.connectTimeout = 12000
    connection.readTimeout = 12000
    connection.instanceFollowRedirects = false
    connection.setRequestProperty("Accept", "application/json, application/xml, text/xml")
    if (post != null) {
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(post.toString().toByteArray()) }
    }
    return try {
        check(connection.responseCode in 200..299) { "Servicio no disponible" }
        connection.inputStream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                require(total <= 2_000_000) { "Respuesta demasiado grande" }
                out.write(buffer, 0, n)
            }
            out.toString("UTF-8")
        }
    } finally { connection.disconnect() }
}

data class NativeDownloadItem(val name: String, val url: String, val source: String)

/** The existing remote analyzer remains an explicit page-search action only. */
internal suspend fun nativeAnalyzeDownloadPage(url: String): List<NativeDownloadItem> = withContext(Dispatchers.IO) {
    val target=NativeLinkLogic.target(url)
    require(!target.google)
    checkPublicNewsDestination(target.original)
    val payload=JSONObject(limitedResponse("https://download.tifloacosta.com/analyze",
        JSONObject().put("url",target.original.toASCIIString())))
    val list=payload.optJSONArray("items")
    (0 until minOf(list?.length() ?: 0,50)).mapNotNull { i ->
        val o=list?.optJSONObject(i) ?: return@mapNotNull null
        val address=o.optString("url")
        val item=runCatching { NativeLinkLogic.target(address) }.getOrNull() ?: return@mapNotNull null
        NativeDownloadItem(o.optString("name","Archivo").take(180),item.original.toASCIIString(),o.optString("source"))
    }.distinctBy { it.url }
}

data class NativeSound(val name: String, val page: String, val preview: String)

@Composable
fun NativeSoundSearchScreen(english: Boolean) {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    fun label(key: String, count: Int? = null) = NativeSoundStrings.get(uiLanguage, key, count)
    val scope = rememberCoroutineScope()
    var term by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<NativeSound>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf(0) }
    val categories = listOf(
        "" to label("all"),
        "ringtones" to label("ringtones"),
        "notifications" to label("notifications"),
        "alarms" to label("alarms"),
        "phones" to label("phones"),
        "technology" to label("technology"),
        "nature" to label("nature"),
        "animals" to label("animals"),
        "ambience" to label("ambience"),
        "funny" to label("funny"),
        "games" to label("games")
    )
    var preview by remember { mutableStateOf<MediaPlayer?>(null) }
    val previewLease = remember {
        NativePlaybackArbiter.Lease(NativePlaybackArbiter.Source.PREVIEW) {
            preview?.let { runCatching { it.release() } }
            preview = null
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            NativePlaybackOwner.arbiter.release(previewLease)
            preview?.let { runCatching { it.release() } }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderAdjustableChoice(label("category"),
            categories.map { it.second }, category) { category = it }

        OutlinedTextField(term, { term = it.take(120) }, modifier = Modifier.fillMaxWidth(),
            label = { Text(label("query")) })
        Button(enabled = !busy && term.trim().length >= 2, onClick = {
            busy = true
            scope.launch {
                try {
                    val found = withContext(Dispatchers.IO) {
                        val id = categories[category].first
                        val body = JSONObject().put("query", term.trim())
                            .put("category", id).put("page", 1)
                        val response = JSONObject(limitedResponse(
                            "https://download.tifloacosta.com/sounds/search", body))
                        if (response.optString("status") != "ok") throw IllegalStateException()
                        val items = response.optJSONArray("items")
                        (0 until (items?.length() ?: 0)).mapNotNull { i ->
                            val item = items?.optJSONObject(i) ?: return@mapNotNull null
                            val name = item.optString("name")
                            if (name.isBlank()) null
                            else NativeSound(name, item.optString("pageUrl"), item.optString("previewUrl"))
                        }
                    }
                    results = found
                    status = label("found", found.size)
                } catch (_: Exception) {
                    status = label("unavailable")
                } finally { busy = false }
            }
        }) { Text(label("search")) }
        Text(status)
        listOf(
            "Mixkit" to "https://mixkit.co/free-sound-effects/",
            "Pixabay" to "https://pixabay.com/sound-effects/"
        ).forEach { (title, link) ->
            TextButton(onClick = { nativeExternal(context, link) }) { Text(title) }
        }
        LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
            items(results) { sound ->
                if (MediaLogic.validWebUrl(sound.preview)) {
                    Button(modifier = Modifier.fillMaxWidth(), onClick = {
                        NativePlaybackOwner.arbiter.claim(previewLease)
                        preview?.let { runCatching { it.release() } }
                        val player = MediaPlayer()
                        preview = player
                        runCatching {
                            player.setDataSource(sound.preview)
                            player.setOnPreparedListener {
                                if (preview === it && NativePlaybackOwner.arbiter.owns(previewLease)) it.start()
                            }
                            player.setOnCompletionListener {
                                if (preview === it) {
                                    NativePlaybackOwner.arbiter.release(previewLease)
                                    preview = null
                                    it.release()
                                }
                            }
                            player.setOnErrorListener { failed, _, _ ->
                                if (preview === failed) {
                                    NativePlaybackOwner.arbiter.release(previewLease)
                                    preview = null
                                    failed.release()
                                }
                                true
                            }
                            player.prepareAsync()
                        }.onFailure {
                            NativePlaybackOwner.arbiter.release(previewLease)
                            runCatching { player.release() }; preview = null
                        }
                    }) { Text(label("listen") + sound.name) }
                }
                if (MediaLogic.validWebUrl(sound.page)) {
                    OutlinedButton(modifier = Modifier.fillMaxWidth(),
                        onClick = { nativeExternal(context, sound.page) }) {
                        Text(sound.name)
                    }
                } else Text(sound.name)
            }
        }
    }
}

data class NativeEpisode(
    val title: String, val url: String, val details: NativePodcastDetails? = null,
    val publishedAt: Long = 0
)

private fun podcastPublishedAt(value: String): Long {
    for (pattern in listOf("EEE, dd MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z")) {
        val parser = java.text.SimpleDateFormat(pattern, java.util.Locale.US)
        parser.isLenient = false
        val parsed = runCatching { parser.parse(value.trim()) }.getOrNull()
        if (parsed != null) return parsed.time
    }
    return 0
}

data class NativePodcastDetails(val notes: String, val chapters: String, val transcript: String, val transcriptType: String)

private const val PODCAST_NAMESPACE = "https://podcastindex.org/namespace/1.0"
private const val PODCAST_LEGACY_NAMESPACE = "https://github.com/Podcastindex-org/podcast-namespace/blob/main/docs/1.0.md"

private fun podcastDetailsUrl(value: String?): String {
    val address = value?.trim().orEmpty()
    val uri = runCatching { java.net.URI(address) }.getOrNull() ?: return ""
    return address.takeIf {
        uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() &&
            uri.rawUserInfo == null && uri.rawFragment == null
    }.orEmpty()
}

private data class NativePodcastChapter(val millis: Int, val title: String)

private fun loadPodcastChapters(url: String): List<NativePodcastChapter> {
    require(podcastDetailsUrl(url).isNotEmpty())
    val entries = JSONObject(limitedResponse(url)).getJSONArray("chapters")
    return (0 until entries.length()).mapNotNull { index ->
        val entry = entries.optJSONObject(index) ?: return@mapNotNull null
        val time = entry.optDouble("startTime", -1.0) * 1_000
        val title = entry.optString("title").trim()
        if (!time.isFinite() || time < 0 || time > Int.MAX_VALUE || title.isBlank()) null
        else NativePodcastChapter(time.toInt(), title)
    }.distinctBy { it.millis }.sortedBy { it.millis }
}

private fun loadPodcastTranscript(url: String, type: String): String {
    require(podcastDetailsUrl(url).isNotEmpty())
    val raw = limitedResponse(url)
    return when (type) {
        "text/plain" -> raw.trim()
        "text/html" -> androidx.core.text.HtmlCompat.fromHtml(raw, androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
        "text/vtt", "application/x-subrip" -> raw.replace("\r\n", "\n").split(Regex("\\n\\s*\\n"))
            .mapNotNull { block ->
                val lines = block.lines()
                val timing = lines.indexOfFirst { "-->" in it }
                if (timing < 0) null else lines.drop(timing + 1).joinToString(" ")
                    .replace(Regex("<[^>]+>"), "").trim().takeIf { it.isNotBlank() }
            }.joinToString("\n\n")
        "application/json" -> {
            val entries = JSONObject(raw).getJSONArray("segments")
            (0 until entries.length()).mapNotNull { entries.optJSONObject(it)?.optString("body") }
                .filter { it.isNotBlank() }.joinToString("\n\n")
        }
        else -> error("Unsupported podcast transcript format")
    }.also { require(it.isNotBlank()) }
}


private data class NativePodcastFeed(val title: String, val episodes: List<NativeEpisode>)

private fun podcastFeedFromRss(xml: String): NativePodcastFeed {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    parser.setInput(xml.reader())
    parser.nextTag()
    require(parser.name == "rss" && parser.namespace.isNullOrEmpty())
    var channelFound = false
    var channelDepth = 0
    var channelTitle = ""
    var itemDepth = 0
    var title = ""
    var url = ""
    var notes = ""
    var publishedAt = 0L
    var chapters = ""
    var transcript = ""
    var transcriptType = ""
    val episodes = mutableListOf<NativeEpisode>()
    var event = parser.next()
    while (event != XmlPullParser.END_DOCUMENT) {
        if (event == XmlPullParser.START_TAG && itemDepth > 0 && parser.depth == itemDepth + 1 &&
            parser.namespace in setOf(PODCAST_NAMESPACE, PODCAST_LEGACY_NAMESPACE)) {
            val address = podcastDetailsUrl(parser.getAttributeValue(null, "url"))
            if (address.isNotEmpty()) when (parser.name) {
                "chapters" -> if (chapters.isEmpty()) chapters = address
                "transcript" -> {
                    val type = parser.getAttributeValue(null, "type")?.substringBefore(';')?.lowercase().orEmpty()
                    if (transcript.isEmpty() && type in setOf("text/plain", "text/html", "text/vtt", "application/x-subrip", "application/json")) {
                        transcript = address
                        transcriptType = type
                    }
                }
            }
        } else if (parser.namespace.isNullOrEmpty() && event == XmlPullParser.START_TAG) {
            when {
                parser.name == "channel" && parser.depth == 2 -> {
                    require(!channelFound)
                    channelFound = true
                    channelDepth = parser.depth
                }
                channelDepth > 0 && parser.depth == channelDepth + 1 -> when (parser.name) {
                    "title" -> channelTitle = parser.nextText().trim().take(200)
                    "item" -> {
                        itemDepth = parser.depth
                        title = ""
                        url = ""
                        notes = ""
                        publishedAt = 0L
                        chapters = ""
                        transcript = ""
                        transcriptType = ""
                    }
                }
                itemDepth > 0 && parser.depth == itemDepth + 1 -> when (parser.name) {
                    "title" -> title = parser.nextText().trim().take(250)
                    "enclosure" -> if (url.isBlank()) url = parser.getAttributeValue(null, "url").orEmpty()
                    "pubDate" -> publishedAt = podcastPublishedAt(parser.nextText())
                    "description" -> {
                        val description = StringBuilder()
                        while (parser.next() != XmlPullParser.END_DOCUMENT) {
                            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == itemDepth + 1) break
                            if (parser.eventType == XmlPullParser.TEXT && description.length < 16_000) {
                                description.append(parser.text.orEmpty().take(16_000 - description.length))
                            }
                        }
                        notes = androidx.core.text.HtmlCompat.fromHtml(
                            description.toString(), androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT
                        ).toString().trim()
                    }
                }
            }
        } else if (event == XmlPullParser.END_TAG && parser.depth == itemDepth) {
            if (title.isNotBlank() && MediaLogic.validWebUrl(url) && episodes.size < 150) {
                val details = if (notes.isNotEmpty() || chapters.isNotEmpty() || transcript.isNotEmpty()) {
                    NativePodcastDetails(notes, chapters, transcript, transcriptType)
                } else null
                episodes.add(NativeEpisode(title, url, details, publishedAt))
            }
            itemDepth = 0
        } else if (event == XmlPullParser.END_TAG && parser.depth == channelDepth) {
            channelDepth = 0
        }
        event = parser.next()
    }
    require(channelFound)
    return NativePodcastFeed(channelTitle, episodes)
}

private data class NativePodcastSearchResult(val title: String, val creator: String, val url: String)

private fun searchPodcastDirectory(
    query: String,
    episodes: Boolean,
    country: String
): List<NativePodcastSearchResult> {
    val endpoint = Uri.parse("https://itunes.apple.com/search").buildUpon()
        .appendQueryParameter("term", query)
        .appendQueryParameter("media", "podcast")
        .appendQueryParameter("entity", if (episodes) "podcastEpisode" else "podcast")
        .appendQueryParameter("country", country)
        .appendQueryParameter("limit", "25")
        .build().toString()
    return parsePodcastDirectory(limitedResponse(endpoint), episodes)
}

private fun searchPodcastIndex(query: String): List<NativePodcastSearchResult> {
    val endpoint = Uri.parse("https://api.podcastindex.org/search").buildUpon()
        .appendQueryParameter("term", query)
        .build().toString()
    return parsePodcastDirectory(limitedResponse(endpoint), episodes = false)
}

private fun parsePodcastDirectory(json: String, episodes: Boolean): List<NativePodcastSearchResult> {
    val results = JSONObject(json).getJSONArray("results")
    val seen = hashSetOf<String>()
    return (0 until minOf(results.length(), 25)).mapNotNull { index ->
        val item = results.optJSONObject(index) ?: return@mapNotNull null
        val address = item.optString(if (episodes) "episodeUrl" else "feedUrl").trim()
        val title = item.optString(if (episodes) "trackName" else "collectionName").trim()
        if (!MediaLogic.validWebUrl(address) || title.isBlank() || !seen.add(address)) {
            return@mapNotNull null
        }
        NativePodcastSearchResult(title, item.optString(if (episodes) "collectionName" else "artistName"), address)
    }
}

private fun loadPodcastFeed(address: String): NativePodcastFeed {
    var url = java.net.URI(address)
    val secure = url.scheme.equals("https", ignoreCase = true)
    repeat(6) {
        require(url.scheme?.lowercase() in setOf("https", "http") &&
            (!secure || url.scheme.equals("https", ignoreCase = true)) &&
            !url.host.isNullOrBlank() && url.rawUserInfo == null && url.rawFragment == null)
        val connection = url.toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
            when (connection.responseCode) {
                301, 302, 303, 307, 308 -> {
                    val location = checkNotNull(connection.getHeaderField("Location"))
                    url = url.resolve(location)
                }
                in 200..299 -> return connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(out.size() + count <= 2_000_000)
                        out.write(buffer, 0, count)
                    }
                    podcastFeedFromRss(out.toString("UTF-8"))
                }
                else -> error("Podcast feed unavailable")
            }
        } finally {
            connection.disconnect()
        }
    }
    error("Too many podcast feed redirects")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NativePodcastScreen(english: Boolean, media: List<MediaItem>) {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    fun label(key: String, value: Any? = null) = NativePodcastStrings.get(uiLanguage, key, value)
    val library = remember { NativePodcastLibrary(context) }
    val downloads = remember { NativePodcastDownloads(context) }
    fun nav(key: String) = NativePodcastNavigation.text(uiLanguage,key)
    var continuous by remember { mutableStateOf(NativeStreamPlaybackService.podcastContinuous(context)) }
    var downloadWifiOnly by remember { mutableStateOf(downloads.wifiOnly) }
    var removePlayedDownloads by remember { mutableStateOf(downloads.removeAfterListening) }
    var downloadedEpisodes by remember { mutableStateOf<List<NativePodcastDownload>>(emptyList()) }
    val downloadingUrls = remember(downloadedEpisodes) { downloadedEpisodes.mapTo(hashSetOf()) { it.episode.url } }
    val downloadChanges by NativePodcastDownloads.revision.collectAsState()
    var favorites by remember { mutableStateOf(library.favorites()) }
    var followed by remember { mutableStateOf(library.subscriptions()) }
    var folderFilter by remember { mutableStateOf<String?>(null) }
    var movingSubscription by remember { mutableStateOf<NativeFollowedPodcast?>(null) }
    var folderName by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    var historyLimit by remember { mutableIntStateOf(15) }
    var resumeLimit by remember { mutableIntStateOf(15) }
    var downloadLimit by remember { mutableIntStateOf(15) }
    var showPending by remember { mutableStateOf(false) }
    val pendingRevision by NativePodcastLibrary.pendingRevision.collectAsState()
    val pendingEpisodes = remember(pendingRevision) { library.pendingEpisodes() }
    val pendingUrls = remember(pendingEpisodes) { pendingEpisodes.mapTo(hashSetOf()) { it.url } }
    var showRecent by remember { mutableStateOf(false) }
    var recentEpisodes by remember { mutableStateOf<List<NativeEpisode>>(emptyList()) }
    var recentLimit by remember { mutableIntStateOf(15) }
    var recentJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val historyRevision by NativePodcastLibrary.historyRevision.collectAsState()
    val playbackHistory = remember(historyRevision) { library.playbackHistory() }
    var speed by remember { mutableStateOf(NativeStreamPlaybackService.podcastSpeed(context)) }
    var forwardSeconds by remember { mutableIntStateOf(NativeStreamPlaybackService.podcastJumpSeconds(context, true)) }
    var backSeconds by remember { mutableIntStateOf(NativeStreamPlaybackService.podcastJumpSeconds(context, false)) }
    val speedFormat = remember(uiLanguage) {
        java.text.NumberFormat.getNumberInstance(java.util.Locale.forLanguageTag(uiLanguage))
    }
    fun rate(value: Float) = speedFormat.format(value.toDouble()) + "×"
    val queueRevision by NativePodcastLibrary.queueRevision.collectAsState()
    val queued = remember(queueRevision) { library.queuedEpisodes() }
    val queuedUrls = remember(queued) { queued.mapTo(hashSetOf()) { it.url } }
    val resumeRevision by NativeStreamPlaybackService.podcastResumeRevision.collectAsState()
    val resume = remember(resumeRevision) { NativeStreamPlaybackService.lastPodcast(context) }
    var libraryNotice by remember { mutableStateOf("") }
    var followedEpisodes by remember { mutableStateOf<List<NativeEpisode>>(emptyList()) }
    var followedTitle by remember { mutableStateOf("") }
    var followedBusy by remember { mutableStateOf(false) }
    var followedEpisodeLimit by remember { mutableIntStateOf(10) }
    var followedFeedUrl by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var removalFiles by remember { mutableStateOf<List<NativePodcastDownload>>(emptyList()) }
    var removalHistory by remember { mutableStateOf<List<NativeEpisode>>(emptyList()) }
    var removing by remember { mutableStateOf(false) }
    var removalResult by remember { mutableStateOf("") }
    val deleteStrings = podcastRemovalLabels(uiLanguage)
    if (removalFiles.isNotEmpty() || removalHistory.isNotEmpty()) {
        val files = removalFiles
        val history = removalHistory
        val count = files.size + history.size
        val action = if (files.isNotEmpty()) deleteStrings[0] else deleteStrings[1]
        fun cancelRemoval() { removalFiles = emptyList(); removalHistory = emptyList() }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { cancelRemoval() },
            title = { Text(action + " (" + count + ")") },
            text = {
                val name = files.singleOrNull()?.episode?.title ?: history.singleOrNull()?.title
                Text((name?.plus("\n") ?: "") + deleteStrings[2])
            },
            dismissButton = { TextButton(onClick = { cancelRemoval() }) { Text(NativeMusicText.get(uiLanguage,"cancel")) } },
            confirmButton = { TextButton(onClick = {
                cancelRemoval()
                removing = true
                removalResult = ""
                scope.launch {
                    try {
                        val removed = withContext(Dispatchers.IO) {
                            if (files.isNotEmpty()) {
                                var done = 0
                                for (file in files) {
                                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                    if (runCatching { downloads.removeFinished(file) }.getOrDefault(false)) done++
                                }
                                done
                            } else library.removeHistory(context,history.map { it.url }.toSet())
                        }
                        removalResult = deleteStrings[3] + " " + removed + "/" + count +
                            if (removed < count) " · " + deleteStrings[4] else ""
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { removalResult = deleteStrings[4] }
                    finally { removing = false }
                }
            }) { Text(action) } }
        )
    }
    LaunchedEffect(downloadChanges) {
        while (true) {
            downloadedEpisodes = try {
                withContext(Dispatchers.IO) { downloads.list() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                libraryNotice = label("downloadError")
                break
            }
            if (downloadedEpisodes.none {
                    it.status != DownloadManager.STATUS_SUCCESSFUL && it.status != DownloadManager.STATUS_FAILED
                }) break
            delay(1_000)
        }
    }
    fun downloadEpisode(episode: NativeEpisode) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { library.saveEpisodeDetails(episode); downloads.enqueue(episode) }
                libraryNotice = label("downloadStarted")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                libraryNotice = label("downloadError")
            }
        }
    }
    fun refreshRecent() {
        if (recentJob != null || followed.isEmpty()) return
        val subscriptions = followed.toList()
        libraryNotice = label("loading")
        recentJob = scope.launch {
            try {
                val (found, errors) = withContext(Dispatchers.IO) {
                    var errors = 0
                    val unique = linkedMapOf<String, NativeEpisode>()
                    for (subscription in subscriptions) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        try {
                            loadPodcastFeed(subscription.url).episodes.take(20).forEach {
                                if (it.url !in unique) unique[it.url] = it
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            errors++
                        }
                    }
                    unique.values.sortedByDescending { it.publishedAt } to errors
                }
                if (errors < subscriptions.size) recentEpisodes = found
                recentLimit = 15
                libraryNotice = when {
                    errors == subscriptions.size -> label("feedError")
                    errors > 0 -> label("recentPartial")
                    else -> ""
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } finally {
                recentJob = null
            }
        }
    }

    var opmlBusy by remember { mutableStateOf(false) }
    var feedAddress by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var addingFeed by remember { mutableStateOf(false) }
    fun addFeed(rawAddress: String = feedAddress) {
        if (addingFeed) return
        val address = rawAddress.trim()
        if (followed.any { it.url == address }) {
            libraryNotice = label("alreadyFollowed")
            return
        }
        addingFeed = true
        libraryNotice = label("addingFeed")
        scope.launch {
            try {
                val added = withContext(Dispatchers.IO) {
                    val feed = loadPodcastFeed(address)
                    library.follow(feed.title.ifBlank { java.net.URI(address).host ?: address }, address)
                }
                followed = library.subscriptions()
                if (added && feedAddress.trim() == address) feedAddress = ""
                libraryNotice = label(if (added) "subscriptionSaved" else "alreadyFollowed")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                libraryNotice = label("feedError")
            } finally {
                addingFeed = false
            }
        }
    }
    var discoveryQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var searchEpisodes by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var discoveryResults by remember { mutableStateOf<List<NativePodcastSearchResult>>(emptyList()) }
    var discoveryNotice by remember { mutableStateOf("") }
    var discoveryJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var discoveryFeed by remember { mutableStateOf<NativeFollowedPodcast?>(null) }
    var discoveryFeedRetry by remember { mutableIntStateOf(0) }
    var discoveryEpisodeLimit by remember(discoveryFeed?.url) { mutableIntStateOf(10) }
    val mainListState = rememberLazyListState()
    val detailListState = remember(discoveryFeed?.url) { LazyListState() }
    val focusManager = LocalFocusManager.current
    var goToPodcastPlayer by remember { mutableStateOf(false) }
    BackHandler(enabled = discoveryFeed != null) { discoveryFeed = null }
    LaunchedEffect(discoveryFeed, goToPodcastPlayer) {
        if (discoveryFeed == null && goToPodcastPlayer) {
            mainListState.scrollToItem(1 + discoveryResults.size)
            goToPodcastPlayer = false
        }
    }
    var discoveryFeedEpisodes by remember(discoveryFeed?.url, discoveryFeedRetry) { mutableStateOf<List<NativeEpisode>>(emptyList()) }
    var discoveryFeedBusy by remember(discoveryFeed?.url, discoveryFeedRetry) { mutableStateOf(discoveryFeed != null) }
    var discoveryFeedNotice by remember(discoveryFeed?.url, discoveryFeedRetry) { mutableStateOf("") }
    LaunchedEffect(discoveryFeed?.url, discoveryFeedRetry) {
        val feed = discoveryFeed ?: return@LaunchedEffect
        discoveryFeedBusy = true
        try {
            val found = withContext(Dispatchers.IO) { loadPodcastFeed(feed.url).episodes.distinctBy { it.url }.take(100) }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            discoveryFeedEpisodes = found
            discoveryFeedNotice = if (found.isEmpty()) label("noPlayable") else ""
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            discoveryFeedNotice = label("feedError")
        } finally {
            if (kotlinx.coroutines.currentCoroutineContext().isActive) discoveryFeedBusy = false
        }
    }

    fun discover() {
        val query = discoveryQuery.trim()
        if (query.isBlank() || discoveryJob != null) return
        focusManager.clearFocus()
        val episodes = searchEpisodes
        val country = java.util.Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
        discoveryFeed = null
        discoveryResults = emptyList()
        discoveryNotice = label("discovering")
        discoveryJob = scope.launch {
            try {
                val (results, partial) = withContext(Dispatchers.IO) {
                    if (episodes) searchPodcastDirectory(query, true, country) to false
                    else kotlinx.coroutines.coroutineScope {
                        suspend fun fetch(source: () -> List<NativePodcastSearchResult>): List<NativePodcastSearchResult>? =
                            try {
                                source()
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        val apple = async { fetch { searchPodcastDirectory(query, false, country) } }
                        val index = async { fetch { searchPodcastIndex(query) } }
                        val appleResults = apple.await()
                        val indexResults = index.await()
                        check(appleResults != null || indexResults != null)
                        val combined = (appleResults.orEmpty() + indexResults.orEmpty()).distinctBy { result ->
                            val uri = Uri.parse(result.url)
                            uri.host?.lowercase() + ":" + uri.port + uri.encodedPath.orEmpty() +
                                "?" + uri.encodedQuery.orEmpty()
                        }
                        combined to (appleResults == null || indexResults == null)
                    }
                }
                discoveryResults = results.distinctBy { it.url }
                discoveryNotice = when {
                    partial -> label("discoveryPartial")
                    results.isEmpty() -> label("noDiscoveryResults")
                    else -> ""
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                discoveryNotice = label("discoveryError")
            } finally {
                discoveryJob = null
            }
        }
    }

    val importOPML = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !opmlBusy) {
            opmlBusy = true
            libraryNotice = label("importing")
            scope.launch {
                try {
                    val count = withContext(Dispatchers.IO) { library.importOPML(uri) }
                    followed = library.subscriptions()
                    libraryNotice = label("importSuccess", count)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    libraryNotice = label("importError")
                } finally {
                    opmlBusy = false
                }
            }
        }
    }
    val exportOPML = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
        if (uri != null && !opmlBusy) {
            opmlBusy = true
            libraryNotice = label("exporting")
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { library.exportOPML(uri) }
                    libraryNotice = label("exportSuccess")
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    libraryNotice = label("exportError")
                } finally {
                    opmlBusy = false
                }
            }
        }
    }
    var episodes by remember { mutableStateOf<List<NativeEpisode>>(emptyList()) }
    var editorialRefresh by remember { mutableIntStateOf(0) }
    var editorialLoading by remember { mutableStateOf(true) }
    var visibleEpisodes by remember { mutableIntStateOf(10) }
    var status by remember { mutableStateOf("") }
    val stream by NativeStreamPlaybackService.state.collectAsState()
    val sleepDeadline by NativeStreamPlaybackService.podcastSleepDeadline.collectAsState()
    var sleepMenu by remember { mutableStateOf(false) }
    val chosen = stream.url.takeIf { stream.podcast && it.isNotBlank() }?.let { NativeEpisode(stream.title, it) }
    var markerRevision by remember { mutableIntStateOf(0) }
    val markers = remember(chosen?.url, markerRevision) {
        chosen?.let { library.markers(it.url) }.orEmpty()
    }
    var showMarkers by remember(chosen?.url) { mutableStateOf(false) }
    fun markerTime(milliseconds: Int): String {
        val seconds = milliseconds / 1_000
        val minutes = seconds / 60
        val remainder = (seconds % 60).toString().padStart(2, '0')
        return if (minutes < 60) "$minutes:$remainder"
        else "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}:$remainder"
    }
    val episodeDetails = remember(chosen?.url) { chosen?.let { library.episodeDetails(it.url) } }
    var detailsPanel by remember(chosen?.url) { mutableStateOf("") }
    var detailsNotice by remember(chosen?.url) { mutableStateOf("") }
    var chapterList by remember(chosen?.url) { mutableStateOf<List<NativePodcastChapter>>(emptyList()) }
    var transcriptPages by remember(chosen?.url) { mutableStateOf<List<String>>(emptyList()) }
    var transcriptPage by remember(chosen?.url) { mutableIntStateOf(0) }
    var chapterLimit by remember(chosen?.url) { mutableIntStateOf(25) }
    var detailsJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(chosen?.url) { detailsJob?.cancel(); detailsJob = null }

    fun displayDetails(panel: String, details: NativePodcastDetails) {
        if (detailsJob != null) return
        if (detailsPanel == panel) {
            detailsPanel = ""
            return
        }
        detailsPanel = panel
        detailsNotice = ""
        if (panel == "notes" || (panel == "chapters" && chapterList.isNotEmpty()) ||
            (panel == "transcript" && transcriptPages.isNotEmpty())) return
        detailsNotice = label("loading")
        detailsJob = scope.launch {
            try {
                if (panel == "chapters") {
                    chapterList = withContext(Dispatchers.IO) { loadPodcastChapters(details.chapters) }
                    detailsNotice = if (chapterList.isEmpty()) label("detailsError") else ""
                } else {
                    transcriptPages = withContext(Dispatchers.IO) {
                        val transcript = loadPodcastTranscript(details.transcript, details.transcriptType)
                        buildList {
                            var start = 0
                            while (start < transcript.length) {
                                val limit = minOf(start + 4_000, transcript.length)
                                val space = if (limit == transcript.length) -1 else
                                    transcript.lastIndexOf(' ', limit - 1).takeIf { it > start + 3_000 } ?: -1
                                val end = when {
                                    space >= 0 -> space + 1
                                    limit < transcript.length && Character.isHighSurrogate(transcript[limit - 1]) -> limit - 1
                                    else -> limit
                                }
                                add(transcript.substring(start, end).trim())
                                start = end
                            }
                        }
                    }
                    detailsNotice = ""
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                detailsNotice = label("detailsError")
            } finally {
                detailsJob = null
            }
        }
    }

    val playing = stream.playing
    val position = stream.position.toFloat()
    val duration = stream.duration.toFloat()
    var seekingPodcast by remember(chosen?.url) { mutableStateOf(false) }
    var podcastSeekPreview by remember(chosen?.url) { mutableStateOf(0f) }
    val shownPosition = if (seekingPodcast) podcastSeekPreview else position
    LaunchedEffect(editorialRefresh) {
        editorialLoading = true
        status = label("loading")
        try {
            episodes = withContext(Dispatchers.IO) {
                loadPodcastFeed("https://anchor.fm/s/5b48ca28/podcast/rss").episodes.distinctBy { it.url }
            }
            status = if (episodes.isEmpty()) label("none") else ""
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) {
            if(episodes.isEmpty()) episodes = media.filter { it.type == "audio" && MediaLogic.validWebUrl(it.openUrl) }
                .map { NativeEpisode(it.title, it.openUrl) }.distinctBy { it.url }
            status = if(episodes.isEmpty()) label("feedError") else label("savedList")
        } finally { editorialLoading = false }
    }
    fun playEpisode(episode: NativeEpisode,collection: List<NativeEpisode> = emptyList(),localOnly: Boolean = false) {
        runCatching {
            library.saveEpisodeDetails(episode)
            NativeStreamPlaybackService.start(context, episode, podcast = true,
                podcastUpcoming = if(continuous && !localOnly) NativePodcastNavigation.upcoming(episode,collection) else emptyList(),
                podcastLocalOnly = localOnly)
        }.onFailure { libraryNotice = label("playError") }
    }
    fun sharePodcastUrl(url: String) {
        if(!MediaLogic.validWebUrl(url)) return
        try {
            context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type="text/plain"
                putExtra(android.content.Intent.EXTRA_TEXT,url)
            },nav("share")))
        } catch (_: Exception) { libraryNotice = label("feedError") }
    }
    fun togglePending(episode: NativeEpisode) {
        library.saveEpisodeDetails(episode)
        libraryNotice = runCatching { library.togglePending(episode) }.fold(
            { label(if (it) "pendingAdded" else "pendingRemoved") },
            { label("pendingError") }
        )
    }

    fun enqueue(episode: NativeEpisode) {
        libraryNotice = runCatching { library.saveEpisodeDetails(episode); library.enqueue(episode) }
            .fold({ label("queuedEpisode") }, { label("queueError") })
    }
    fun unfollowPodcast(podcast: NativeFollowedPodcast) {
        if (followedBusy) return
        libraryNotice = runCatching { library.unfollow(podcast.url) }.fold({
            followed = library.subscriptions()
            if (movingSubscription?.url == podcast.url) movingSubscription = null
            if (folderFilter != null && followed.none { it.folder == folderFilter }) folderFilter = null
            if (followedFeedUrl == podcast.url) { followedEpisodes = emptyList(); followedFeedUrl = ""; followedTitle = "" }
            ""
        }, { label("feedError") })
    }
    // Each episode is one focus stop, with the same operations available
    // through TalkBack's actions and the ordinary long-press menu.
    data class EpisodeMenu(val episode: NativeEpisode, val collection: List<NativeEpisode>, val history: Boolean)
    var episodeMenu by remember { mutableStateOf<EpisodeMenu?>(null) }
    val episodeActionsLabel = when (uiLanguage) {
        "es" -> "Acciones del episodio"
        "fr" -> "Actions de l’épisode"
        "de" -> "Episodenaktionen"
        "it" -> "Azioni dell’episodio"
        "pt" -> "Ações do episódio"
        else -> "Episode actions"
    }
    fun episodeActions(episode: NativeEpisode, collection: List<NativeEpisode>, history: Boolean = false): List<Pair<String, () -> Unit>> = buildList {
        add(label("play").trim() to { playEpisode(episode, collection) })
        add(nav("share") to { sharePodcastUrl(episode.url) })
        add(label(if (episode.url in pendingUrls) "removePending" else "addPending").trim() to { togglePending(episode) })
        if (episode.url !in downloadingUrls) {
            add(label("downloadEpisode").trim() to { downloadEpisode(episode) })
        }
        if (episode.url !in queuedUrls) {
            add(label("enqueueEpisode").trim() to { enqueue(episode) })
        }
        add(label(if (episode.url in favorites) "removeFavorite" else "addFavorite").trim() to {
            libraryNotice = runCatching {
                library.saveEpisodeDetails(episode)
                library.toggleFavoriteEpisode(episode.title, episode.url)
            }.fold({ added -> label(if (added) "added" else "removed") }, { label("playError") })
            favorites = library.favorites()
        })
        if (history && !removing && chosen?.url != episode.url) {
            add(deleteStrings[1] to { removalHistory = listOf(episode) })
        }
    }
    @Composable
    fun PodcastEpisodeActionRow(episode: NativeEpisode, collection: List<NativeEpisode>,
        history: Boolean = false, secondary: String = "") {
        val actions = episodeActions(episode, collection, history)
        Column(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = label("play").trim(),
                    onClick = { playEpisode(episode, collection) },
                    onLongClickLabel = episodeActionsLabel,
                    onLongClick = { episodeMenu = EpisodeMenu(episode, collection, history) }
                )
                .semantics(mergeDescendants = true) {
                    customActions = actions.map { (title, action) ->
                        CustomAccessibilityAction(title) { action(); true }
                    }
                }
                .padding(vertical = 10.dp)
        ) {
            Text(episode.title, style = MaterialTheme.typography.bodyLarge)
            if (secondary.isNotBlank()) Text(secondary)
        }
        androidx.compose.material3.HorizontalDivider()
    }
    episodeMenu?.let { menu ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { episodeMenu = null },
            title = { Text(menu.episode.title) },
            text = {
                Column {
                    episodeActions(menu.episode, menu.collection, history = menu.history).forEach { (title, action) ->
                        TextButton(onClick = { episodeMenu = null; action() }) { Text(title) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { episodeMenu = null }) { Text(NativeMusicText.get(uiLanguage, "cancel")) }
            }
        )
    }
    val discoveryEpisodeCollection = remember(discoveryResults, searchEpisodes) {
        if (searchEpisodes) discoveryResults.map { NativeEpisode(it.title, it.url) } else emptyList()
    }
    val storedResumeCandidates = remember(resumeRevision, playbackHistory, resume, chosen?.url) {
        (listOfNotNull(resume?.episode) + playbackHistory).distinctBy { it.url }
            .map { it to NativeStreamPlaybackService.podcastPosition(context,it.url) }
    }
    val savedFavorites = remember(favorites) { library.savedEpisodes().distinctBy { it.url } }
    if(libraryNotice.isNotBlank()) Text(libraryNotice,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
    LazyColumn(modifier = Modifier.fillMaxWidth(),
        state = if (discoveryFeed != null) detailListState else mainListState,
        verticalArrangement=Arrangement.spacedBy(10.dp)) {
        val openedFeed = discoveryFeed
        if (openedFeed != null) {
            item(key="directoryDetail") {
                TextButton(onClick = { discoveryFeed = null }) { Text(NativeUiText.get(uiLanguage, "back")) }
                if (chosen != null) TextButton(onClick = {
                    goToPodcastPlayer = true
                    discoveryFeed = null
                }) { Text(nav("player")) }
                Text(openedFeed.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                if (followed.none { it.url == openedFeed.url }) {
                    Button(enabled = !addingFeed, onClick = { addFeed(openedFeed.url) }) {
                        Text(label("followResult") + openedFeed.title)
                    }
                } else {
                    TextButton(enabled = !followedBusy, onClick = { unfollowPodcast(openedFeed) }) {
                        Text(label("unfollow") + openedFeed.title)
                    }
                }
                if (discoveryFeedBusy) Text(label("loading"),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (discoveryFeedNotice.isNotBlank()) Text(discoveryFeedNotice,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                TextButton(enabled = !discoveryFeedBusy, onClick = { discoveryFeedRetry++ }) { Text(nav("refresh")) }
            }
            items(discoveryFeedEpisodes.take(discoveryEpisodeLimit), key = { "directory-episode:" + it.url }) { episode ->
                PodcastEpisodeActionRow(episode, discoveryFeedEpisodes)
            }
            if (discoveryFeedEpisodes.size > discoveryEpisodeLimit) item {
                TextButton(onClick = { discoveryEpisodeLimit += 10 }) { Text(label("more")) }
            }
            return@LazyColumn
        }
        item(key="search") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label("discover"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                OutlinedTextField(
                    value = discoveryQuery,
                    onValueChange = {
                        if (discoveryQuery != it.take(200)) {
                            discoveryQuery = it.take(200)
                            discoveryResults = emptyList()
                            discoveryNotice = ""
                        }
                    },
                    label = { Text(label("discoveryQuery")) },
                    enabled = discoveryJob == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { discover() })
                )
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = searchEpisodes,
                    role = Role.Switch, enabled = discoveryJob == null, onValueChange = {
                        searchEpisodes = it
                        discoveryResults = emptyList()
                        discoveryNotice = ""
                    }), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Switch(checked = searchEpisodes, onCheckedChange = null, enabled = discoveryJob == null)
                    Text(label("searchEpisodes"))
                }
                Button(enabled = discoveryQuery.isNotBlank() && discoveryJob == null, onClick = { discover() },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(label(if (searchEpisodes) "searchDirectory" else "searchBothDirectories"))
                }
                if (discoveryJob != null) TextButton(onClick = { discoveryJob?.cancel(); discoveryNotice = "" }) {
                    Text(NativeMusicText.get(uiLanguage,"cancel"))
                }
                if (discoveryNotice.isNotBlank()) Text(discoveryNotice,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        items(discoveryResults, key = { "directory-result:" + it.url }) { result ->
            if (searchEpisodes) {
                val episode = NativeEpisode(result.title, result.url)
                PodcastEpisodeActionRow(episode, discoveryEpisodeCollection, secondary = result.creator)
            } else {
                val following = followed.any { it.url == result.url }
                Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).combinedClickable(
                    role = Role.Button, onClickLabel = label("browse").trim(),
                    onClick = { discoveryFeed = NativeFollowedPodcast(result.title, result.url) }
                ).semantics(mergeDescendants = true) {}.padding(vertical = 10.dp)) {
                    Text(result.title, style = MaterialTheme.typography.bodyLarge)
                    if (result.creator.isNotBlank()) Text(result.creator)
                    if (following) Text(label("alreadyFollowed"))
                }
            }
        }
        if(chosen != null) {
        item(key="player") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(nav("player"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        chosen?.let { current ->
            Text(current.title, style = MaterialTheme.typography.titleMedium)
            Column {
                Button(onClick = { NativeStreamPlaybackService.toggle(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text(label(if (playing || stream.preparing) "pause" else "play"))
                }
                TextButton(enabled = duration > 0, onClick = {
                    NativeStreamPlaybackService.jumpPodcast(context, forward = false)
                }) { Text(label("skipBack", backSeconds)) }
                TextButton(enabled = duration > 0, onClick = {
                    NativeStreamPlaybackService.jumpPodcast(context, forward = true)
                }) { Text(label("skipForward", forwardSeconds)) }
            }
            if (stream.preparing) Text(label("preparing"), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (stream.failed) Text(label("playError"), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (duration > 0f) Slider(
                value = shownPosition.coerceIn(0f, duration),
                enabled = !stream.preparing && !stream.failed,
                onValueChange = { seekingPodcast = true; podcastSeekPreview = it },
                onValueChangeFinished = {
                    if (seekingPodcast) NativeStreamPlaybackService.seekPodcastMarker(context, current.url, podcastSeekPreview.toInt())
                    seekingPodcast = false
                },
                valueRange = 0f..duration,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = nav("position")
                    stateDescription = markerTime(shownPosition.toInt()) + " / " + markerTime(duration.toInt())
                })
            if(duration > 0f) Text(markerTime(position.toInt()) + " / " + markerTime(duration.toInt()),
                modifier = Modifier.clearAndSetSemantics {})
            TextButton(onClick = { NativeStreamPlaybackService.stop(context) }) { Text(nav("stop")) }
            TextButton(onClick = { sharePodcastUrl(current.url) }) { Text(nav("share")) }
            TextButton(onClick = { nativeExternal(context, current.url) }) {
                Text(label("source"))
            }
            Box {
                OutlinedButton(onClick = { sleepMenu = true }) {
                    Text(label(if (sleepDeadline > 0) "sleepActive" else "sleepTimer"))
                }
                DropdownMenu(expanded = sleepMenu, onDismissRequest = { sleepMenu = false }) {
                    for (minutes in NativeStreamPlaybackService.podcastSleepOptions) {
                        DropdownMenuItem(text = { Text(label("sleepMinutes", minutes)) }, onClick = {
                            NativeStreamPlaybackService.setPodcastSleep(context, minutes)
                            sleepMenu = false
                        })
                    }
                    if (sleepDeadline > 0) {
                        DropdownMenuItem(text = { Text(label("sleepCancel")) }, onClick = {
                            NativeStreamPlaybackService.setPodcastSleep(context, 0)
                            sleepMenu = false
                        })
                    }
                }
            }
            episodeDetails?.let { details ->
                if (details.notes.isNotBlank()) {
                    TextButton(onClick = { displayDetails("notes", details) }) { Text(label("episodeNotes")) }
                }
                if (details.chapters.isNotBlank()) {
                    TextButton(onClick = { displayDetails("chapters", details) }) { Text(label("episodeChapters")) }
                }
                if (details.transcript.isNotBlank()) {
                    TextButton(onClick = { displayDetails("transcript", details) }) { Text(label("episodeTranscript")) }
                }
                if (detailsNotice.isNotBlank()) Text(detailsNotice, modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                })
                when (detailsPanel) {
                    "notes" -> Text(details.notes)
                    "chapters" -> {
                        chapterList.take(chapterLimit).forEach { chapter ->
                            TextButton(enabled = duration > 0 && !stream.failed, onClick = {
                                NativeStreamPlaybackService.seekPodcastMarker(context, current.url, chapter.millis)
                            }) { Text(markerTime(chapter.millis) + " · " + chapter.title) }
                        }
                        if (chapterLimit < chapterList.size) {
                            TextButton(onClick = { chapterLimit += 10 }) { Text(label("more")) }
                        }
                    }
                    "transcript" -> {
                        transcriptPages.getOrNull(transcriptPage)?.let { page ->
                            if (transcriptPages.size > 1) {
                                Text(label("transcriptPage", "${transcriptPage + 1}/${transcriptPages.size}"),
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            }
                            androidx.compose.foundation.text.selection.SelectionContainer { Text(page) }
                            if (transcriptPage > 0) TextButton(onClick = { transcriptPage-- }) { Text(label("previousPage")) }
                            if (transcriptPage + 1 < transcriptPages.size) {
                                TextButton(onClick = { transcriptPage++ }) { Text(label("nextPage")) }
                            }
                        }
                    }
                    else -> Unit
                }
                Unit
            }
            OutlinedButton(enabled = duration > 0 && !stream.failed && !stream.preparing, onClick = {
                val snapshot = NativeStreamPlaybackService.state.value
                if (snapshot.podcast && snapshot.url == current.url && snapshot.duration > 0 && !snapshot.failed) {
                    val point = snapshot.position / 1_000 * 1_000
                    libraryNotice = runCatching { library.addMarker(current.url, point) }.fold(
                        { markerRevision++; label("markerSaved", markerTime(point)) },
                        { label("markerError") }
                    )
                }
            }) { Text(label("addMarker")) }
            if (markers.isNotEmpty()) {
                TextButton(onClick = { showMarkers = !showMarkers }) {
                    Text(label(if (showMarkers) "hideMarkers" else "showMarkers", markers.size))
                }
            }
            if (showMarkers) for (point in markers) {
                val time = markerTime(point)
                TextButton(enabled = duration > 0 && !stream.failed && !stream.preparing, onClick = {
                    NativeStreamPlaybackService.seekPodcastMarker(context, current.url, point)
                }) { Text(label("goToMarker", time)) }
                TextButton(onClick = {
                    libraryNotice = runCatching { library.removeMarker(current.url, point) }.fold(
                        { markerRevision++; label("markerRemoved", time) },
                        { label("markerError") }
                    )
                }) { Text(label("removeMarker", time)) }
            }
        }
            }
        }
        }
        val candidates = storedResumeCandidates.map { (episode, at) ->
            episode to if(chosen?.url == episode.url) position.toInt() else at
        }.filter { (_,at) -> at > 0 }
        item(key="continue") {
            Column {
                Text(nav("continue"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                if(candidates.isEmpty()) Text(nav("noResume"))
            }
        }
        items(candidates.take(resumeLimit), key = { "continue:" + it.first.url }) { (entry,at) ->
            Column {
                TextButton(onClick = {
                    NativeStreamPlaybackService.start(context,entry,podcast=true,
                        podcastQueue=resume?.episode?.url == entry.url && resume?.queued == true && queued.firstOrNull()?.url == entry.url)
                }) { Text(label("resumePodcast") + entry.title + ", " + nav("from") + " " + markerTime(at)) }
                TextButton(enabled=chosen?.url != entry.url,onClick={
                    if(!NativeStreamPlaybackService.forgetPodcastPosition(context,entry.url)) libraryNotice=label("playError")
                }) { Text(nav("forget") + ": " + entry.title) }
            }
        }
        if(candidates.size > resumeLimit) item { TextButton(onClick={resumeLimit+=10}) { Text(label("more")) } }
        item(key="downloads") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(nav("downloads"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        run {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = downloadWifiOnly,
                role = Role.Switch, onValueChange = { downloads.wifiOnly = it; downloadWifiOnly = it }),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Switch(checked = downloadWifiOnly, onCheckedChange = null)
                Text(label("downloadWifi"))
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = removePlayedDownloads,
                role = Role.Switch, onValueChange = { downloads.removeAfterListening = it; removePlayedDownloads = it }),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Switch(checked = removePlayedDownloads, onCheckedChange = null)
                Text(label("removePlayedDownloads"))
            }
            if (downloadedEpisodes.isNotEmpty()) TextButton(enabled = !removing, onClick = {
                removalFiles = downloadedEpisodes.toList()
            }) { Text(deleteStrings[0] + " (" + downloadedEpisodes.size + ")") }
            if (removalResult.isNotEmpty()) Text(removalResult, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (downloadedEpisodes.isEmpty()) Text(label("noDownloads"))
        }
            }
        }
        items(downloadedEpisodes.take(downloadLimit), key = { "download:" + it.id }) { record ->
            val episode = record.episode
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (record.status == DownloadManager.STATUS_SUCCESSFUL) {
                    TextButton(onClick = {
                        // Do not knowingly fetch a missing local copy from this screen.
                        if (runCatching { downloads.localUri(episode.url) }.getOrNull() != null) playEpisode(episode, localOnly = true)
                        else libraryNotice = label("downloadError")
                    }) { Text(label("playEpisode") + episode.title) }
                } else {
                    Text(episode.title)
                    Text(label(if (record.status == DownloadManager.STATUS_FAILED) "downloadError" else "downloadPending"))
                }
                TextButton(enabled = !removing && chosen?.url != episode.url &&
                    record.status in setOf(DownloadManager.STATUS_SUCCESSFUL, DownloadManager.STATUS_FAILED), onClick = {
                    removalFiles = listOf(record)
                }) { Text(label("removeDownload") + episode.title) }
            }
        }
        if(downloadedEpisodes.size > downloadLimit) item { TextButton(onClick={downloadLimit+=10}) { Text(label("more")) } }
        item(key="continuous") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=continuous,role=Role.Switch,onValueChange={
            NativeStreamPlaybackService.setPodcastContinuous(context,it); continuous=it
        }),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Switch(checked=continuous,onCheckedChange=null)
            Text(nav("continuous"))
        }
            }
        }
        item(key="editorial") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(nav("recent"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        if(status.isNotBlank()) Text(status,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
        TextButton(onClick={editorialRefresh++},enabled=!editorialLoading) { Text(nav("refresh")) }
            }
        }
            items(episodes.take(visibleEpisodes), key = { "editorial:" + it.url }) { episode ->
                PodcastEpisodeActionRow(episode, episodes)
            }
            if (episodes.size > visibleEpisodes) {
                item {
                    TextButton(onClick = { visibleEpisodes += 10 }, modifier = Modifier.fillMaxWidth()) {
                        Text(label("more"))
                    }
                }
            }
        item(key="subscriptions") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(nav("subscriptions"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(label("favoritesCount", favorites.size))
            }
        }
        items(savedFavorites, key = { "favorite:" + it.url }) { saved ->
            PodcastEpisodeActionRow(NativeEpisode(saved.title, saved.url), emptyList())
        }
        item(key="subscriptionControls") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(onClick = {
            libraryNotice = runCatching { library.follow("Canal TifloAcosta", "https://anchor.fm/s/5b48ca28/podcast/rss") }
                .fold({ added -> label(if (added) "subscriptionSaved" else "alreadyFollowed") }, { label("feedError") })
            followed = library.subscriptions()
        }) { Text(label("follow")) }
        Button(enabled = !opmlBusy, onClick = { importOPML.launch(arrayOf("text/xml", "application/xml", "text/x-opml", "*/*")) }) {
            Text(label("import"))
        }
        Button(enabled = !opmlBusy && followed.isNotEmpty(), onClick = {
            exportOPML.launch("TifloAcosta-podcasts.opml")
        }) { Text(label("export")) }
        OutlinedTextField(
            value = feedAddress,
            onValueChange = { feedAddress = it },
            label = { Text(label("feedAddress")) },
            enabled = !addingFeed,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (feedAddress.isNotBlank()) { focusManager.clearFocus(); addFeed() } })
        )
        Button(enabled = feedAddress.isNotBlank() && !addingFeed, onClick = { addFeed() }) {
            Text(label("addFeed"))
        }
        if (followed.isNotEmpty()) {
            val folders = followed.map { it.folder }.distinct().sorted()
            val folderValues = listOf<String?>(null) + folders
            val folderLabels = listOf(label("allFolders")) + folders.map { it.ifBlank { label("uncategorized") } }
            ReaderCompactChoice(podcastChoiceCopy(uiLanguage,3),folderLabels,
                folderValues.indexOf(folderFilter).coerceAtLeast(0),english) { index ->
                if(index in folderValues.indices) folderFilter = folderValues[index]
            }
        }
        movingSubscription?.let { subscription ->
            Text(label("moveSubscription") + subscription.title)
            OutlinedTextField(
                value = folderName, onValueChange = { folderName = it.take(80) },
                label = { Text(label("folderName")) }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = {
                libraryNotice = runCatching { library.moveSubscription(subscription.url, folderName) }.fold({
                    followed = library.subscriptions()
                    if (folderFilter != null && followed.none { it.folder == folderFilter }) folderFilter = null
                    movingSubscription = null
                    label("folderSaved")
                }, { label("folderError") })
            }) { Text(label("saveFolder")) }
            TextButton(onClick = { movingSubscription = null }) { Text(NativeMusicText.get(uiLanguage, "cancel")) }
        }
            }
        }
        items(followed.filter { folderFilter == null || it.folder == folderFilter }, key = { "subscription:" + it.url }) { podcast ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(enabled = !followedBusy, onClick = {
                followedTitle = podcast.title
                followedFeedUrl = podcast.url
                followedEpisodeLimit = 10
                followedEpisodes = emptyList()
                followedBusy = true
                libraryNotice = label("followedLoading")
                scope.launch {
                    try {
                        followedEpisodes = withContext(Dispatchers.IO) {
                            loadPodcastFeed(podcast.url).episodes.distinctBy { it.url }
                        }
                        val newCount = withContext(Dispatchers.IO) {
                            library.recordFeedCheck(podcast.url, followedEpisodes.map { it.url })
                        }
                        libraryNotice = if (followedEpisodes.isEmpty()) {
                            label("noPlayable")
                        } else label("newEpisodes", newCount)
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) {
                        followedEpisodes = emptyList()
                        libraryNotice = label("feedError")
                    } finally { followedBusy = false }
                }
            }) { Text(label("browse") + podcast.title) }
            TextButton(onClick = {
                movingSubscription = podcast
                folderName = podcast.folder
            }) { Text(label("moveSubscription") + podcast.title) }
            TextButton(enabled = !followedBusy, onClick = { unfollowPodcast(podcast) }) { Text(label("unfollow") + podcast.title) }
        }
            }
        if (followedBusy) item { Text(label("loading"), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (followedEpisodes.isNotEmpty()) {
            item { Text(followedTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() }) }
            items(followedEpisodes.take(followedEpisodeLimit), key = { "followed-episode:" + it.url }) { episode ->
                PodcastEpisodeActionRow(episode, followedEpisodes)
            }
            if (followedEpisodes.size > followedEpisodeLimit) item {
                TextButton(onClick = { followedEpisodeLimit += 10 }) { Text(label("more")) }
            }
        }
        item(key="subscriptionUpdates") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = {
                    showRecent = !showRecent
                    if (showRecent && recentEpisodes.isEmpty()) refreshRecent()
                }) { Text(label(if (showRecent) "hideRecent" else "podcastRecent")) }
                if (showRecent) {
                    if (recentJob != null) TextButton(onClick = {
                        recentJob?.cancel(); libraryNotice = ""
                    }) { Text(NativeMusicText.get(uiLanguage, "cancel")) }
                    else TextButton(enabled = followed.isNotEmpty(), onClick = { refreshRecent() }) { Text(label("refreshRecent")) }
                    if (recentEpisodes.isEmpty() && recentJob == null) Text(label("noRecent"))
                }
            }
        }
        if (showRecent) {
            items(recentEpisodes.take(recentLimit), key = { "recent-subscription:" + it.url }) { episode ->
                PodcastEpisodeActionRow(episode, recentEpisodes)
            }
            if (recentEpisodes.size > recentLimit) item { TextButton(onClick = { recentLimit += 10 }) { Text(label("more")) } }
        }
        item(key="pending") {
            Column {
                OutlinedButton(onClick = { showPending = !showPending }) {
                    Text(label(if (showPending) "hidePending" else "podcastPending"))
                }
                if (showPending && pendingEpisodes.isEmpty()) Text(label("noPending"))
            }
        }
        if (showPending) items(pendingEpisodes, key = { "pending:" + it.url }) { episode ->
            PodcastEpisodeActionRow(episode, pendingEpisodes)
        }
        item(key="history") {
            Column {
                OutlinedButton(onClick = { showHistory = !showHistory }) {
                    Text(label(if (showHistory) "hideHistory" else "podcastHistory"))
                }
                if (showHistory) {
                    if (playbackHistory.isNotEmpty()) TextButton(enabled = !removing, onClick = {
                        removalHistory = playbackHistory.toList()
                    }) { Text(deleteStrings[1] + " (" + playbackHistory.size + ")") }
                    if (removalResult.isNotEmpty()) Text(removalResult, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    if (playbackHistory.isEmpty()) Text(label("emptyHistory"))
                }
            }
        }
        if (showHistory) {
            items(playbackHistory.take(historyLimit), key = { "history:" + it.url }) { episode ->
                PodcastEpisodeActionRow(episode, emptyList(), history = true)
            }
            if (playbackHistory.size > historyLimit) item { TextButton(onClick = { historyLimit += 10 }) { Text(label("more")) } }
        }
        if (queued.isNotEmpty()) {
            item(key="queue") {
                Text(label("episodeQueue"), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() })
                Button(onClick = {
                    NativeStreamPlaybackService.start(context, queued.first(), podcastQueue = true)
                }) { Text(label("playQueue")) }
            }
            items(queued, key = { "queue:" + it.url }) { episode ->
                TextButton(onClick = {
                    libraryNotice = runCatching { library.removeQueued(episode.url) }
                        .fold({ label("queueRemoved") }, { label("queueError") })
                }) { Text(label("removeQueued") + episode.title) }
            }
        }
        item(key="settings") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(nav("settings"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        val speeds = NativeStreamPlaybackService.podcastSpeeds
        ReaderCompactChoice(podcastChoiceCopy(uiLanguage,0),speeds.map(::rate),
            speeds.indexOf(speed).coerceAtLeast(0),english) { index ->
            speeds.getOrNull(index)?.let { value ->
                if (value != speed) {
                    NativeStreamPlaybackService.selectPodcastSpeed(context, value)
                    speed = value
                }
            }
        }
        for (forward in listOf(false, true)) {
            val seconds = if (forward) forwardSeconds else backSeconds
            val options = NativeStreamPlaybackService.podcastJumpOptions
            ReaderCompactChoice(podcastChoiceCopy(uiLanguage,if(forward)2 else 1),
                options.map { label("seconds",it) },options.indexOf(seconds).coerceAtLeast(0),english) { index ->
                options.getOrNull(index)?.let { option ->
                    if (option != seconds) {
                        NativeStreamPlaybackService.setPodcastJumpSeconds(context, forward, option)
                        if (forward) forwardSeconds = option else backSeconds = option
                    }
                }
            }
        }
            }
        }
        item(key="platforms") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(nav("platforms"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        NativePodcastNavigation.platforms.forEach { (name,url) ->
            NativeHomeDestinationRow(name) { nativeExternal(context,url) }
            TextButton(onClick={sharePodcastUrl(url)}) { Text(nav("share") + ": " + name) }
        }
            }
        }
    }
}

private fun podcastRemovalLabels(language: String) = when (language) {
    "es" -> listOf("Eliminar descargas de podcast","Eliminar del historial y borrar el progreso","Se conservan el episodio activo y las descargas en curso. Los favoritos y las suscripciones se mantienen.","Eliminados","Hay elementos activos o que no se pudieron eliminar.")
    "fr" -> listOf("Supprimer les téléchargements de podcasts","Effacer l’historique et la progression","L’épisode actif, les téléchargements en cours, les favoris et les abonnements sont conservés.","Supprimés","Certains éléments sont actifs ou n’ont pas pu être supprimés.")
    "de" -> listOf("Podcast-Downloads löschen","Verlauf und Fortschritt löschen","Aktive Folge, laufende Downloads, Favoriten und Abos bleiben erhalten.","Gelöscht","Einträge aktiv oder nicht löschbar.")
    "it" -> listOf("Elimina download dei podcast","Elimina dalla cronologia e cancella i progressi","Episodio attivo, download in corso, preferiti e iscrizioni verranno conservati.","Eliminati","Alcuni elementi sono attivi o non eliminabili.")
    "pt" -> listOf("Eliminar transferências de podcasts","Remover do histórico e apagar progresso","O episódio ativo, as transferências em curso, os favoritos e as subscrições serão mantidos.","Eliminados","Alguns itens estão ativos ou não puderam ser eliminados.")
    else -> listOf("Delete podcast downloads","Remove from history and clear progress","The active episode, ongoing downloads, favorites and subscriptions are kept.","Removed","Some items are active or could not be removed.")
}


internal fun podcastChoiceCopy(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Velocidad de reproducción","Playback speed","Vitesse de lecture","Wiedergabegeschwindigkeit","Velocità di riproduzione","Velocidade de reprodução"),
        listOf("Intervalo de retroceso","Rewind interval","Intervalle de recul","Rücksprungintervall","Intervallo indietro","Intervalo de retrocesso"),
        listOf("Intervalo de avance","Fast-forward interval","Intervalle d’avance","Vorsprungintervall","Intervallo avanti","Intervalo de avanço"),
        listOf("Carpeta","Folder","Dossier","Ordner","Cartella","Pasta")
    )[key][index]
}
