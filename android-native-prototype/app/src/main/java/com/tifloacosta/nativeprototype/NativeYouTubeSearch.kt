package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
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

@Composable
fun NativeYouTubeSearch(
    english: Boolean,
    account: NativeYouTubeAccount,
    onAuthorize: () -> Unit,
    onPlayQueue: ((List<CatalogItem>,Int,Boolean)->Unit)? = null,
    mode: String,
    onBack: () -> Unit,
    onPlay: (CatalogItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    val uiLanguage = LocalNativeUiLanguage.current
    val accountContext = androidx.compose.ui.platform.LocalContext.current
    val localChannels=remember(accountContext){NativeYouTubeLocalChannels.get(accountContext)}
    var metadataBusy by remember{mutableStateOf(false)}
    androidx.compose.runtime.LaunchedEffect(Unit){localChannels.prune()}
    var localChannelError by remember{mutableStateOf(false)}
    var confirmClearLocal by remember{mutableStateOf(false)}

    var input by remember { mutableStateOf("") }
    var lastQuery by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(YouTubeNativeSearchPage()) }
    var results by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("video") }
    var categories by remember { mutableStateOf(NativeYouTubeCategoryPage("US",emptyList())) }
    var categoryBusy by remember { mutableStateOf(false) }
    var categoryStatus by remember { mutableStateOf("") }
    fun loadCategories(){
        if(busy||categoryBusy)return
        categoryBusy=true;categoryStatus=""
        scope.launch{
            try{
                categories=NativeYouTubeSearchRepository.categories(uiLanguage)
                if(categories.items.isEmpty())categoryStatus=NativeYouTubeSearchStrings.get(uiLanguage,"unavailable")
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){categoryStatus=youtubeSearchError(uiLanguage,e)}
            finally{categoryBusy=false}
        }
    }
    var viewedChannel by remember { mutableStateOf<Pair<String, String>?>(null) }
    var viewingPlaylist by remember { mutableStateOf(false) }
    var channelPage by remember { mutableStateOf(YouTubeNativeSearchPage()) }
    var channelResults by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var channelStatus by remember { mutableStateOf("") }
    var channelJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun leaveChannel() {
        channelJob?.cancel()
        channelJob = null
        viewedChannel = null
        viewingPlaylist = false
        channelResults = emptyList()
        channelPage = YouTubeNativeSearchPage()
        channelStatus = ""
    }

    fun searchChannel(channel: Pair<String, String>, more: Boolean = false, playlist:Boolean = false) {
        if (channelJob != null || (more && channelPage.nextPage.isBlank())) return
        viewedChannel = channel
        viewingPlaylist = playlist
        channelStatus = NativeYouTubeSearchStrings.get(uiLanguage, "searching")
        channelJob = scope.launch {
            try {
                val next = NativeYouTubeSearchRepository.search("", if (more) channelPage.nextPage else "",
                    channelId = if(playlist)null else channel.first, playlistId = if(playlist)channel.first else null)
                channelPage = next
                val combined = if (more) channelResults + next.videos else next.videos
                channelResults = if(playlist)combined else combined.distinctBy { it.id }
                channelStatus = "${channelResults.size} " + NativeYouTubeSearchStrings.get(uiLanguage, "results")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                channelStatus = youtubeSearchError(uiLanguage,e)
            } finally { if (viewedChannel == channel) channelJob = null }
        }
    }

    fun search(more: Boolean) {
        val q = if (more) lastQuery else input.trim()
        if ((q.length < 2 && !(filter.startsWith("category:") && q.isEmpty())) || busy || categoryBusy || (more && page.nextPage.isBlank())) return
        busy = true
        status = NativeYouTubeSearchStrings.get(uiLanguage, "searching")
        scope.launch {
            try {
                val next = NativeYouTubeSearchRepository.search(q, if (more) page.nextPage else "", filter)
                lastQuery = q
                page = next
                results = (if (more) results + next.videos else next.videos).distinctBy { it.category to it.id }
                status = "${results.size} " + NativeYouTubeSearchStrings.get(uiLanguage, "results")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                status = youtubeSearchError(uiLanguage,e)
            } finally { busy = false }
        }
    }

    BackHandler(enabled = viewedChannel != null) { leaveChannel() }
    viewedChannel?.let { channel ->
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { leaveChannel() }) { Text(NativeUiText.get(uiLanguage, "back")) }
            Text(channel.second, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            if(!viewingPlaylist) TextButton(onClick={localChannelError=!localChannels.toggle(channel)}){
                Text(localChannelCopy(uiLanguage,if(localChannels.contains(channel.first))2 else 1))
            }
            if(localChannelError)Text(localVideoCopy(uiLanguage,5),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})

            TextButton(onClick = {
                nativeExternal(accountContext, "https://www.youtube.com/" + (if(viewingPlaylist)"playlist?list=" else "channel/") + channel.first)
            }) { Text(if(viewingPlaylist)youtubeExtraSearchCopy(uiLanguage,"open") else NativeYouTubeSearchStrings.get(uiLanguage, "openChannel")) }
            if (channelStatus.isNotBlank()) Text(channelStatus, modifier = Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
            })
            LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                items(channelResults.size) { index ->
                    val item=channelResults[index]
                    NativeYouTubeListRow(item, english, account, onAuthorize, onPlay = {
                        if(onPlayQueue!=null)onPlayQueue(channelResults.toList(),index,false) else onPlay(item)
                    })
                }
                if (channelPage.nextPage.isNotBlank()) item {
                    TextButton(enabled = channelJob == null, onClick = { searchChannel(channel, true, viewingPlaylist) }) {
                        Text(NativeYouTubeSearchStrings.get(uiLanguage, "tenMore"))
                    }
                }
            }
        }
        return
    }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextButton(onClick = onBack) { Text(NativeUiText.get(uiLanguage, "back")) }
        Text(when (mode) {
            "subscriptions" -> NativeYouTubeSearchStrings.get(uiLanguage, "subscriptions")
            "localChannels" -> localChannelCopy(uiLanguage, 0)
            else -> nativeVideoMenuText(uiLanguage, 3)
        }, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        if (mode == "subscriptions") {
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
            return@Column
        }
        if(mode == "localChannels"){
            Text(localChannelCopy(uiLanguage,4))
            if(localChannels.entries.isEmpty())Text(localChannelCopy(uiLanguage,5))
            else{
                TextButton(onClick={confirmClearLocal=true}){Text(localVideoCopy(uiLanguage,6))}
                LazyColumn(Modifier.heightIn(max=220.dp)){
                    items(localChannels.entries,key={it.first}){channel->
                        if(localChannels.needsRefresh(channel.first))TextButton(enabled=!metadataBusy,onClick={
                            metadataBusy=true
                            scope.launch{try{localChannelError=!localChannels.refresh(channel.first)}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){localChannelError=true}finally{metadataBusy=false}}
                        }){Text(NativeYouTubeMetadata.refreshCopy(uiLanguage)+": "+channel.second)}
                        TextButton(onClick={searchChannel(channel)}){Text(channel.second)}
                    }
                }
            }
            if(localChannelError)Text(localVideoCopy(uiLanguage,5))
        }
        if(confirmClearLocal) androidx.compose.material3.AlertDialog(
            onDismissRequest={confirmClearLocal=false},
            title={Text(localChannelCopy(uiLanguage,6))},
            confirmButton={TextButton(onClick={localChannelError=!localChannels.clear();confirmClearLocal=false}){Text(localVideoCopy(uiLanguage,6))}},
            dismissButton={TextButton(onClick={confirmClearLocal=false}){Text(localVideoCopy(uiLanguage,8))}}
        )
        if (mode == "localChannels") return@Column
        val baseKinds = listOf("video", "channel", "playlist", "short", "live", "captions", "all", "upcoming")
        val searchKinds = baseKinds + categories.items.map { "category:"+it.id+":"+categories.region }
        val searchKindLabels = baseKinds.map { kind ->
            if (kind in setOf("video", "channel", "all")) NativeYouTubeSearchStrings.get(uiLanguage, kind)
            else youtubeExtraSearchCopy(uiLanguage, kind)
        } + categories.items.map { youtubeExtraSearchCopy(uiLanguage,"category")+": "+it.title }
        ReaderCompactChoice(
            label = youtubeExtraSearchCopy(uiLanguage, "filter"),
            choices = searchKindLabels,
            selected = searchKinds.indexOf(filter).coerceAtLeast(0),
            english = english,
            enabled = !busy && !categoryBusy
        ) { index ->
            val kind = searchKinds.getOrNull(index)
            if (!busy && kind != null && kind != filter) {
                filter = kind
                results = emptyList()
                page = YouTubeNativeSearchPage()
                status = ""
            }
        }
        if(categories.items.isEmpty())TextButton(enabled=!busy&&!categoryBusy,onClick={loadCategories()}){
            Text(youtubeExtraSearchCopy(uiLanguage,"loadCategories"))
        }
        if(categoryBusy)Text(NativeYouTubeSearchStrings.get(uiLanguage,"searching"))
        if(categoryStatus.isNotBlank())Text(categoryStatus,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        OutlinedTextField(input, { input = it.take(150) }, modifier = Modifier.fillMaxWidth(),
            label = { Text(NativeYouTubeSearchStrings.get(uiLanguage, "searchLabel")) },
            singleLine = true)
        Button(enabled = !busy && !categoryBusy && (input.trim().length >= 2 || filter.startsWith("category:") && input.isBlank()), onClick = { search(false) }) {
            Text(NativeYouTubeSearchStrings.get(uiLanguage, "search"))
        }
        if (status.isNotEmpty()) Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (results.isNotEmpty()) {
            LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                items(results, key = { it.category+":"+it.id }) { item ->
                    if (item.category == "youtube-channel") {
                        TextButton(onClick = { searchChannel(item.id to item.title) }) { Text(item.title) }
                    } else if(item.category=="youtube-playlist") {
                        TextButton(onClick={searchChannel(item.id to item.title,playlist=true)}){Text(youtubeExtraSearchCopy(uiLanguage,"playlist")+": "+item.title)}
                    } else NativeYouTubeListRow(item = item, english = english,
                        account = account, onAuthorize = onAuthorize,
                        onPlay = {
                            val index=results.indexOf(item)
                            if(onPlayQueue!=null && index>=0)onPlayQueue(results.toList(),index,false) else onPlay(item)
                        })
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

internal fun youtubeExtraSearchCopy(language:String,key:String):String{
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return when(key){
        "filter"->listOf("Tipo de búsqueda","Search type","Type de recherche","Suchtyp","Tipo di ricerca","Tipo de pesquisa")
        "category"->listOf("Categoría","Category","Catégorie","Kategorie","Categoria","Categoria")
        "loadCategories"->listOf("Consultar categorías de YouTube","Load YouTube categories","Consulter les catégories YouTube","YouTube-Kategorien laden","Carica categorie YouTube","Consultar categorias do YouTube")
        "playlist"->listOf("Listas de reproducción","Playlists","Playlists","Wiedergabelisten","Playlist","Listas de reprodução")
        "short"->listOf("Vídeos cortos","Short videos","Vidéos courtes","Kurze Videos","Video brevi","Vídeos curtos")
        "live"->listOf("En directo","Live","En direct","Live","In diretta","Em direto")
        "upcoming"->listOf("Próximos directos","Upcoming live streams","Prochains directs","Bevorstehende Livestreams","Prossime dirette","Próximas transmissões em direto")
        "captions"->listOf("Con subtítulos","With captions","Avec sous-titres","Mit Untertiteln","Con sottotitoli","Com legendas")
        else->listOf("Abrir lista en YouTube","Open playlist in YouTube","Ouvrir la playlist sur YouTube","Liste in YouTube öffnen","Apri playlist su YouTube","Abrir lista no YouTube")
    }[i]
}
