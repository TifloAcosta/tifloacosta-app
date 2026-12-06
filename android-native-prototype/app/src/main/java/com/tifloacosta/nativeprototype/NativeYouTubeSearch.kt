package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class YouTubeNativeSearchPage(
    val videos: List<CatalogItem> = emptyList(),
    val nextPage: String = ""
)

object NativeYouTubeSearchRepository {
    suspend fun search(query: String, token: String = "", filter: String = "video", channelId: String? = null): YouTubeNativeSearchPage =
        withContext(Dispatchers.IO) {
            require(filter in setOf("video", "channel", "all"))
            val base = "https://youtube-auth.tifloacosta.com"
            val url = if (channelId == null) {
                require(query.trim().length >= 2 && query.length <= 150)
                StringBuilder("$base/search?q=").append(URLEncoder.encode(query.trim(), "UTF-8"))
                    .append("&filter=").append(filter)
            } else {
                require(channelId.matches(Regex("UC[A-Za-z0-9_-]{22}")))
                StringBuilder("$base/channel-videos?channelId=").append(channelId)
            }
            if (token.isNotBlank()) url.append("&pageToken=")
                .append(URLEncoder.encode(token, "UTF-8"))
            val connection = (URL(url.toString()).openConnection() as HttpURLConnection)
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
            connection.instanceFollowRedirects = false
            try {
                check(connection.responseCode == 200) { "YouTube search unavailable" }
                val input = connection.inputStream.use { stream ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var count = 0
                    while (true) {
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
                    val id = obj.optString(if (channel) "channelId" else "id")
                    val valid = if (channel) id.matches(Regex("UC[A-Za-z0-9_-]{22}"))
                    else id.matches(Regex("[A-Za-z0-9_-]{11}"))
                    if (!valid) return@mapNotNull null
                    val path = if (channel) "channel/" else "watch?v="
                    CatalogItem(
                        id = id, title = obj.optString("title"),
                        language = "es", category = if (channel) "youtube-channel" else "youtube",
                        categories = listOf("youtube"),
                        summary = obj.optString("description"),
                        url = "https://www.youtube.com/" + path + id
                    )
                }
                YouTubeNativeSearchPage(list, input.optString("nextPageToken"))
            } finally { connection.disconnect() }
        }
}

@Composable
fun NativeYouTubeSearch(
    english: Boolean,
    account: NativeYouTubeAccount,
    onAuthorize: () -> Unit,
    onPlay: (CatalogItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    val uiLanguage = LocalNativeUiLanguage.current
    val accountContext = androidx.compose.ui.platform.LocalContext.current
    var input by remember { mutableStateOf("") }
    var lastQuery by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(YouTubeNativeSearchPage()) }
    var results by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("video") }
    var viewedChannel by remember { mutableStateOf<Pair<String, String>?>(null) }
    var channelPage by remember { mutableStateOf(YouTubeNativeSearchPage()) }
    var channelResults by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var channelStatus by remember { mutableStateOf("") }
    var channelJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun leaveChannel() {
        channelJob?.cancel()
        channelJob = null
        viewedChannel = null
        channelResults = emptyList()
        channelPage = YouTubeNativeSearchPage()
        channelStatus = ""
    }

    fun searchChannel(channel: Pair<String, String>, more: Boolean = false) {
        if (channelJob != null || (more && channelPage.nextPage.isBlank())) return
        viewedChannel = channel
        channelStatus = NativeYouTubeSearchStrings.get(uiLanguage, "searching")
        channelJob = scope.launch {
            try {
                val next = NativeYouTubeSearchRepository.search("", if (more) channelPage.nextPage else "", channelId = channel.first)
                channelPage = next
                channelResults = (if (more) channelResults + next.videos else next.videos).distinctBy { it.id }
                channelStatus = "${channelResults.size} " + NativeYouTubeSearchStrings.get(uiLanguage, "results")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                channelStatus = NativeYouTubeSearchStrings.get(uiLanguage, "unavailable")
            } finally { if (viewedChannel == channel) channelJob = null }
        }
    }

    fun search(more: Boolean) {
        val q = if (more) lastQuery else input.trim()
        if (q.length < 2 || busy || (more && page.nextPage.isBlank())) return
        busy = true
        status = NativeYouTubeSearchStrings.get(uiLanguage, "searching")
        scope.launch {
            try {
                val next = NativeYouTubeSearchRepository.search(q, if (more) page.nextPage else "", filter)
                lastQuery = q
                page = next
                results = (if (more) results + next.videos else next.videos).distinctBy { it.id }
                status = "${results.size} " + NativeYouTubeSearchStrings.get(uiLanguage, "results")
            } catch (_: Exception) {
                status = NativeYouTubeSearchStrings.get(uiLanguage, "unavailable")
            } finally { busy = false }
        }
    }

    BackHandler(enabled = viewedChannel != null) { leaveChannel() }
    viewedChannel?.let { channel ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { leaveChannel() }) { Text(NativeUiText.get(uiLanguage, "back")) }
            Text(channel.second, style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = {
                nativeExternal(accountContext, "https://www.youtube.com/channel/" + channel.first)
            }) { Text(NativeYouTubeSearchStrings.get(uiLanguage, "openChannel")) }
            if (channelStatus.isNotBlank()) Text(channelStatus, modifier = Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
            })
            LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                items(channelResults, key = { it.id }) { item ->
                    NativeYouTubeListRow(item, english, account, onAuthorize, onPlay = { onPlay(item) })
                }
                if (channelPage.nextPage.isNotBlank()) item {
                    TextButton(enabled = channelJob == null, onClick = { searchChannel(channel, true) }) {
                        Text(NativeYouTubeSearchStrings.get(uiLanguage, "tenMore"))
                    }
                }
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(NativeYouTubeSearchStrings.get(uiLanguage, "subscriptions"),
            style = MaterialTheme.typography.titleMedium)
        if (account.authenticated) {
            Button(enabled = !account.subscriptionsBusy,
                onClick = { scope.launch { account.loadSubscriptions() } }) {
                Text(NativeYouTubeSearchStrings.get(uiLanguage, "channels"))
            }
            account.subscribedChannels.forEach { (id, title) ->
                TextButton(onClick = { searchChannel(id to title) }) { Text(title) }
            }
            if (account.subscriptionsNextPageToken.isNotBlank()) {
                TextButton(enabled = !account.subscriptionsBusy,
                    onClick = { scope.launch { account.loadSubscriptions(more = true) } }) {
                    Text(NativeYouTubeSearchStrings.get(uiLanguage, "tenChannels"))
                }
            }
            if (account.subscriptionsBusy) {
                Text(NativeYouTubeSearchStrings.get(uiLanguage, "loading"))
            }
            if (account.subscriptionMessage.isNotBlank()) Text(account.subscriptionMessage)
        } else {
            Button(onClick = onAuthorize) {
                Text(NativeYouTubeSearchStrings.get(uiLanguage, "signIn"))
            }
        }
        Text(NativeYouTubeSearchStrings.get(uiLanguage, "publicSearch"),
            style = MaterialTheme.typography.titleMedium)
        for (kind in listOf("video", "channel", "all")) {
            TextButton(enabled = !busy, onClick = {
                if (filter != kind) {
                    filter = kind; results = emptyList(); page = YouTubeNativeSearchPage(); status = ""
                }
            }, modifier = Modifier.semantics { selected = filter == kind }) {
                Text(NativeYouTubeSearchStrings.get(uiLanguage, kind))
            }
        }
        OutlinedTextField(input, { input = it.take(150) }, modifier = Modifier.fillMaxWidth(),
            label = { Text(NativeYouTubeSearchStrings.get(uiLanguage, "searchLabel")) },
            singleLine = true)
        Button(enabled = !busy && input.trim().length >= 2, onClick = { search(false) }) {
            Text(NativeYouTubeSearchStrings.get(uiLanguage, "search"))
        }
        if (status.isNotEmpty()) Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (results.isNotEmpty()) {
            LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                items(results, key = { it.id }) { item ->
                    if (item.category == "youtube-channel") {
                        TextButton(onClick = { searchChannel(item.id to item.title) }) { Text(item.title) }
                    } else NativeYouTubeListRow(item = item, english = english,
                        account = account, onAuthorize = onAuthorize,
                        onPlay = { onPlay(item) })
                }
                if (page.nextPage.isNotBlank()) {
                    item { TextButton(enabled = !busy, onClick = { search(true) }) {
                        Text(NativeYouTubeSearchStrings.get(uiLanguage, "tenMore"))
                    } }
                }
            }
        }
    }
}
