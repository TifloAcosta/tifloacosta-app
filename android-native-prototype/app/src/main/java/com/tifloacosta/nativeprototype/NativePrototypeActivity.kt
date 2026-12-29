package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion

object PrototypeNavigation {
    const val HOME = -1
    const val NEWS = 0
    const val RESOURCES = 1
    const val VIDEOS = 2
    const val READER = 3
    const val MUSIC = 1001
    const val CINEMA = 1002
    fun parentOf(destination: Int): Int = HOME
}

class NativePrototypeActivity : ComponentActivity() {
    private fun acceptSharedFiles(incoming: Intent?) {
        NativeIncomingShares.accept(applicationContext, incoming)
    }
    val youTubeAccount by lazy { NativeYouTubeAccount(applicationContext) }
    private var oauthCallback by mutableStateOf<Uri?>(null)
    private var requestedReaderBookId by mutableStateOf<String?>(null)
    private var requestedSection by mutableStateOf<String?>(null)
    private var selectedLanguage by mutableStateOf("")
    private var selectedTheme by mutableStateOf("system")
    private var selectedVisual by mutableStateOf(NativeVisualPreferences())
    private var adjustableMenus by mutableStateOf(false)
    private val settings by lazy { getSharedPreferences("native-app-settings-v1", MODE_PRIVATE) }
    private val settingsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == "language") selectedLanguage = prefs.getString("language", "").orEmpty()
        if (key == "theme") selectedTheme = prefs.getString("theme", "system").orEmpty()
        if (key != null && key in NativeVisualPreferences.keys) selectedVisual = NativeVisualPreferences.read(prefs)
        if (key == "adjustable-menus") adjustableMenus = prefs.getBoolean("adjustable-menus", false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedLanguage = settings.getString("language", "").orEmpty()
        selectedTheme = settings.getString("theme", "system").orEmpty()
        selectedVisual = NativeVisualPreferences.read(settings)
        adjustableMenus = settings.getBoolean("adjustable-menus", false)
        settings.registerOnSharedPreferenceChangeListener(settingsListener)
        if (intent?.action == Intent.ACTION_VIEW) oauthCallback = intent?.data
        requestedReaderBookId = intent?.getStringExtra("tiflolector-open-book")
            ?.takeIf { it.isNotBlank() }
        if (savedInstanceState == null) acceptSharedFiles(intent)
        requestedSection = intent?.getStringExtra("tifloacosta-open-section")
        setContent {
            LaunchedEffect(Unit) { NativeTemporaryCache.automaticIfDue(applicationContext) }
            val systemDark = isSystemInDarkTheme()
            val dark = nativeBrandIsDark(selectedTheme, systemDark)
            val brandColors = remember(selectedTheme, systemDark) {
                nativeBrandColorScheme(selectedTheme, systemDark)
            }
            SideEffect { applyBrandSystemBars(brandColors.background.toArgb(), dark) }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalNativeUiLanguage provides NativeUiText.normalize(selectedLanguage), LocalNativeAdjustableMenus provides adjustableMenus, LocalDensity provides Density(
                density.density,
                nativeVisualFontScale(density.fontScale, selectedVisual.textSize)
            )) {
                MaterialTheme(colorScheme = brandColors, typography = nativeVisualTypography(selectedVisual)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        // Apply and consume the top inset before any section draws its own toolbar.
                        Column(Modifier.fillMaxSize().statusBarsPadding()) {
                            androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxWidth()) {
                                PrototypeHome(
                                    languageOverride = selectedLanguage,
                                    account = youTubeAccount,
                                    callback = oauthCallback,
                                    onCallbackHandled = { oauthCallback = null },
                                    requestedReaderBookId = requestedReaderBookId,
                                    onReaderRequestHandled = { requestedReaderBookId = null },
                                    requestedSection = requestedSection,
                                    onRequestedSectionHandled = { requestedSection = null },
                                    inboxRequest = NativeIncomingShares.request,
                                    onSignIn = {
                                        if (packageName == "com.tifloacosta.app.pruebas") {
                                            android.widget.Toast.makeText(this@NativePrototypeActivity,
                                                "Inicio de sesión de YouTube no disponible en esta versión de pruebas.",
                                                android.widget.Toast.LENGTH_LONG).show()
                                        } else {
                                            val url = youTubeAccount.startAuthorization()
                                            startActivity(Intent(Intent.ACTION_VIEW, url))
                                        }
                                    }
                                )
                            }
                            NativeStreamTransport()
                        }
                    }
                }
            }
        }
    }

    // Android 15+ may draw the system bars edge-to-edge; keep icon appearance
    // synchronized with the Compose canvas. Older devices need explicit colors.
    @Suppress("DEPRECATION")
    private fun applyBrandSystemBars(background: Int, dark: Boolean) {
        window.statusBarColor = background
        window.navigationBarColor =
            if (android.os.Build.VERSION.SDK_INT >= 26) background else android.graphics.Color.BLACK
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            if (android.os.Build.VERSION.SDK_INT >= 26) isAppearanceLightNavigationBars = !dark
        }
    }

    override fun onDestroy() {
        settings.unregisterOnSharedPreferenceChangeListener(settingsListener)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptSharedFiles(intent)
        requestedSection = intent.getStringExtra("tifloacosta-open-section")
        if (intent.action == Intent.ACTION_VIEW) oauthCallback = intent.data
        intent.getStringExtra("tiflolector-open-book")
            ?.takeIf { it.isNotBlank() }?.let { requestedReaderBookId = it }
    }
}

@Composable
private fun AdjustableSelector(
    label: String,
    choices: List<String>,
    selected: Int,
    english: Boolean,
    onSelected: (Int) -> Unit
) {
    ReaderCompactChoice(label, choices, selected, onSelected = onSelected)
}

@Composable
private fun PrototypeHome(
    languageOverride: String,
    account: NativeYouTubeAccount,
    callback: Uri?,
    onCallbackHandled: () -> Unit,
    requestedReaderBookId: String?,
    onReaderRequestHandled: () -> Unit,
    requestedSection: String?,
    onRequestedSectionHandled: () -> Unit,
    inboxRequest: String?,
    onSignIn: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(callback) {
        if (callback != null) {
            account.acceptCallback(callback)
            onCallbackHandled()
        }
    }
    LaunchedEffect(Unit) { account.checkSession() }
    val language = NativeUiText.normalize(languageOverride, Locale.getDefault().language)
    val english = language == "en"
    var loaded by remember { mutableStateOf(CatalogLoad(Catalog())) }
    var loading by remember { mutableStateOf(true) }
    var mediaLoad by remember { mutableStateOf(MediaLoad()) }
    var mediaLoading by remember { mutableStateOf(true) }
    var mediaRefresh by remember { mutableIntStateOf(0) }
    var mediaActionNotice by remember { mutableStateOf("") }
    var section by rememberSaveable { mutableIntStateOf(PrototypeNavigation.HOME) }
    var homeSearchText by rememberSaveable { mutableStateOf("") }
    var searchInitialText by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    fun submitHomeSearch() {
        val term = NativeHomeSearch.submittedQuery(homeSearchText) ?: return
        focusManager.clearFocus()
        searchInitialText = term
        section = NativeDestinations.SEARCH
    }
    var personalNewsOpen by rememberSaveable { mutableStateOf(false) }
    val newsScreenState = rememberSaveableStateHolder()
    var videoPage by rememberSaveable { mutableStateOf("menu") }
    // The full-screen player temporarily removes the search UI. Keep only the
    // current visit in memory; private subscription browsing is session-bound.
    val videoSearchVisit = remember(section, videoPage, if (videoPage == "subscriptions") account.sessionGeneration else 0L) {
        NativeYouTubeSearchVisit()
    }
    LaunchedEffect(requestedReaderBookId) {
        if (requestedReaderBookId != null) section = PrototypeNavigation.READER
    }
    LaunchedEffect(requestedSection) {
        when (requestedSection) {
            "reader" -> section = PrototypeNavigation.READER
            "videos" -> { videoPage = "menu"; section = PrototypeNavigation.VIDEOS }
            "search" -> { searchInitialText = ""; section = NativeDestinations.SEARCH }
            "contact" -> section = NativeDestinations.CONTACT
        }
        if (requestedSection != null) onRequestedSectionHandled()
    }
    var initialSharedText by rememberSaveable { mutableStateOf("") }
    var inboxBookId by rememberSaveable { mutableStateOf<String?>(null) }
    var inboxActionSection by rememberSaveable { mutableStateOf<Int?>(null) }
    fun returnFromSection() {
        if (section == NativeDestinations.DOWNLOADS && inboxActionSection == NativeDestinations.DOWNLOADS) {
            newsScreenState.removeState("shared-downloads")
            initialSharedText = ""
        }
        if (section == inboxActionSection) { inboxActionSection = null; section = NativeDestinations.INBOX }
        else section = PrototypeNavigation.HOME
    }
    var inboxReturnSection by rememberSaveable { mutableIntStateOf(PrototypeNavigation.HOME) }
    var handledInboxRequest by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(inboxRequest) {
        if (inboxRequest != null && inboxRequest != handledInboxRequest) {
            handledInboxRequest = inboxRequest
            if (section != NativeDestinations.INBOX) inboxReturnSection = section
            section = NativeDestinations.INBOX
        }
    }
    var mediaIndex by rememberSaveable { mutableIntStateOf(0) }
    var mediaSourceIndex by rememberSaveable { mutableIntStateOf(0) }
    var mediaLanguageIndex by rememberSaveable { mutableIntStateOf(0) }
    var visibleCount by rememberSaveable { mutableIntStateOf(10) }
    var selectedMediaItem by remember { mutableStateOf<MediaItem?>(null) }
    var playingMediaItem by remember { mutableStateOf<MediaItem?>(null) }
    var videoQueue by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var videoQueueIndex by remember { mutableIntStateOf(-1) }
    var videoQueuePrivate by remember { mutableStateOf(false) }
    var videoQueueSession by remember { mutableStateOf(account.sessionGeneration) }
    var videoQueueAutoStart by remember { mutableStateOf(false) }
    var videoPlaybackSerial by remember { mutableIntStateOf(0) }
    fun closeVideo(){videoPlaybackSerial++;playingMediaItem=null;videoQueue=emptyList();videoQueueIndex=-1;videoQueuePrivate=false;videoQueueAutoStart=false}
    fun startVideoQueue(items:List<CatalogItem>, index:Int, privateCollection:Boolean){
        val entries=items.mapIndexedNotNull { sourceIndex,item ->
            val url=item.url.ifBlank { if(item.id.matches(Regex("[A-Za-z0-9_-]{11}"))) "https://www.youtube.com/watch?v="+item.id else "" }
            if(MediaLogic.youTubeVideoId(url)==null) null else sourceIndex to MediaItem(item.id,"video",item.title,"YouTube","https://www.youtube.com/",url,"",item.language,item.newsDate,item.summary)
        }
        val selected=entries.indexOfFirst{it.first==index}
        if(selected<0 || (privateCollection && !account.authenticated))return
        videoQueue=entries.map{it.second};videoQueueIndex=selected;videoQueuePrivate=privateCollection
        videoQueueSession=account.sessionGeneration;videoQueueAutoStart=false;videoPlaybackSerial++
        playingMediaItem=videoQueue[selected]
    }
    fun moveVideoQueue(delta:Int, expectedSerial:Int){
        if(expectedSerial!=videoPlaybackSerial)return
        if(videoQueuePrivate && (videoQueueSession!=account.sessionGeneration || !account.authenticated)){closeVideo();return}
        val next=videoQueueIndex+delta
        if(next !in videoQueue.indices || videoQueueIndex !in videoQueue.indices)return
        videoQueueIndex=next;videoQueueAutoStart=true;videoPlaybackSerial++
        playingMediaItem=videoQueue[next]
    }
    LaunchedEffect(account.sessionGeneration){
        if(videoQueuePrivate && videoQueueSession!=account.sessionGeneration)closeVideo()
    }
    var localVideosOpen by rememberSaveable { mutableStateOf(false) }
    var resumeVideosOpen by rememberSaveable { mutableStateOf(false) }
    var channelUpdatesOpen by rememberSaveable { mutableStateOf(false) }
    var localChannelUpdates by rememberSaveable { mutableStateOf(false) }
    val videoUpdatesVisit = remember(section, channelUpdatesOpen, localChannelUpdates,
        if (localChannelUpdates) 0L else account.sessionGeneration) { NativeYouTubeUpdatesVisit() }
    val savedVideoListState = remember(section, localVideosOpen) { LazyListState() }
    val resumeVideoListState = remember(section, resumeVideosOpen, account.sessionGeneration) { LazyListState() }
    val editorialVideoListState = remember(section, videoPage) { LazyListState() }
    val accountCollectionsVisit = remember(section, videoPage, account.sessionGeneration, account.authenticated) {
        NativeYouTubeAccountCollectionVisit()
    }


    var catalogRefresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(catalogRefresh) {
        loading = true
        loaded = CatalogRepository.load(context)
        loading = false
    }
    LaunchedEffect(mediaRefresh) {
        mediaLoading = true
        try { mediaLoad = MediaRepository.load(context) }
        finally { mediaLoading = false }
    }

    // Editorial material stays in its source language; changing the app
    // interface must not hide publications in another language.
    val news = loaded.catalog.news
    val resources = loaded.catalog.resources
    val videoCatalog = loaded.catalog.videos
    val mediaSourceChoices = listOf(NativeNewsResourcesStrings.get(language, "allSources")) +
        MediaLogic.sources(mediaLoad.items, mediaIndex)
    val mediaSource = mediaSourceChoices.getOrNull(mediaSourceIndex)?.takeIf { mediaSourceIndex > 0 }
    val filteredMedia = MediaLogic.select(mediaLoad.items, mediaIndex, mediaSource, mediaLanguageIndex)
    val mediaListState = remember(section, mediaIndex, mediaSourceIndex, mediaLanguageIndex) { LazyListState() }
    LaunchedEffect(mediaSourceChoices) {
        if (mediaSourceIndex !in mediaSourceChoices.indices) mediaSourceIndex = 0
    }
    val mediaLanguages = listOf("allLanguages", "spanish", "english").map {
        NativeNewsResourcesStrings.get(language, it)
    }

    val mediaChoices = listOf("mediaCategories", "mediaPodcasts", "mediaChannels", "mediaAll").map {
        NativeNewsResourcesStrings.get(language, it)
    }

    val title = if (context.packageName == "com.tifloacosta.app") "TifloAcosta"
        else if (context.packageName == "com.tifloacosta.app.pruebas") "TifloAcosta Pruebas"
        else NativeHomeAdjustableStrings.get(language, "trial")
    val first = NativeUiText.get(language, "news")
    val second = NativeUiText.get(language, "resources")
    val third = NativeUiText.get(language, "videos")
    val readerLabel = "TifloLector"

    BackHandler(enabled = playingMediaItem != null) { closeVideo() }

    BackHandler(
        enabled = section != PrototypeNavigation.HOME &&
            selectedMediaItem == null && playingMediaItem == null
    ) {
        if (section == PrototypeNavigation.NEWS && mediaIndex != 0) {
            mediaIndex = 0
        } else if (section == PrototypeNavigation.VIDEOS && videoPage != "menu") {
            videoPage = "menu"
        } else if (section == NativeDestinations.INBOX) section = inboxReturnSection
        else returnFromSection()
    }

    if(section == PrototypeNavigation.VIDEOS && localVideosOpen && playingMediaItem == null) {
        val saved = remember(context){NativeYouTubeLocalLibrary.get(context)}
        val metadataScope=rememberCoroutineScope()
        var metadataBusy by remember{mutableStateOf(false)}
        LaunchedEffect(Unit){saved.prune()}
        var confirmClear by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf(false) }
        BackHandler { localVideosOpen=false }
        Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            TextButton(onClick={localVideosOpen=false}){Text(localVideoCopy(language,9))}
            Text(localVideoCopy(language,0),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics{heading()})
            Text(localVideoCopy(language,3))
            if(saved.entries.isEmpty()) Text(localVideoCopy(language,4))
            else TextButton(onClick={confirmClear=true}){Text(localVideoCopy(language,6))}
            if(error) Text(localVideoCopy(language,5),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
            LazyColumn(Modifier.weight(1f), state = savedVideoListState){
                itemsIndexed(saved.entries,key={_,entry->entry.id}){_,entry->
                    val item=CatalogItem(entry.id,entry.title,"","",emptyList(),"","https://www.youtube.com/watch?v="+entry.id)
                    if(!NativeYouTubeMetadata.current(entry.metadataAt))TextButton(enabled=!metadataBusy,onClick={
                        metadataBusy=true
                        metadataScope.launch{try{error=!saved.refresh(entry.id)}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){error=true}finally{metadataBusy=false}}
                    }){Text(NativeYouTubeMetadata.refreshCopy(language)+": "+entry.title)}
                    NativeYouTubeListRow(item,english,account,onSignIn,onPlay={playingMediaItem=entry.media()})
                    TextButton(onClick={error=!saved.remove(entry.id)}){Text(localVideoCopy(language,2)+": "+entry.title)}
                }
            }
        }
        if(confirmClear) AlertDialog(
            onDismissRequest={confirmClear=false},
            title={Text(localVideoCopy(language,7))},
            confirmButton={TextButton(onClick={error=!saved.clear();confirmClear=false}){Text(localVideoCopy(language,6))}},
            dismissButton={TextButton(onClick={confirmClear=false}){Text(localVideoCopy(language,8))}}
        )
        return
    }

    if(section == PrototypeNavigation.VIDEOS && resumeVideosOpen && playingMediaItem==null){
        val history=remember(context){NativeYouTubeResume.get(context)}
        val metadataScope=rememberCoroutineScope()
        var metadataBusy by remember{mutableStateOf(false)}
        var confirmClear by remember{mutableStateOf(false)}
        var confirmDisable by remember{mutableStateOf(false)}
        var error by remember{mutableStateOf(false)}
        LaunchedEffect(Unit){history.prune()}
        BackHandler{resumeVideosOpen=false}
        Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            TextButton(onClick={resumeVideosOpen=false}){Text(localVideoCopy(language,9))}
            Text(resumeCopy(language,0),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics{heading()})
            Text(resumeCopy(language,2))
            if(account.authenticated){
                Text(resumeCopy(language,7))
                if(history.enabled)TextButton(onClick={confirmDisable=true}){Text(resumeCopy(language,6))}
                if(history.enabled)TextButton(onClick={confirmClear=true}){Text(localVideoCopy(language,6))}
            }
            else {
                if(!history.enabled)TextButton(onClick={error=!history.setRecording(true)}){Text(resumeCopy(language,1))}
                else{
                    TextButton(onClick={confirmDisable=true}){Text(resumeCopy(language,6))}
                    if(history.entries.isEmpty())Text(resumeCopy(language,3))
                    else TextButton(onClick={confirmClear=true}){Text(localVideoCopy(language,6))}
                    LazyColumn(Modifier.weight(1f), state = resumeVideoListState){
                        itemsIndexed(history.entries,key={_,entry->entry.id}){_,entry->
                            if(!NativeYouTubeMetadata.current(entry.metadataAt))TextButton(enabled=!metadataBusy,onClick={
                                metadataBusy=true
                                metadataScope.launch{try{error=!history.refresh(entry.id)}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){error=true}finally{metadataBusy=false}}
                            }){Text(NativeYouTubeMetadata.refreshCopy(language)+": "+entry.title)}
                            TextButton(onClick={playingMediaItem=entry.media()}){
                                Text(entry.title+", "+resumeCopy(language,5)+" "+(entry.seconds.toLong()/60)+":"+((entry.seconds.toLong()%60).toString().padStart(2,'0')))
                            }
                            TextButton(onClick={error=!history.remove(entry.id)}){Text(resumeCopy(language,4)+": "+entry.title)}
                        }
                    }
                }
            }
            if(error)Text(localVideoCopy(language,5),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        }
        if(confirmClear || confirmDisable)AlertDialog(
            onDismissRequest={confirmClear=false;confirmDisable=false},
            title={Text(resumeCopy(language,8))},
            confirmButton={TextButton(onClick={
                error=if(confirmDisable)!history.setRecording(false) else !history.clear()
                confirmClear=false;confirmDisable=false
            }){Text(localVideoCopy(language,6))}},
            dismissButton={TextButton(onClick={confirmClear=false;confirmDisable=false}){Text(localVideoCopy(language,8))}}
        )
        return
    }

    if(section == PrototypeNavigation.VIDEOS && channelUpdatesOpen && playingMediaItem==null){
        NativeYouTubeChannelUpdates(language,english,account,onSignIn,
            onBack={channelUpdatesOpen=false},onPlay={item->
                playingMediaItem=MediaItem(item.id,"video",item.title,"YouTube",
                    "https://www.youtube.com/",item.url,"",item.language,item.newsDate,item.summary)
            },localOnly=localChannelUpdates,visit=videoUpdatesVisit)
        return
    }

    val activeVideo = playingMediaItem
    if (activeVideo != null) {
        val queued=videoQueueIndex in videoQueue.indices && videoQueue[videoQueueIndex]==activeVideo &&
            (!videoQueuePrivate || (account.authenticated && videoQueueSession==account.sessionGeneration))
        if(videoQueuePrivate && !queued) {
            LaunchedEffect(Unit){closeVideo()}
            return
        }
        val playerSerial=videoPlaybackSerial
        key(playerSerial,activeVideo.originalUrl) {
            NativeYouTubePlayer(
                item = activeVideo,
                english = english,
                account = account,
                onAuthorize = onSignIn,
                onBack = { closeVideo() },
                queuePosition = if(queued) (videoQueueIndex+1 to videoQueue.size) else null,
                onPreviousVideo = if(queued && videoQueueIndex>0) ({moveVideoQueue(-1,playerSerial)}) else null,
                onNextVideo = if(queued && videoQueueIndex<videoQueue.lastIndex) ({moveVideoQueue(1,playerSerial)}) else null,
                autoStart = queued && videoQueueAutoStart
            )
        }
        return
    }

    if (section == PrototypeNavigation.VIDEOS && videoPage in setOf("search", "subscriptions", "localChannels", "accountCollections")) {
        fun playVideo(item: CatalogItem) {
            closeVideo()
            playingMediaItem = MediaItem(item.id, "video", item.title, "YouTube", "https://www.youtube.com/",
                item.url, "", item.language, item.newsDate, item.summary)
        }
        Scaffold { inner ->
            Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).padding(horizontal = 16.dp)) {
                if (videoPage == "accountCollections") {
                    Column(Modifier.verticalScroll(accountCollectionsVisit.outerScroll)) {
                        NativeYouTubeAccountCollections(account, language, english, onSignIn, ::playVideo,
                            ::startVideoQueue, visit = accountCollectionsVisit) { videoPage = "menu" }
                    }
                } else key(videoPage) {
                    NativeYouTubeSearch(english, account, onSignIn, onPlayQueue = ::startVideoQueue,
                        mode = videoPage, onBack = { videoPage = "menu" }, onPlay = ::playVideo, visit = videoSearchVisit)
                }
            }
        }
        return
    }

    if (section == PrototypeNavigation.NEWS && personalNewsOpen) {
        NativePersonalNewsScreen(language) { personalNewsOpen = false }
        return
    }

    if (section == PrototypeNavigation.NEWS && mediaIndex == 0) {
        newsScreenState.SaveableStateProvider("editorial-news") {
            NativeEditorialNewsScreen(language, news, loading, loaded.status,
                onRefresh = { catalogRefresh++ },
                onPersonal = { personalNewsOpen = true },
                onMedia = { mediaIndex = it; mediaSourceIndex = 0; visibleCount = 10 },
                onVideo = { item, url ->
                    closeVideo()
                    playingMediaItem = MediaItem(item.id, "video", item.title, item.sourceName,
                        "", url, "", item.language, item.publishedAt, item.summary)
                },
                onBack = { section = PrototypeNavigation.HOME })
        }
        return
    }

    if (section == PrototypeNavigation.RESOURCES) {
        newsScreenState.SaveableStateProvider("resources") {
            NativeResourcesScreen(language, resources, loading, loaded.status, loaded.lastUpdatedMillis,
                onRefresh = { catalogRefresh++ },
                onBack = { section = PrototypeNavigation.HOME })
        }
        return
    }

    if (section == PrototypeNavigation.CINEMA) {
        NativeCinemaScreen(language = language, onBack = { section = PrototypeNavigation.HOME })
        return
    }

    if (section == NativeDestinations.INBOX) {
        NativeSharedInboxScreen(language, inboxRequest,
            onBack = { section = inboxReturnSection },
            onReader = { book -> inboxBookId = book; inboxActionSection = PrototypeNavigation.READER; section = PrototypeNavigation.READER },
            onMusic = { inboxActionSection = PrototypeNavigation.MUSIC; section = PrototypeNavigation.MUSIC },
            onDownload = { url ->
                newsScreenState.removeState("shared-downloads")
                initialSharedText = url; inboxActionSection = NativeDestinations.DOWNLOADS; section = NativeDestinations.DOWNLOADS
            },
            onSearch = { text -> searchInitialText = text; inboxActionSection = NativeDestinations.SEARCH; section = NativeDestinations.SEARCH })
        return
    }

    if (section == PrototypeNavigation.MUSIC) {
        NativeMusicScreen(language = language, onBack = { returnFromSection() })
        return
    }

    if (section == PrototypeNavigation.READER) {
        NativeTifloLector(
            english = english,
            requestedBookId = inboxBookId ?: requestedReaderBookId,
            onReaderRequestHandled = { inboxBookId = null; onReaderRequestHandled() },
            onBack = { returnFromSection() }
        )
        return
    }

    if (section == NativeDestinations.NEW_CONTENT) {
        newsScreenState.SaveableStateProvider("updates") {
            NativeUpdatesScreen(language, loaded, loading,
                onRefresh = { loading = true; catalogRefresh++ },
                onOpenVideo = { item, url ->
                    closeVideo()
                    playingMediaItem = MediaItem(item.id, "video", item.title, "YouTube",
                        "https://www.youtube.com/", url, "", item.language, item.publishedAt, item.summary)
                },
                onBack = { section = PrototypeNavigation.HOME })
        }
        return
    }

    if (section == NativeDestinations.DOWNLOADS) {
        val sharedDownload = inboxActionSection == NativeDestinations.DOWNLOADS
        newsScreenState.SaveableStateProvider(if (sharedDownload) "shared-downloads" else "downloads") {
            NativeDownloadsScreen(language, initialSharedText.takeIf { sharedDownload }.orEmpty(), onBack = { returnFromSection() })
        }
        return
    }

    if (section == NativeDestinations.FAVORITES) {
        newsScreenState.SaveableStateProvider("favorites") {
            NativeFavoritesScreen(language,loaded,loading,onRefresh={catalogRefresh++},
                onOpenVideo={ item,url ->
                    closeVideo()
                    playingMediaItem=MediaItem(item.id,"video",item.title,item.sourceName.ifBlank { "YouTube" },
                        "https://www.youtube.com/",url,"",item.language,item.publishedAt.ifBlank { item.newsDate },item.summary)
                },onBack={section=PrototypeNavigation.HOME})
        }
        return
    }

    if (section == NativeDestinations.GUIDE) {
        NativeUsageGuideScreen(onBack = { returnFromSection() })
        return
    }

    if (section in NativeDestinations.SEARCH..NativeDestinations.SOUND_SEARCH) {
        val secondary: @Composable () -> Unit = {
            NativeSecondaryScreen(
                destination = section, english = english,
                catalog = loaded.catalog, media = mediaLoad.items,
                initialText = searchInitialText,
                onBack = { returnFromSection() },
                onOpenVideo = { item ->
                    val url = item.url.ifBlank { "https://www.youtube.com/watch?v=" + item.id }
                    playingMediaItem = MediaItem(item.id, "video", item.title,
                        "YouTube", "https://www.youtube.com/", url, "", item.language, "", item.summary)
                },
                onSearchYouTube = { videoPage = "search"; section = PrototypeNavigation.VIDEOS },
                onOpenInbox = { inboxReturnSection = section; section = NativeDestinations.INBOX },
                catalogLoading = loading,
                catalogStatus = loaded.status,
                onRefreshCatalog = { catalogRefresh++ }
            )
        }
        // Recibidos is a separate route; restore the settings hierarchy/scroll
        // when it returns. Do not retain unrelated searches across submissions.
        if (section == NativeDestinations.SETTINGS) {
            newsScreenState.SaveableStateProvider("settings") { secondary() }
        } else secondary()
        return
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).padding(horizontal = 16.dp)) {
            if (section == PrototypeNavigation.HOME) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(vertical = 14.dp).semantics { heading() }
                )
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NativeStoreUpdateNotice(language)
                    OutlinedTextField(
                        value = homeSearchText,
                        onValueChange = { homeSearchText = it.take(160) },
                        label = { Text(NativeHomeAdjustableStrings.get(language, "searchPrompt")) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitHomeSearch() })
                    )
                    if (NativeHomeSearch.submittedQuery(homeSearchText) != null) {
                        Button(onClick = ::submitHomeSearch, modifier = Modifier.fillMaxWidth()) {
                            Text(NativeUiText.get(language, "search"))
                        }
                    }
                    Surface(modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
                        NativeHomeDestinationRow(NativeUsageGuideStrings.get(language, "guide")) {
                            section = NativeDestinations.GUIDE
                        }
                    }
                    Text(NativeHomeAdjustableStrings.get(language, "sections"),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() })
                    // The section menu is navigation, not a series of primary actions.
                    // Keep all eleven rows composed (also beyond the viewport) for TalkBack.
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                    ) {
                        Column {
                            NativeHomeDestinationRow(first) { section = PrototypeNavigation.NEWS; mediaIndex = 0; visibleCount = 10 }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(second) { section = PrototypeNavigation.RESOURCES }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(readerLabel) { section = PrototypeNavigation.READER }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeMusicText.get(language, "title")) { section = PrototypeNavigation.MUSIC }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeCinemaText.get(language, "title")) { section = PrototypeNavigation.CINEMA }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeUiText.get(language, "newContent")) { section = NativeDestinations.NEW_CONTENT }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeManagedDownloadText.get(language, "fromLink")) {
                                if (inboxActionSection == NativeDestinations.DOWNLOADS) {
                                    newsScreenState.removeState("shared-downloads")
                                    inboxActionSection = null
                                }
                                initialSharedText = ""
                                section = NativeDestinations.DOWNLOADS
                            }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeUiText.get(language, "favorites")) { section = NativeDestinations.FAVORITES }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(third) { videoPage = "menu"; section = PrototypeNavigation.VIDEOS; visibleCount = 10 }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativePodcastStrings.get(language, "title")) { section = NativeDestinations.PODCAST }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeUiText.get(language, "settings")) { section = NativeDestinations.SETTINGS }
                        }
                    }
                    if (loaded.status.isNotBlank()) {
                        Text(loaded.status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        TextButton(onClick = { catalogRefresh++ }) {
                            Text(NativeHomeAdjustableStrings.get(language, "refreshCatalog"))
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(
                        onClick = {
                            if (section == PrototypeNavigation.NEWS && mediaIndex != 0) {
                                mediaIndex = 0
                            } else if (section == PrototypeNavigation.VIDEOS && videoPage != "menu") {
                                videoPage = "menu"
                            } else section = PrototypeNavigation.parentOf(section)
                        }
                    ) { Text(NativeUiText.get(language, "back")) }
                    Text(
                        when (section) {
                            PrototypeNavigation.NEWS -> first
                            PrototypeNavigation.RESOURCES -> second
                            else -> when (videoPage) {
                                "editorial" -> nativeVideoMenuText(language, 4)
                                "account" -> nativeVideoMenuText(language, 5)
                                else -> third
                            }
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(vertical = 12.dp).semantics { heading() }
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp))
            }

            if (section == PrototypeNavigation.NEWS) {
                OutlinedButton(onClick = { personalNewsOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(NativePersonalNewsText.get(language, "title"))
                }
                ReaderCompactChoice(
                    label = NativeNewsResourcesStrings.get(language, "contentType"),
                    choices = mediaChoices, selected = mediaIndex.coerceIn(mediaChoices.indices)
                ) {
                    if (mediaIndex != it) {
                        mediaIndex = it
                        mediaSourceIndex = 0
                        visibleCount = 10
                    }
                }

                ReaderCompactChoice(
                    label = NativeNewsResourcesStrings.get(language, "source"),
                    choices = mediaSourceChoices, selected = mediaSourceIndex.coerceIn(mediaSourceChoices.indices)
                ) { mediaSourceIndex = it; visibleCount = 10 }
                ReaderCompactChoice(
                    label = NativeNewsResourcesStrings.get(language, "language"),
                    choices = mediaLanguages, selected = mediaLanguageIndex.coerceIn(mediaLanguages.indices)
                ) { mediaLanguageIndex = it; visibleCount = 10 }
            }

            if (section == PrototypeNavigation.VIDEOS) {
                when (videoPage) {
                    "editorial" -> {
                        val contentFavorites=remember(context) { NativeContentFavorites(context.applicationContext) }
                        var favoriteRefs by remember { mutableStateOf(contentFavorites.list().toSet()) }
                        LazyColumn(modifier = Modifier.weight(1f), state = editorialVideoListState) {
                            itemsIndexed(
                                videoCatalog.take(visibleCount),
                                key = { i, item -> "video-$i-${item.id}" }
                            ) { index, item ->
                                NativeYouTubeListRow(
                                    item = item,
                                    english = english,
                                    account = account,
                                    onAuthorize = onSignIn,
                                    onPlay = {
                                        startVideoQueue(videoCatalog.take(visibleCount),index,false)
                                    },
                                    favoriteLabel=NativeFavoritesText.get(language,
                                        if(("video" to item.id) in favoriteRefs) "remove" else "add"),
                                    onFavorite={
                                        val ok=contentFavorites.setFavorite("video",item.id,("video" to item.id) !in favoriteRefs)
                                        if(ok) favoriteRefs=contentFavorites.list().toSet()
                                        ok
                                    }
                                )
                            }
                            if (videoCatalog.size > visibleCount) {
                                item {
                                    TextButton(onClick = { visibleCount += 10 }) {
                                        Text(NativeNewsResourcesStrings.get(language, "more"))
                                    }
                                }
                            }
                        }
                    }
                    "account" -> Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (!account.authenticated) {
                            Button(onClick = onSignIn) {
                                Text(NativeNewsResourcesStrings.get(language, "signIn"))
                            }
                            Text(
                                NativeNewsResourcesStrings.get(language, "signInHelp")
                            )
                        } else {
                            Text(NativeNewsResourcesStrings.get(language, "connected"))
                            TextButton(onClick = account::signOut) {
                                Text(NativeNewsResourcesStrings.get(language, "signOut"))
                            }
                        }
                        if (account.message.isNotEmpty()) Text(account.message)
                    }
                    else -> NativeVideoMenu(language, onPage = { page ->
                        videoPage = page
                        if (page == "editorial") visibleCount = 10
                    }, onHistory = {
                        val uri = Uri.parse("https://www.youtube.com/feed/history")
                        val official = Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.youtube")
                        if (!runCatching { context.startActivity(official) }.isSuccess) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                        }
                    }, onSaved = { localVideosOpen = true }, onResume = { resumeVideosOpen = true },
                        onUpdates = { local -> localChannelUpdates = local; channelUpdatesOpen = true })
                }
            } else if (section == PrototypeNavigation.NEWS && mediaIndex != 0) {
                if (mediaActionNotice.isNotBlank()) Text(mediaActionNotice, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (mediaLoading) {
                    Text(NativeNewsResourcesStrings.get(language, "mediaLoading"), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                } else {
                    if (mediaLoad.status.isNotEmpty()) {
                        Text(mediaLoad.status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        TextButton(onClick = { mediaRefresh++ }) { Text(NativeHomeAdjustableStrings.get(language,"refreshCatalog")) }
                    }
                    if (filteredMedia.isEmpty()) {
                        Text(NativeNewsResourcesStrings.get(language, "noMedia"))
                    } else {
                        Text(
                            "${filteredMedia.size} " + NativeNewsResourcesStrings.get(language, "result"),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(vertical = 8.dp).semantics { heading() }
                        )
                        LazyColumn(modifier = Modifier.weight(1f), state = mediaListState) {
                            itemsIndexed(
                                items = filteredMedia.take(visibleCount),
                                key = { i, item -> "media-$i-${item.id}" }
                            ) { _, item ->
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    onClick = {
                                        mediaActionNotice = ""
                                        if (item.type == "video") {
                                            closeVideo()
                                            playingMediaItem = item
                                        } else selectedMediaItem = item
                                    }
                                ) {
                                    Text(item.title)
                                }
                            }
                            if (filteredMedia.size > visibleCount) {
                                item {
                                    TextButton(onClick = { visibleCount += 10 }) {
                                        Text(NativeUiText.get(language, "more"))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedMediaItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedMediaItem = null },
            title = { Text(item.title) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())
                ) {
                    Text(
                        (if (item.type == "audio") "Podcast" else "YouTube") +
                            ". " + NativeNewsResourcesStrings.get(language, "sourcePrefix") + item.sourceName
                    )
                    if (item.summary.isNotBlank()) Text(item.summary)
                    if (mediaActionNotice.isNotBlank()) Text(mediaActionNotice, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    if (item.type == "audio" && MediaLogic.validWebUrl(item.directMediaUrl)) {
                        TextButton(onClick = {
                            val episode = NativeEpisode(item.title, item.directMediaUrl)
                            try {
                                NativePodcastLibrary(context).saveEpisodeDetails(episode)
                                NativeStreamPlaybackService.start(context, episode, podcast = true)
                                selectedMediaItem = null
                            } catch (_: Exception) {
                                mediaActionNotice = NativePodcastStrings.get(language,"playError")
                            }
                        }) { Text(NativePodcastStrings.get(language, "play")) }
                    }
                }
            },
            confirmButton = {
                if (item.openUrl.isNotEmpty()) {
                    TextButton(onClick = {
                        if (!nativeExternal(context, item.openUrl)) mediaActionNotice = NativeMusicText.get(language,"error")
                    }) {
                        Text(
                            if (item.type == "audio") {
                                NativeNewsResourcesStrings.get(language, "listenSource")
                            } else {
                                NativeNewsResourcesStrings.get(language, "openVideo")
                            }
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedMediaItem = null }) {
                    Text(NativeNewsResourcesStrings.get(language, "close"))
                }
            }
        )
    }

}

