package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class YouTubeNativeSearchPage(
    val videos: List<CatalogItem> = emptyList(),
    val nextPage: String = ""
)

data class NativeYouTubeCategory(val id:String,val title:String)
data class NativeYouTubeCategoryPage(val region:String,val items:List<NativeYouTubeCategory>)
object NativeYouTubeSearchRepository {
    internal class RateLimited : java.io.IOException("YouTube search temporarily limited")
    private val requestLock = Mutex()
    private data class CachedPage(val time: Long, val page: YouTubeNativeSearchPage)
    private val channelCache = linkedMapOf<Pair<String,String>, CachedPage>()
    private var blockedUntil = 0L
    private fun recordLimit(connection: HttpURLConnection, quota: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        val header = connection.getHeaderField("Retry-After")
        val delayMillis = header?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.let {
            it.coerceAtMost((Long.MAX_VALUE - now) / 1000) * 1000
        } ?: header?.let {
            runCatching {
                val parser = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
                parser.isLenient = false
                (parser.parse(it)?.time ?: 0L) - System.currentTimeMillis()
            }.getOrNull()
        } ?: 0L
        blockedUntil = maxOf(blockedUntil, now + maxOf(if (quota) 300_000L else 60_000L, delayMillis))
    }
    private fun failureCode(connection: HttpURLConnection): String = runCatching {
        connection.errorStream?.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (out.size() <= 65536) {
                val n = stream.read(buffer,0,minOf(buffer.size,65537-out.size()))
                if (n <= 0) break
                out.write(buffer,0,n)
            }
            if (out.size() > 65536) "" else JSONObject(out.toString("UTF-8")).optString("error")
        }.orEmpty()
    }.getOrDefault("")
    suspend fun categories(language:String): NativeYouTubeCategoryPage = withContext(Dispatchers.IO) {
        requestLock.withLock {
            if(android.os.SystemClock.elapsedRealtime()<blockedUntil)throw RateLimited()
            val region=java.util.Locale.getDefault().country.uppercase(java.util.Locale.ROOT).takeIf{it.matches(Regex("[A-Z]{2}"))}?:"US"
            val lang=language.takeIf{it in setOf("es","en","fr","de","it","pt")}?:"en"
            val connection=URL("https://youtube-auth.tifloacosta.com/video-categories?regionCode=$region&hl=$lang").openConnection() as HttpURLConnection
            connection.connectTimeout=12000;connection.readTimeout=12000;connection.instanceFollowRedirects=false;connection.useCaches=false
            connection.setRequestProperty("Accept","application/json")
            connection.setRequestProperty("Origin","https://tifloacosta.com")
            try{
                val code=connection.responseCode
                if(code!=200){
                    val reason=failureCode(connection)
                    if(code==429||reason=="RATE_LIMITED"||reason=="QUOTA_EXCEEDED"){recordLimit(connection,reason=="QUOTA_EXCEEDED");throw RateLimited()}
                    throw java.io.IOException("YouTube categories unavailable")
                }
                val data=connection.inputStream.use{NativeReaderFormats.readBounded(it,256*1024)}
                val rows=JSONObject(data.toString(Charsets.UTF_8)).getJSONArray("items")
                val items=(0 until rows.length()).mapNotNull{index->
                    val row=rows.getJSONObject(index);val id=row.optString("id");val title=row.optString("title")
                    if(id.matches(Regex("[1-9][0-9]{0,3}"))&&title.isNotBlank())NativeYouTubeCategory(id,title) else null
                }.distinctBy{it.id}
                NativeYouTubeCategoryPage(region,items)
            }finally{connection.disconnect()}
        }
    }

    suspend fun search(query: String, token: String = "", filter: String = "video", channelId: String? = null, playlistId: String? = null): YouTubeNativeSearchPage =
        withContext(Dispatchers.IO) {
          requestLock.withLock {
            val category=filter.matches(Regex("category:[1-9][0-9]{0,3}:[A-Z]{2}"))
            require(filter in setOf("video", "channel", "all", "playlist", "short", "live", "captions", "upcoming") || category)
            require(!category || channelId==null && playlistId==null)
            require(channelId == null || playlistId == null)
            val cacheKey = (channelId?.let{"channel:"+it} ?: playlistId?.let{"playlist:"+it})?.let{it to token}
            val now = android.os.SystemClock.elapsedRealtime()
            channelCache.entries.removeAll { now - it.value.time >= 300_000L }
            cacheKey?.let { channelCache[it] }?.let { return@withLock it.page }
            if (now < blockedUntil) throw RateLimited()
            coroutineContext.ensureActive()
            val base = "https://youtube-auth.tifloacosta.com"
            val url = if (playlistId != null) {
                require(playlistId.matches(Regex("[A-Za-z0-9_-]{10,150}")))
                StringBuilder("$base/playlist-items?playlistId=").append(playlistId)
            } else if (channelId == null) {
                require((query.trim().length >= 2 || category && query.isBlank()) && query.length <= 150)
                StringBuilder("$base/search?q=").append(URLEncoder.encode(query.trim(), "UTF-8"))
                    .append("&filter=").append(URLEncoder.encode(filter, "UTF-8"))
            } else {
                require(channelId.matches(Regex("UC[A-Za-z0-9_-]{22}")))
                StringBuilder("$base/channel-videos?channelId=").append(channelId).append("&uploads=1")
            }
            if (token.isNotBlank()) url.append("&pageToken=")
                .append(URLEncoder.encode(token, "UTF-8"))
            val connection = (URL(url.toString()).openConnection() as HttpURLConnection)
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept","application/json")
            connection.setRequestProperty("Origin","https://tifloacosta.com")
            try {
                val httpStatus = connection.responseCode
                if (httpStatus != 200) {
                    val code = failureCode(connection)
                    if (httpStatus == 429 || code == "RATE_LIMITED" || code == "QUOTA_EXCEEDED") {
                        recordLimit(connection,code == "QUOTA_EXCEEDED")
                        throw RateLimited()
                    }
                    throw java.io.IOException("YouTube search unavailable")
                }
                val input = connection.inputStream.use { stream ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var count = 0
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = stream.read(buffer)
                        if (n < 0) break
                        count += n
                        require(count <= 1_000_000)
                        out.write(buffer, 0, n)
                    }
                    JSONObject(out.toString("UTF-8"))
                }
                val items = input.optJSONArray("items")
                val list = (0 until (items?.length() ?: 0)).mapNotNull { i ->
                    val obj = items?.optJSONObject(i) ?: return@mapNotNull null
                    val channel = obj.optString("kind") == "channel"
                    val playlist = obj.optString("kind") == "playlist"
                    if ((playlistId != null || channelId != null) && (playlist || channel)) return@mapNotNull null
                    val id = obj.optString(if (channel) "channelId" else if(playlist) "playlistId" else "id")
                    val valid = if (channel) id.matches(Regex("UC[A-Za-z0-9_-]{22}"))
                    else if(playlist) id.matches(Regex("[A-Za-z0-9_-]{10,150}"))
                    else id.matches(Regex("[A-Za-z0-9_-]{11}"))
                    if (!valid) return@mapNotNull null
                    val path = if (channel) "channel/" else if(playlist) "playlist?list=" else "watch?v="
                    CatalogItem(
                        id = id, title = obj.optString("title"),
                        language = "es", category = if (channel) "youtube-channel" else if(playlist) "youtube-playlist" else "youtube",
                        categories = listOf("youtube"),
                        summary = obj.optString("description"),
                        url = "https://www.youtube.com/" + path + id,
                        newsDate = obj.optString("publishedAt")
                    )
                }
                val page = YouTubeNativeSearchPage(if(playlistId!=null)list else list.distinctBy { it.category to it.id },
                    input.optString("nextPageToken").takeUnless { it == token }.orEmpty())
                if (cacheKey != null) {
                    if (channelCache.size >= 128) channelCache.keys.firstOrNull()?.let { channelCache.remove(it) }
                    channelCache[cacheKey] = CachedPage(android.os.SystemClock.elapsedRealtime(),page)
                }
                page
            } finally { connection.disconnect() }
          }
        }
}

private fun youtubeSearchError(language: String, error: Exception): String {
    if (error !is NativeYouTubeSearchRepository.RateLimited)
        return NativeYouTubeSearchStrings.get(language,"unavailable")
    return when(language) {
        "en" -> "YouTube has temporarily limited searches. Try again later."
        "pt" -> "O YouTube limitou temporariamente as pesquisas. Tente novamente mais tarde."
        "fr" -> "YouTube a temporairement limité les recherches. Réessayez plus tard."
        "it" -> "YouTube ha temporaneamente limitato le ricerche. Riprova più tardi."
        "de" -> "YouTube hat die Suche vorübergehend eingeschränkt. Versuche es später erneut."
        else -> "YouTube ha limitado temporalmente las búsquedas. Inténtalo más tarde."
    }
}

/** In-memory state for a single visit to Videos. No queries or private account data
 * are written to disk. A new menu destination or account session discards it. */
internal class NativeYouTubeSearchVisit {
    val input = mutableStateOf("")
    val lastQuery = mutableStateOf("")
    val lastFilter = mutableStateOf("all")
    val page = mutableStateOf(YouTubeNativeSearchPage())
    val results = mutableStateOf<List<CatalogItem>>(emptyList())
    val status = mutableStateOf("")
    val failed = mutableStateOf(false)
    val failedMore = mutableStateOf(false)
    val filter = mutableStateOf("all")
    val categories = mutableStateOf(NativeYouTubeCategoryPage("US", emptyList()))
    val categoryStatus = mutableStateOf("")
    val viewedChannel = mutableStateOf<Pair<String, String>?>(null)
    val viewingPlaylist = mutableStateOf(false)
    val channelPage = mutableStateOf(YouTubeNativeSearchPage())
    val channelResults = mutableStateOf<List<CatalogItem>>(emptyList())
    val channelStatus = mutableStateOf("")
    val channelFailed = mutableStateOf(false)
    val channelFailedMore = mutableStateOf(false)
    val rootListState = LazyListState()
    val channelList = mutableStateOf(LazyListState())
}

@Composable
internal fun NativeYouTubeSearch(
    english: Boolean,
    account: NativeYouTubeAccount,
    onAuthorize: () -> Unit,
    onPlayQueue: ((List<CatalogItem>,Int,Boolean)->Unit)? = null,
    mode: String,
    onBack: () -> Unit,
    onPlay: (CatalogItem) -> Unit,
    visit: NativeYouTubeSearchVisit
) {
    val scope = rememberCoroutineScope()
    val uiLanguage = LocalNativeUiLanguage.current
    val accountContext = androidx.compose.ui.platform.LocalContext.current
    val localChannels = remember(accountContext) { NativeYouTubeLocalChannels.get(accountContext) }
    fun t(key: String) = NativeYouTubeSearchStrings.get(uiLanguage, key)
    fun x(key: String) = youtubeExtraSearchCopy(uiLanguage, key)
    var metadataBusy by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { localChannels.prune() }
    var localChannelError by remember { mutableStateOf(false) }
    var confirmClearLocal by remember { mutableStateOf(false) }

    var input by visit.input
    var lastQuery by visit.lastQuery
    var lastFilter by visit.lastFilter
    var page by visit.page
    var results by visit.results
    var status by visit.status
    var failed by visit.failed
    var failedMore by visit.failedMore
    var filter by visit.filter
    var categories by visit.categories
    var categoryStatus by visit.categoryStatus
    var busy by remember { mutableStateOf(false) }
    var categoryBusy by remember { mutableStateOf(false) }
    fun loadCategories() {
        if (busy || categoryBusy) return
        categoryBusy = true; categoryStatus = ""
        scope.launch {
            try {
                categories = NativeYouTubeSearchRepository.categories(uiLanguage)
                if (categories.items.isEmpty()) categoryStatus = t("unavailable")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { categoryStatus = youtubeSearchError(uiLanguage, e) }
            finally { categoryBusy = false }
        }
    }

    var viewedChannel by visit.viewedChannel
    var viewingPlaylist by visit.viewingPlaylist
    var channelPage by visit.channelPage
    var channelResults by visit.channelResults
    var channelStatus by visit.channelStatus
    var channelFailed by visit.channelFailed
    var channelFailedMore by visit.channelFailedMore
    var channelListState by visit.channelList
    var channelJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var channelGeneration by remember { mutableStateOf(0L) }

    fun leaveChannel() {
        channelGeneration++
        channelJob?.cancel()
        channelJob = null
        viewedChannel = null
        viewingPlaylist = false
        channelResults = emptyList()
        channelPage = YouTubeNativeSearchPage()
        channelStatus = ""
        channelFailed = false; channelFailedMore = false
    }

    fun searchChannel(channel: Pair<String, String>, more: Boolean = false, playlist: Boolean = false) {
        if (channelJob != null || (more && channelPage.nextPage.isBlank())) return
        if (viewedChannel != channel || viewingPlaylist != playlist) {
            channelResults = emptyList(); channelPage = YouTubeNativeSearchPage()
            channelListState = LazyListState()
        }
        viewedChannel = channel
        viewingPlaylist = playlist
        channelStatus = t("searching")
        channelFailed = false
        val generation = ++channelGeneration
        channelJob = scope.launch {
            try {
                val next = NativeYouTubeSearchRepository.search("", if (more) channelPage.nextPage else "",
                    channelId = if (playlist) null else channel.first, playlistId = if (playlist) channel.first else null)
                ensureActive()
                if (generation != channelGeneration) return@launch
                channelPage = next
                val combined = if (more) channelResults + next.videos else next.videos
                channelResults = if (playlist) combined else combined.distinctBy { it.id }
                channelStatus = "${channelResults.size} " + t("results")
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (generation == channelGeneration) channelStatus = "${channelResults.size} " + t("results")
                throw e
            } catch (e: Exception) {
                if (generation == channelGeneration) {
                    channelStatus = youtubeSearchError(uiLanguage, e)
                    channelFailed = true; channelFailedMore = more
                }
            } finally { if (generation == channelGeneration) channelJob = null }
        }
    }

    fun clearSearch() {
        results = emptyList(); page = YouTubeNativeSearchPage()
        lastQuery = ""; lastFilter = filter; status = ""; failed = false; failedMore = false
    }
    fun search(more: Boolean) {
        val q = if (more) lastQuery else input.trim()
        val requestFilter = if (more) lastFilter else filter
        if ((q.length < 2 && !(requestFilter.startsWith("category:") && q.isEmpty())) ||
            busy || categoryBusy || (more && (page.nextPage.isBlank() || requestFilter != filter || q != input.trim()))) return
        if (!more) clearSearch()
        busy = true; failed = false
        status = t("searching")
        scope.launch {
            try {
                val next = NativeYouTubeSearchRepository.search(q, if (more) page.nextPage else "", requestFilter)
                ensureActive()
                lastQuery = q; lastFilter = requestFilter
                page = next
                results = (if (more) results + next.videos else next.videos).distinctBy { it.category to it.id }
                status = "${results.size} " + t("results")
            } catch (e: kotlinx.coroutines.CancellationException) {
                status = "${results.size} " + t("results"); throw e
            } catch (e: Exception) {
                status = youtubeSearchError(uiLanguage, e)
                failed = true; failedMore = more
            } finally { busy = false }
        }
    }

    fun share(link: String) {
        accountContext.startActivity(android.content.Intent.createChooser(
            android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, link)
            }, NativeYouTubeRowStrings.get(uiLanguage, "shareVideo")))
    }
    fun channelRowActions(item: CatalogItem): List<CustomAccessibilityAction> = buildList {
        add(CustomAccessibilityAction(x("shareChannel")) { share(item.url); true })
        if (item.category == "youtube-channel") add(CustomAccessibilityAction(
            localChannelCopy(uiLanguage, if (localChannels.contains(item.id)) 2 else 1)) {
            localChannelError = !localChannels.toggle(item.id to item.title); true
        })
    }

    BackHandler(enabled = viewedChannel != null) { leaveChannel() }
    viewedChannel?.let { channel ->
        LazyColumn(Modifier.fillMaxSize(), state = channelListState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                TextButton(onClick = { leaveChannel() }) { Text(NativeUiText.get(uiLanguage, "back")) }
                Text(channel.second, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                if (!viewingPlaylist) TextButton(onClick = { localChannelError = !localChannels.toggle(channel) }) {
                    Text(localChannelCopy(uiLanguage, if (localChannels.contains(channel.first)) 2 else 1))
                }
                if (localChannelError) Text(localVideoCopy(uiLanguage,5), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                TextButton(onClick = {
                    nativeExternal(accountContext, "https://www.youtube.com/" + (if(viewingPlaylist)"playlist?list=" else "channel/") + channel.first)
                }) { Text(if (viewingPlaylist) x("open") else t("openChannel")) }
                if (channelStatus.isNotBlank()) Text(channelStatus, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (channelFailed) TextButton(enabled = channelJob == null, onClick = {
                    searchChannel(channel, channelFailedMore, viewingPlaylist)
                }) { Text(x("retry")) }
            }
            itemsIndexed(channelResults, key = { index, item -> "$index:${item.id}" }) { index, item ->
                NativeYouTubeListRow(item, english, account, onAuthorize, onPlay = {
                    if(onPlayQueue!=null)onPlayQueue(channelResults.toList(),index,false) else onPlay(item)
                })
            }
            if (channelPage.nextPage.isNotBlank() && !channelFailed) item {
                TextButton(enabled = channelJob == null, onClick = { searchChannel(channel, true, viewingPlaylist) }) { Text(t("tenMore")) }
            }
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), state = visit.rootListState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            TextButton(onClick = onBack) { Text(NativeUiText.get(uiLanguage, "back")) }
            Text(when (mode) {
                "subscriptions" -> t("subscriptions")
                "localChannels" -> localChannelCopy(uiLanguage, 0)
                else -> nativeVideoMenuText(uiLanguage, 3)
            }, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        }
        if (mode == "subscriptions") {
            if (account.authenticated) {
                item {
                    Button(enabled = !account.subscriptionsBusy, onClick = { scope.launch { account.loadSubscriptions() } }) { Text(t("channels")) }
                    if (account.subscriptionsBusy) Text(t("loading"))
                    if (account.subscriptionMessage.isNotBlank()) Text(account.subscriptionMessage, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                items(account.subscribedChannels.distinctBy { it.first }, key = { it.first }) { (id, title) ->
                    TextButton(onClick = { searchChannel(id to title) }) { Text(title) }
                }
                if (account.subscriptionsNextPageToken.isNotBlank()) item {
                    TextButton(enabled = !account.subscriptionsBusy, onClick = { scope.launch { account.loadSubscriptions(more = true) } }) { Text(t("tenChannels")) }
                }
            } else item { Button(onClick = onAuthorize) { Text(t("signIn")) } }
            return@LazyColumn
        }
        if (mode == "localChannels") {
            item {
                Text(localChannelCopy(uiLanguage,4))
                if (localChannels.entries.isEmpty()) Text(localChannelCopy(uiLanguage,5))
                else TextButton(onClick = { confirmClearLocal = true }) { Text(localVideoCopy(uiLanguage,6)) }
                if (localChannelError) Text(localVideoCopy(uiLanguage,5), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            items(localChannels.entries, key = { it.first }) { channel ->
                Column {
                    if (localChannels.needsRefresh(channel.first)) TextButton(enabled = !metadataBusy, onClick = {
                        metadataBusy = true
                        scope.launch { try { localChannelError = !localChannels.refresh(channel.first) }
                            catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (_: Exception) { localChannelError = true } finally { metadataBusy = false } }
                    }) { Text(NativeYouTubeMetadata.refreshCopy(uiLanguage)+": "+channel.second) }
                    TextButton(onClick = { searchChannel(channel) }) { Text(channel.second) }
                }
            }
            return@LazyColumn
        }
        item {
            OutlinedTextField(input, { if (!busy && it.take(150) != input) { input = it.take(150); clearSearch() } },
                modifier = Modifier.fillMaxWidth(), label = { Text(x("searchField")) },
                singleLine = true, enabled = !busy,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search(false) }))
            val baseKinds = listOf("all", "video", "channel", "playlist", "short", "live", "captions", "upcoming")
            val searchKinds = baseKinds + categories.items.map { "category:"+it.id+":"+categories.region }
            val searchKindLabels = baseKinds.map { kind ->
                when (kind) { "all" -> x("all"); "video", "channel" -> t(kind); else -> x(kind) }
            } + categories.items.map { x("category")+": "+it.title }
            ReaderCompactChoice(label = x("filter"), choices = searchKindLabels,
                selected = searchKinds.indexOf(filter).coerceAtLeast(0), english = english, enabled = !busy && !categoryBusy) { index ->
                val kind = searchKinds.getOrNull(index)
                if (!busy && kind != null && kind != filter) { filter = kind; clearSearch() }
            }
            if (categories.items.isEmpty()) TextButton(enabled = !busy && !categoryBusy, onClick = { loadCategories() }) { Text(x("loadCategories")) }
            if (categoryBusy) Text(t("searching"))
            if (categoryStatus.isNotBlank()) Text(categoryStatus, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Button(enabled = !busy && !categoryBusy && (input.trim().length >= 2 || filter.startsWith("category:") && input.isBlank()),
                onClick = { search(false) }, modifier = Modifier.fillMaxWidth()) { Text(nativeVideoMenuText(uiLanguage, 3)) }
            if (status.isNotEmpty()) Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (failed) {
                TextButton(enabled = !busy && !categoryBusy, onClick = { search(failedMore) }) { Text(x("retry")) }
                TextButton(enabled = input.trim().length >= 2, onClick = {
                    val url = android.net.Uri.parse("https://www.youtube.com/results").buildUpon()
                        .appendQueryParameter("search_query", input.trim()).build().toString()
                    nativeExternal(accountContext, url)
                }) { Text(x("direct")) }
            }
            if (localChannelError) Text(localVideoCopy(uiLanguage,5), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (results.isNotEmpty()) item {
            Text(x("resultsHeading"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        }
        val visibleResults = results.sortedBy { when (it.category) { "youtube-channel" -> 0; "youtube-playlist" -> 1; else -> 2 } }
        items(visibleResults, key = { it.category+":"+it.id }) { item ->
            if (item.category == "youtube-channel" || item.category == "youtube-playlist") {
                val playlist = item.category == "youtube-playlist"
                val rowActions = channelRowActions(item)
                TextButton(onClick = { searchChannel(item.id to item.title, playlist = playlist) },
                    modifier = Modifier.fillMaxWidth().semantics { customActions = rowActions }) {
                    Text(item.title + ". " + x(if (playlist) "playlistRow" else "channelRow"))
                }
            } else NativeYouTubeListRow(item = item, english = english, account = account, onAuthorize = onAuthorize, onPlay = {
                val videos = results.filter { it.category == "youtube" }
                val index = videos.indexOf(item)
                if (onPlayQueue != null && index >= 0) onPlayQueue(videos, index, false) else onPlay(item)
            })
        }
        if (page.nextPage.isNotBlank() && !failed) item {
            TextButton(enabled = !busy, onClick = { search(true) }) { Text(t("tenMore")) }
        }
    }
    if (confirmClearLocal) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmClearLocal = false }, title = { Text(localChannelCopy(uiLanguage,6)) },
        confirmButton = { TextButton(onClick = { localChannelError = !localChannels.clear(); confirmClearLocal = false }) { Text(localVideoCopy(uiLanguage,6)) } },
        dismissButton = { TextButton(onClick = { confirmClearLocal = false }) { Text(localVideoCopy(uiLanguage,8)) } })
}

internal fun youtubeExtraSearchCopy(language:String,key:String):String{
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return when(key){
        "all"->listOf("Todos","All","Tous","Alle","Tutti","Todos")
        "searchField"->listOf("Buscar en todo YouTube","Search all YouTube","Rechercher dans tout YouTube","Ganz YouTube durchsuchen","Cerca in tutto YouTube","Pesquisar em todo o YouTube")
        "retry"->listOf("Reintentar búsqueda","Retry search","Réessayer la recherche","Suche erneut versuchen","Riprova ricerca","Tentar pesquisa novamente")
        "direct"->listOf("Buscar directamente en YouTube","Search directly on YouTube","Rechercher directement sur YouTube","Direkt auf YouTube suchen","Cerca direttamente su YouTube","Pesquisar diretamente no YouTube")
        "resultsHeading"->listOf("Resultados de YouTube","YouTube results","Résultats YouTube","YouTube-Ergebnisse","Risultati YouTube","Resultados do YouTube")
        "channelRow"->listOf("Canal de YouTube","YouTube channel","Chaîne YouTube","YouTube-Kanal","Canale YouTube","Canal do YouTube")
        "playlistRow"->listOf("Lista de reproducción de YouTube","YouTube playlist","Playlist YouTube","YouTube-Wiedergabeliste","Playlist YouTube","Lista de reprodução do YouTube")
        "shareChannel"->listOf("Compartir enlace","Share link","Partager le lien","Link teilen","Condividi link","Partilhar ligação")
        "open"->listOf("Abrir lista en YouTube","Open playlist in YouTube","Ouvrir la playlist sur YouTube","Liste in YouTube öffnen","Apri playlist su YouTube","Abrir lista no YouTube")
        "filter"->listOf("Tipo de búsqueda","Search type","Type de recherche","Suchtyp","Tipo di ricerca","Tipo de pesquisa")
        "category"->listOf("Categoría","Category","Catégorie","Kategorie","Categoria","Categoria")
        "loadCategories"->listOf("Consultar categorías de YouTube","Load YouTube categories","Consulter les catégories YouTube","YouTube-Kategorien laden","Carica categorie YouTube","Consultar categorias do YouTube")
        "playlist"->listOf("Listas de reproducción","Playlists","Playlists","Wiedergabelisten","Playlist","Listas de reprodução")
        "short"->listOf("Vídeos cortos, menos de cuatro minutos","Short videos, under four minutes","Vidéos courtes, moins de quatre minutes","Kurze Videos, unter vier Minuten","Video brevi, meno di quattro minuti","Vídeos curtos, menos de quatro minutos")
        "live"->listOf("En directo","Live","En direct","Live","In diretta","Em direto")
        "upcoming"->listOf("Próximos directos","Upcoming live streams","Prochains directs","Bevorstehende Livestreams","Prossime dirette","Próximas transmissões em direto")
        "captions"->listOf("Con subtítulos","With captions","Avec sous-titres","Mit Untertiteln","Con sottotitoli","Com legendas")
        else->listOf("Abrir lista en YouTube","Open playlist in YouTube","Ouvrir la playlist sur YouTube","Liste in YouTube öffnen","Apri playlist su YouTube","Abrir lista no YouTube")
    }[i]
}
