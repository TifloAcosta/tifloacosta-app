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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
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

/** A new share gets a distinct serial even if the same document is shared again. */
private data class SharedReaderFiles(val serial: Int, val uris: List<Uri>)

class NativePrototypeActivity : ComponentActivity() {
    private var serial = 0
    private var pendingSharedFiles by mutableStateOf<SharedReaderFiles?>(null)
    private var pendingSharedText by mutableStateOf<String?>(null)

    @Suppress("DEPRECATION")
    private fun acceptSharedFiles(incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_SEND &&
            incoming?.action != Intent.ACTION_SEND_MULTIPLE) return
        val collected = mutableListOf<Uri>()
        incoming.clipData?.let { clip ->
            for (index in 0 until clip.itemCount.coerceAtMost(40))
                clip.getItemAt(index).uri?.let(collected::add)
        }
        incoming.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let(collected::add)
        incoming.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let(collected::addAll)
        incoming.data?.let(collected::add)
        val files = collected.distinct().filter { it.scheme == "content" || it.scheme == "file" }.take(40)
        if (files.isNotEmpty()) pendingSharedFiles = SharedReaderFiles(++serial, files)
        if (files.isEmpty() && incoming.action == Intent.ACTION_SEND) {
            pendingSharedText = incoming.getStringExtra(Intent.EXTRA_TEXT)
                ?.trim()?.take(2048)?.takeIf { it.isNotEmpty() }
        }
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
                                    sharedFiles = pendingSharedFiles,
                                    onSharedFilesHandled = { pendingSharedFiles = null },
                                    sharedText = pendingSharedText,
                                    onSharedTextHandled = { pendingSharedText = null },
                                    onSignIn = {
                                        val url = youTubeAccount.startAuthorization()
                                        startActivity(Intent(Intent.ACTION_VIEW, url))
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
    sharedFiles: SharedReaderFiles?,
    onSharedFilesHandled: () -> Unit,
    sharedText: String?,
    onSharedTextHandled: () -> Unit,
    onSignIn: () -> Unit
) {
    val context = LocalContext.current
    val offlineStore = remember(context) { NativeOfflineResources(context.applicationContext) }
    val offlineScope = rememberCoroutineScope()
    var offlineJob by remember { mutableStateOf<Job?>(null) }
    var offlineStatus by remember { mutableStateOf("") }
    var savedUrls by remember { mutableStateOf(emptySet<String>()) }
    var onlySaved by rememberSaveable { mutableStateOf(false) }
    var removeOfflineItem by remember { mutableStateOf<CatalogItem?>(null) }
    var offlineReading by remember { mutableStateOf<Pair<CatalogItem, String>?>(null) }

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
    var section by rememberSaveable { mutableIntStateOf(PrototypeNavigation.HOME) }
    var personalNewsOpen by rememberSaveable { mutableStateOf(false) }
    val newsScreenState = rememberSaveableStateHolder()
    var videoPage by rememberSaveable { mutableStateOf("menu") }
    LaunchedEffect(requestedReaderBookId) {
        if (requestedReaderBookId != null) section = PrototypeNavigation.READER
    }
    LaunchedEffect(requestedSection) {
        when (requestedSection) {
            "reader" -> section = PrototypeNavigation.READER
            "videos" -> { videoPage = "menu"; section = PrototypeNavigation.VIDEOS }
            "search" -> section = NativeDestinations.SEARCH
            "contact" -> section = NativeDestinations.CONTACT
        }
        if (requestedSection != null) onRequestedSectionHandled()
    }
    var sharedDestination by remember(sharedFiles?.serial) { mutableStateOf<Int?>(null) }
    val audioShare = remember(sharedFiles?.serial) {
        sharedFiles?.uris?.isNotEmpty() == true && sharedFiles.uris.all { uri ->
            uri.scheme == "content" && runCatching { context.contentResolver.getType(uri)?.startsWith("audio/") == true }.getOrDefault(false)
        }
    }
    LaunchedEffect(sharedFiles?.serial, sharedDestination) {
        if (sharedFiles != null) {
            if (!audioShare) section = PrototypeNavigation.READER
            else sharedDestination?.let { section = it }
        }
    }
    if (audioShare && sharedDestination == null) {
        AlertDialog(
            onDismissRequest = onSharedFilesHandled,
            title = { Text(NativeMusicText.get(language, "sharedDestination")) },
            text = { Column {
                TextButton(onClick = { sharedDestination = PrototypeNavigation.MUSIC }) { Text(NativeMusicText.get(language, "title")) }
                TextButton(onClick = { sharedDestination = PrototypeNavigation.READER }) { Text("TifloLector") }
            } },
            confirmButton = { TextButton(onClick = onSharedFilesHandled) { Text(NativeMusicText.get(language, "cancel")) } }
        )
    }
    var initialSharedText by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(sharedText) {
        if (!sharedText.isNullOrBlank()) {
            initialSharedText = sharedText
            section = if (sharedText.startsWith("https://")) NativeDestinations.DOWNLOADS
                else NativeDestinations.SEARCH
            onSharedTextHandled()
        }
    }
    var mediaIndex by rememberSaveable { mutableIntStateOf(0) }
    var mediaSourceIndex by rememberSaveable { mutableIntStateOf(0) }
    var mediaLanguageIndex by rememberSaveable { mutableIntStateOf(0) }
    var newsCategory by rememberSaveable { mutableIntStateOf(0) }
    var resourceCategoryKey by rememberSaveable { mutableStateOf("") }
    var resourceQuery by rememberSaveable { mutableStateOf("") }
    var resourceLanguage by rememberSaveable { mutableIntStateOf(0) }
    var resourcePath by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var visibleCount by rememberSaveable { mutableIntStateOf(10) }
    var selectedItem by remember { mutableStateOf<CatalogItem?>(null) }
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

    var catalogRefresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(catalogRefresh) {
        loading = true
        loaded = CatalogRepository.load(context)
        loading = false
    }
    LaunchedEffect(Unit) {
        mediaLoad = MediaRepository.load(context)
        mediaLoading = false
    }

    // Editorial material stays in its source language; changing the app
    // interface must not hide publications in another language.
    val news = loaded.catalog.news
    val resources = loaded.catalog.resources
    LaunchedEffect(resources) {
        savedUrls = offlineStore.savedUrls(resources.map { it.readerUrl })
    }
    val videoCatalog = loaded.catalog.videos
    val newsCategories = CatalogLogic.newsCategories(news)
    val resourceLanguageCodes = listOf("", "es", "en", "pt", "fr", "it", "de")
    val resourceLanguageChoices = listOf(NativeNewsResourcesStrings.get(language, "allLanguages")) +
        listOf("Español", "English", "Português", "Français", "Italiano", "Deutsch")
    val selectedResourceLanguage = resourceLanguageCodes.getOrElse(resourceLanguage) { "" }
    val localizedResources = resources.filter { (selectedResourceLanguage.isEmpty() || it.language == selectedResourceLanguage) && (!onlySaved || it.readerUrl in savedUrls) }
    val resourceCategories = CatalogLogic.resourceCategories(localizedResources)
    val resourceCategory = resourceCategories.indexOf(resourceCategoryKey) + 1

    val newsChoices = listOf(
        NativeUiText.get(language, "chooseCategory"),
        NativeUiText.get(language, "allCategories")
    ) + newsCategories.map { NativeNewsResourcesStrings.categoryLabel(language, it) }

    val resourceChoices = listOf(
        NativeUiText.get(language, "chooseCategory")
    ) + resourceCategories.map { NativeNewsResourcesStrings.categoryLabel(language, it) }

    val mediaSourceChoices = listOf(NativeNewsResourcesStrings.get(language, "allSources")) +
        MediaLogic.sources(mediaLoad.items, mediaIndex)
    val mediaSource = mediaSourceChoices.getOrNull(mediaSourceIndex)?.takeIf { mediaSourceIndex > 0 }
    val filteredMedia = MediaLogic.select(mediaLoad.items, mediaIndex, mediaSource, mediaLanguageIndex)
    val mediaLanguages = listOf("allLanguages", "spanish", "english").map {
        NativeNewsResourcesStrings.get(language, it)
    }

    val mediaChoices = listOf("mediaCategories", "mediaPodcasts", "mediaChannels", "mediaAll").map {
        NativeNewsResourcesStrings.get(language, it)
    }

    val filtered = if (section == PrototypeNavigation.NEWS) {
        if (mediaIndex == 0) CatalogLogic.newsForCategory(news, newsCategories, newsCategory)
        else emptyList()
    } else if (section == PrototypeNavigation.RESOURCES) {
        if (resourceQuery.isNotBlank()) localizedResources.filter { CatalogLogic.matchesQuery(it, resourceQuery) }
        else CatalogLogic.resourceTree(CatalogLogic.resourcesForCategory(localizedResources, resourceCategories, resourceCategory), resources)
    } else emptyList()

    val resourceFolders = if (section == PrototypeNavigation.RESOURCES)
        if (resourceQuery.isBlank()) CatalogLogic.resourceChildren(filtered, resourcePath) else emptyList() else emptyList()
    val listedDocuments = if (section == PrototypeNavigation.RESOURCES)
        if (resourceQuery.isBlank()) CatalogLogic.resourceDocuments(filtered, resourcePath) else filtered else filtered

    val title = if (context.packageName == "com.tifloacosta.app") "TifloAcosta"
        else NativeHomeAdjustableStrings.get(language, "trial")
    val first = NativeUiText.get(language, "news")
    val second = NativeUiText.get(language, "resources")
    val third = NativeUiText.get(language, "videos")
    val readerLabel = "TifloLector"

    BackHandler(enabled = playingMediaItem != null) { closeVideo() }

    BackHandler(
        enabled = section != PrototypeNavigation.HOME &&
            selectedItem == null && selectedMediaItem == null && playingMediaItem == null
    ) {
        if (section == PrototypeNavigation.NEWS && mediaIndex != 0) {
            mediaIndex = 0
        } else if (section == PrototypeNavigation.VIDEOS && videoPage != "menu") {
            videoPage = "menu"
        } else if (section == PrototypeNavigation.RESOURCES && resourcePath.isNotEmpty()) {
            resourcePath = ArrayList(resourcePath.dropLast(1)); visibleCount = 10
        } else section = PrototypeNavigation.parentOf(section)
    }

    offlineReading?.let { (item, html) ->
        NativeOfflineResourceScreen(item, html, language) { offlineReading = null }
        return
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
            LazyColumn(Modifier.weight(1f)){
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
                    LazyColumn(Modifier.weight(1f)){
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
            },localOnly=localChannelUpdates)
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
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        NativeYouTubeAccountCollections(account, language, english, onSignIn, ::playVideo,
                            ::startVideoQueue) { videoPage = "menu" }
                    }
                } else key(videoPage) {
                    NativeYouTubeSearch(english, account, onSignIn, onPlayQueue = ::startVideoQueue,
                        mode = videoPage, onBack = { videoPage = "menu" }, onPlay = ::playVideo)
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

    if (section == PrototypeNavigation.CINEMA) {
        NativeCinemaScreen(language = language, onBack = { section = PrototypeNavigation.HOME })
        return
    }

    if (section == PrototypeNavigation.MUSIC) {
        NativeMusicScreen(language = language, onBack = { section = PrototypeNavigation.HOME },
            sharedUris = if (sharedDestination == PrototypeNavigation.MUSIC) sharedFiles?.uris.orEmpty() else emptyList(),
            sharedSerial = sharedFiles?.serial ?: 0, onSharedConsumed = onSharedFilesHandled)
        return
    }

    if (section == PrototypeNavigation.READER) {
        NativeTifloLector(
            english = english,
            requestedBookId = requestedReaderBookId,
            onReaderRequestHandled = onReaderRequestHandled,
            sharedUris = if (!audioShare || sharedDestination == PrototypeNavigation.READER) sharedFiles?.uris.orEmpty() else emptyList(),
            sharedSerial = sharedFiles?.serial ?: 0,
            onSharedUrisConsumed = onSharedFilesHandled,
            onBack = { section = PrototypeNavigation.HOME }
        )
        return
    }

    if (section in NativeDestinations.SEARCH..NativeDestinations.SOUND_SEARCH) {
        NativeSecondaryScreen(
            destination = section, english = english,
            catalog = loaded.catalog, media = mediaLoad.items,
            initialText = initialSharedText,
            onBack = { section = PrototypeNavigation.HOME },
            onOpenVideo = { item ->
                val url = item.url.ifBlank { "https://www.youtube.com/watch?v=" + item.id }
                playingMediaItem = MediaItem(item.id, "video", item.title,
                    "YouTube", "https://www.youtube.com/", url, "", item.language, "", item.summary)
            },
            onSearchYouTube = { videoPage = "search"; section = PrototypeNavigation.VIDEOS }
        )
        return
    }

    fun saveOffline(items: List<CatalogItem>) {
        if (offlineJob != null) return
        val urls = items.map { it.readerUrl }.filter(NativeOfflineResources::acceptedUrl).distinct()
        if (urls.isEmpty()) return
        offlineJob = offlineScope.launch {
            var successes = 0
            var failures = 0
            try {
                for ((index, url) in urls.withIndex()) {
                    offlineStatus = "${index + 1} / ${urls.size}"
                    try {
                        offlineStore.save(url)
                        savedUrls = savedUrls + url
                        successes++
                    } catch (error: CancellationException) { throw error }
                    catch (_: Exception) { failures++ }
                }
                offlineStatus = OfflineResourceText.get(language, "saved") + ": $successes / ${urls.size}" +
                    if (failures > 0) ". " + OfflineResourceText.get(language, "error") + ": $failures" else ""
            } catch (error: CancellationException) {
                offlineStatus = OfflineResourceText.get(language, "cancelled") + ": $successes / ${urls.size}"
                throw error
            } finally { offlineJob = null }
        }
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
                    Button(onClick = { section = NativeDestinations.SEARCH }, modifier = Modifier.fillMaxWidth()) {
                        Text(NativeUiText.get(language, "search"))
                    }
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
                            NativeHomeDestinationRow(second) { section = PrototypeNavigation.RESOURCES; resourcePath = arrayListOf(); resourceQuery = ""; visibleCount = 10 }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(readerLabel) { section = PrototypeNavigation.READER }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeMusicText.get(language, "title")) { section = PrototypeNavigation.MUSIC }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeCinemaText.get(language, "title")) { section = PrototypeNavigation.CINEMA }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeUiText.get(language, "newContent")) { section = NativeDestinations.NEW_CONTENT }
                            NativeHomeMenuDivider()
                            NativeHomeDestinationRow(NativeUiText.get(language, "downloads")) { section = NativeDestinations.DOWNLOADS }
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
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(
                        onClick = {
                            if (section == PrototypeNavigation.NEWS && mediaIndex != 0) {
                                mediaIndex = 0
                            } else if (section == PrototypeNavigation.VIDEOS && videoPage != "menu") {
                                videoPage = "menu"
                            } else if (section == PrototypeNavigation.RESOURCES && resourcePath.isNotEmpty()) {
                                resourcePath = ArrayList(resourcePath.dropLast(1)); visibleCount = 10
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
                AdjustableSelector(
                    label = NativeNewsResourcesStrings.get(language, "contentType"),
                    choices = mediaChoices, selected = mediaIndex, english = english
                ) {
                    if (mediaIndex != it) {
                        mediaIndex = it
                        mediaSourceIndex = 0
                        visibleCount = 10
                    }
                }

                if (mediaIndex == 0) {
                    AdjustableSelector(
                        label = NativeNewsResourcesStrings.get(language, "category"),
                        choices = newsChoices, selected = newsCategory, english = english
                    ) { newsCategory = it; visibleCount = 10 }
                } else {
                    AdjustableSelector(
                        label = NativeNewsResourcesStrings.get(language, "source"),
                        choices = mediaSourceChoices, selected = mediaSourceIndex, english = english
                    ) { mediaSourceIndex = it; visibleCount = 10 }
                    AdjustableSelector(
                        label = NativeNewsResourcesStrings.get(language, "language"),
                        choices = mediaLanguages, selected = mediaLanguageIndex, english = english
                    ) { mediaLanguageIndex = it; visibleCount = 10 }
                }
            } else if (section == PrototypeNavigation.RESOURCES) {
                AdjustableSelector(
                    label = NativeNewsResourcesStrings.get(language, "language"),
                    choices = resourceLanguageChoices, selected = resourceLanguage, english = english
                ) { resourceLanguage = it; resourceCategoryKey = ""; resourcePath = arrayListOf(); visibleCount = 10 }
                OutlinedTextField(
                    value = resourceQuery,
                    onValueChange = { resourceQuery = it.take(160); resourcePath = arrayListOf(); visibleCount = 10 },
                    label = { Text(NativeSecondaryStrings.get(language, "searchLabel")) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                if (resourceQuery.isBlank()) AdjustableSelector(
                    label = NativeNewsResourcesStrings.get(language, "category"),
                    choices = resourceChoices, selected = resourceCategory, english = english
                ) { resourceCategoryKey = resourceCategories.getOrNull(it - 1).orEmpty(); resourcePath = arrayListOf(); visibleCount = 10 }
                TextButton(onClick = { catalogRefresh++ }, enabled = !loading && offlineJob == null) {
                    Text(OfflineResourceText.get(language, "refresh"))
                }
                TextButton(onClick = {
                    onlySaved = !onlySaved; resourceCategoryKey = ""; resourcePath = arrayListOf(); visibleCount = 10
                }) { Text(OfflineResourceText.get(language, if (onlySaved) "all" else "onlySaved")) }
                val batch = if (resourceQuery.isNotBlank()) filtered else filtered.filter {
                    it.folderPath.take(resourcePath.size) == resourcePath
                }
                if (batch.any { NativeOfflineResources.acceptedUrl(it.readerUrl) }) {
                    TextButton(onClick = { saveOffline(batch) }, enabled = offlineJob == null) {
                        Text(OfflineResourceText.get(language, "batch"))
                    }
                }
                if (offlineStatus.isNotEmpty()) Text(offlineStatus,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (offlineJob != null) TextButton(onClick = { offlineJob?.cancel() }) {
                    Text(OfflineResourceText.get(language, "cancel"))
                }
                if (resourcePath.isNotEmpty()) {
                    Text(resourcePath.joinToString(" / "), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() })
                }
            }

            if (section == PrototypeNavigation.VIDEOS) {
                when (videoPage) {
                    "editorial" -> {
                        LazyColumn(modifier = Modifier.weight(1f)) {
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
                if (mediaLoading) {
                    Text(NativeNewsResourcesStrings.get(language, "mediaLoading"))
                } else {
                    if (mediaLoad.status.isNotEmpty()) Text(mediaLoad.status)
                    if (filteredMedia.isEmpty()) {
                        Text(NativeNewsResourcesStrings.get(language, "noMedia"))
                    } else {
                        Text(
                            "${filteredMedia.size} " + NativeNewsResourcesStrings.get(language, "result"),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(vertical = 8.dp).semantics { heading() }
                        )
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            itemsIndexed(
                                items = filteredMedia.take(visibleCount),
                                key = { i, item -> "media-$i-${item.id}" }
                            ) { _, item ->
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    onClick = {
                                        if (item.type == "video") playingMediaItem = item
                                        else selectedMediaItem = item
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
            } else {
                if (section != PrototypeNavigation.HOME && loading) {
                    Text(NativeUiText.get(language, "loading"))
                }
                if (section != PrototypeNavigation.HOME && loaded.status.isNotEmpty()) Text(loaded.status)
                if (!loading && section != PrototypeNavigation.HOME && filtered.isEmpty()) {
                val selectionMade = if (section == PrototypeNavigation.NEWS) newsCategory > 0
                    else resourceCategory > 0 || resourceQuery.isNotBlank()
                if (selectionMade) {
                    Text(NativeUiText.get(language, "noResults"))
                }
            } else if (!loading && section != PrototypeNavigation.HOME) {
                val count = listedDocuments.size
                Text(
                    "${count + resourceFolders.size} " + NativeNewsResourcesStrings.get(language, "result"),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 8.dp).semantics { heading() }
                )
                LazyColumn(modifier = Modifier.weight(1f)) {
                    resourceFolders.forEach { folder ->
                        item(key = "resource-folder:" + folder) {
                            OutlinedButton(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                onClick = { resourcePath = ArrayList(resourcePath + folder); visibleCount = 10 }) {
                                Text(folder)
                            }
                        }
                    }
                    itemsIndexed(
                        items = listedDocuments.take(visibleCount),
                        key = { index, item -> "$index-${item.id}" }
                    ) { _, item ->
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            onClick = { selectedItem = item }
                        ) {
                            // Single accessible title; include saved state in the same focus stop.
                            Text(item.title + if (section == PrototypeNavigation.RESOURCES && item.readerUrl in savedUrls)
                                ". " + OfflineResourceText.get(language, "saved") else "")
                        }
                    }
                    if (count > visibleCount) {
                        item {
                            TextButton(onClick = { visibleCount += 10 }) {
                                Text(NativeNewsResourcesStrings.get(language, "more"))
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
                    if (item.type == "audio" && MediaLogic.validWebUrl(item.directMediaUrl)) {
                        TextButton(onClick = {
                            NativeStreamPlaybackService.start(context, NativeEpisode(item.title, item.directMediaUrl))
                            selectedMediaItem = null
                        }) { Text(NativePodcastStrings.get(language, "play")) }
                    }
                }
            },
            confirmButton = {
                if (item.openUrl.isNotEmpty()) {
                    TextButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.openUrl)))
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

    removeOfflineItem?.let { item ->
        AlertDialog(onDismissRequest = { removeOfflineItem = null },
            title = { Text(OfflineResourceText.get(language, "delete")) },
            text = { Text(item.title) },
            confirmButton = { TextButton(onClick = {
                removeOfflineItem = null
                offlineScope.launch {
                    try {
                        offlineStore.remove(item.readerUrl)
                        savedUrls = savedUrls - item.readerUrl
                        offlineStatus = OfflineResourceText.get(language, "deleted")
                    } catch (error: CancellationException) { throw error }
                    catch (_: Exception) { offlineStatus = OfflineResourceText.get(language, "error") }
                }
            }) { Text(OfflineResourceText.get(language, "delete")) } },
            dismissButton = { TextButton(onClick = { removeOfflineItem = null }) {
                Text(OfflineResourceText.get(language, "cancel"))
            } })
    }

    selectedItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedItem = null },
            title = { Text(item.title) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())
                ) {
                    Text(item.summary.ifBlank {
                        NativeNewsResourcesStrings.get(language, "description")
                    })
                    if (section == PrototypeNavigation.RESOURCES && NativeOfflineResources.acceptedUrl(item.readerUrl)) {
                        NativeResourceShareButton(item, language)
                        TextButton(onClick = { saveOffline(listOf(item)); selectedItem = null },
                            enabled = offlineJob == null) { Text(OfflineResourceText.get(language, "save")) }
                        TextButton(onClick = {
                            selectedItem = null
                            offlineScope.launch {
                                try {
                                    val html = offlineStore.read(item.readerUrl)
                                    if (html != null) offlineReading = item to html
                                    else offlineStatus = OfflineResourceText.get(language, "notSaved")
                                } catch (error: CancellationException) { throw error }
                                catch (_: Exception) { offlineStatus = OfflineResourceText.get(language, "error") }
                            }
                        }, enabled = item.readerUrl in savedUrls) { Text(OfflineResourceText.get(language, "read")) }
                        if (item.readerUrl in savedUrls) TextButton(onClick = {
                            selectedItem = null; removeOfflineItem = item
                        }, enabled = offlineJob == null) { Text(OfflineResourceText.get(language, "delete")) }
                    }
                }
            },
            confirmButton = {
                val target = if (section == PrototypeNavigation.RESOURCES) item.readerUrl.ifBlank { item.url } else item.url
                if (target.isNotEmpty()) {
                    TextButton(onClick = {
                        nativeExternal(context, target)
                    }) {
                        Text(NativeNewsResourcesStrings.get(language, "original"))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedItem = null }) {
                    Text(NativeNewsResourcesStrings.get(language, "close"))
                }
            }
        )
    }
}
