package com.tifloacosta.nativeprototype

import android.net.Uri
import android.content.Intent
import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
internal fun NativeMusicScreen(language: String, onBack: () -> Unit, sharedUris: List<Uri> = emptyList(), sharedSerial: Int = 0, onSharedConsumed: () -> Unit = {}) {
    var musicPage by rememberSaveable { mutableStateOf("library") }
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf("all") }
    var libraryMode by rememberSaveable { mutableStateOf("all") }
    var libraryQuery by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var radioOpen by rememberSaveable { mutableStateOf(false) }
    var onlineProvider by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(sharedSerial) {
        if (sharedUris.isNotEmpty()) { radioOpen = false; onlineProvider = null; musicPage = "library" }
    }
    if (radioOpen && sharedUris.isEmpty()) { NativeRadioScreen(language) { radioOpen = false }; return }
    if (onlineProvider != null && sharedUris.isEmpty()) {
        NativeOnlineMusicScreen(requireNotNull(onlineProvider), language) { onlineProvider = null }
        return
    }
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    fun t(key: String) = NativeMusicText.get(language, key)
    val playback by NativeStreamPlaybackService.state.collectAsState()
    val resumeRevision by NativeStreamPlaybackService.musicResumeRevision.collectAsState()
    val historyRevision by NativeStreamPlaybackService.musicHistoryRevision.collectAsState()
    val lastMusic = remember(resumeRevision) { NativeStreamPlaybackService.lastMusic(context) }
    val resumeTrackId = lastMusic?.queue?.current
    val lastTrackFocus = remember { FocusRequester() }
    var restoreOnEntry by remember { mutableStateOf(musicPage == "library") }
    var focusTrack by remember { mutableStateOf<String?>(null) }
    var selectedOccurrence by remember { mutableIntStateOf(-1) }
    var tracks by remember { mutableStateOf(emptyList<NativeMusicTrack>()) }
    var recent by remember { mutableStateOf(emptyList<String>()) }
    var playCounts by remember { mutableStateOf(emptyMap<String, Long>()) }
    var customFolders by remember { mutableStateOf(emptyList<NativeMusicSmartFolder>()) }
    var smartFoldersAvailable by remember { mutableStateOf<Boolean?>(null) }
    var creatingSmartFolder by remember { mutableStateOf(false) }
    var deletingSmartFolder by remember { mutableStateOf<NativeMusicSmartFolder?>(null) }
    var playlists by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var membership by remember { mutableStateOf(emptyMap<String, List<String>>()) }
    var folders by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var folderMembership by remember { mutableStateOf(emptyMap<String, List<String>>()) }
    var creatingFolder by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deletingFolder by remember { mutableStateOf<Pair<String, String>?>(null) }
    var addingToFolder by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var creatingList by remember { mutableStateOf(false) }
    var addingToList by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var deletingList by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showLibrarySearch by rememberSaveable { mutableStateOf(false) }
    var searchDraft by rememberSaveable { mutableStateOf("") }
    var showMusicEq by remember { mutableStateOf(false) }
    val sortPreferences = remember(context) { context.getSharedPreferences("native-music-order-v1", android.content.Context.MODE_PRIVATE) }
    val sortFields = listOf("song", "artist", "added", "album", "duration", "fileName")
    var sort by rememberSaveable { mutableStateOf(sortPreferences.getString("field","song")?.takeIf { it in sortFields } ?: "song") }
    val listState = key(musicPage, mode, group) { rememberLazyListState() }
    val browsingMusic = musicPage == "library" || musicPage == "collection"
    LaunchedEffect(musicPage, mode) {
        if (musicPage == "library" && mode !in listOf("all", "favorites", "recent")) {
            mode = "all"; group = null
        }
    }
    fun openCollection(next: String) {
        if (musicPage != "collection") {
            libraryMode = mode
            libraryQuery = query
        }
        musicPage = "collection"
        mode = next
        group = null
        query = ""
    }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var selected by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var editing by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var renamingFile by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var removing by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var selectingMultiple by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var selectedPositions by remember { mutableStateOf(emptySet<Int>()) }
    var listRemoval by remember { mutableStateOf<Triple<String,List<String>,Set<Int>>?>(null) }
    var bulkRemoval by remember { mutableStateOf<Pair<String?,Set<String>>?>(null) }
    var copyRemoval by remember { mutableStateOf<Set<String>?>(null) }
    fun bulkLabel(key: Int) = nativeMusicBulkLabel(language,key)

    val recognitionSettings = remember { NativeMusicRecognitionSettings(context) }
    var showAcoustAccount by remember { mutableStateOf(false) }
    var showShazam by remember { mutableStateOf(false) }
    var recognitionReview by remember { mutableStateOf<NativeRecognitionBatch?>(null) }

    suspend fun reload() {
        val data = withContext(Dispatchers.IO) {
            NativeMusicStore(context).use { store ->
                val lists = store.playlists()
                val virtualFolders = store.folders()
                Triple(
                    Triple(store.tracks(), store.recentTrackIds(), lists.associateWith { store.playlistTrackIds(it.first) }),
                    virtualFolders.associateWith { store.folderTrackIds(it.first) },
                    Pair(store.playCounts(), runCatching { NativeMusicSmartFolderStore.read(context) })
                )
            }
        }
        tracks = data.first.first
        recent = data.first.second
        playlists = data.first.third.keys.toList()
        membership = data.first.third.mapKeys { it.key.first }
        folders = data.second.keys.toList()
        folderMembership = data.second.mapKeys { it.key.first }
        playCounts = data.third.first
        customFolders = data.third.second.getOrDefault(emptyList())
        smartFoldersAvailable = data.third.second.isSuccess
    }
    fun runWork(work: suspend () -> Unit) {
        if (job != null) return
        job = scope.launch {
            try { work() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = t("error") }
            finally {
                withContext(NonCancellable) {
                    try { reload() } catch (_: Exception) { status = t("error") }
                    job = null
                }
            }
        }
    }
    fun identifyMusic(selection: List<NativeMusicTrack>) {
        if (!recognitionSettings.consent() || !recognitionSettings.hasClient()) {
            showAcoustAccount = true
            return
        }
        runWork {
            val recognition = recognitionSettings.recognition()
            val result = recognizeMusicBatch(selection, { recognition.identify(Uri.parse(it.uri)) }) { done, total ->
                status = t("loading") + ": $done / $total"
            }
            status = t("acoustMatched") + ": " + result.matches.size + ". " +
                t("acoustNoMatch") + ": " + result.unmatched + ". " +
                t("acoustAmbiguous") + ": " + result.ambiguous + ". " + t("failed") + ": " + result.failed
            when (result.stopped) {
                NativeMusicRecognitionResult.AccountRequired, NativeMusicRecognitionResult.ConsentRequired -> showAcoustAccount = true
                NativeMusicRecognitionResult.Unavailable -> status += ". " + t("acoustMissing")
                else -> Unit
            }
            if (result.matches.isNotEmpty() && recognitionSettings.consent()) recognitionReview = result
        }
    }
    fun importFiles(files: List<Uri>, tree: Uri? = null) {
        runWork {
            status = t("loading")
            val batch = NativeMusicBatchImport(context)
            val result = if (tree != null) batch.importFolder(tree) { done ->
                withContext(Dispatchers.Main) { status = t("loading") + ": $done" }
            } else batch.importDocuments(files) { done, total ->
                withContext(Dispatchers.Main) { status = t("loading") + ": $done / $total" }
            }
            status = t("imported") + ": " + result.imported + ". " + t("existing") + ": " +
                result.existing + ". " + t("failed") + ": " + result.failed
        }
    }
    LaunchedEffect(sharedSerial, job == null, sharedUris) {
        if (sharedUris.isNotEmpty() && job == null) {
            val incoming = sharedUris.toList()
            musicPage = "library"; mode = "all"; group = null; query = ""
            onSharedConsumed()
            runWork {
                var imported = 0
                var existing = 0
                var failed = 0
                for ((index, uri) in incoming.withIndex()) {
                    status = t("loading") + ": " + (index + 1) + " / " + incoming.size
                    try {
                        val inserted = withContext(Dispatchers.IO) {
                            val track = NativeMusicImporter(context).importShared(uri)
                            val file = java.io.File(requireNotNull(Uri.parse(track.uri).path))
                            var saved = false
                            try {
                                NativeMusicStore(context).use { store ->
                                    saved = store.insert(track)
                                }
                                saved
                            } finally {
                                if (!saved) { file.delete(); file.parentFile?.delete() }
                            }
                        }
                        if (inserted) imported++ else existing++
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failed++ }
                }
                status = t("imported") + ": " + imported + ". " + t("existing") + ": " + existing + ". " + t("failed") + ": " + failed
            }
        }
    }
    val filesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) importFiles(it)
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) importFiles(emptyList(), it)
    }
    LaunchedEffect(Unit) { try { reload() } catch (e: CancellationException) { throw e } catch (_: Exception) { status = t("error") } }
    fun back() {
        if (job != null) { job?.cancel(); status = t("cancel") }
        else if (musicPage == "collection" && group != null) group = null
        else if (musicPage == "collection") {
            musicPage = requireNotNull(nativeMusicParentPage(musicPage))
            mode = libraryMode; query = libraryQuery; group = null
        } else if (nativeMusicParentPage(musicPage) != null) {
            musicPage = requireNotNull(nativeMusicParentPage(musicPage))
        } else if (mode != "all") { mode = "all"; query = "" }
        else onBack()
    }
    BackHandler { back() }

    val filtered = remember(tracks, query, sort) { NativeMusicLibrary.sorted(NativeMusicLibrary.search(tracks, query), sort) }
    val filteredById = remember(filtered) { filtered.associateBy { it.id } }
    val folderIds = remember(folderMembership, group) { folderMembership[group].orEmpty().toSet() }
    val smart = remember(tracks, recent, filtered, customFolders, playCounts) {
        NativeMusicLibrary.smartFolders(tracks, filtered, recent.toSet()) +
            customFolders.associate { folder -> folder.key to NativeMusicSmartFolders.matching(folder, filtered, playCounts) }
    }
    fun smartName(key: String) = customFolders.firstOrNull { it.key == key }?.name ?: t(key)
    val groups = when (mode) {
        "albums" -> NativeMusicLibrary.albums(filtered)
        "artists" -> NativeMusicLibrary.artists(filtered)
        else -> emptyMap()
    }
    val visible = when (mode) {
        "favorites" -> filtered.filter { it.favorite }
        "recent" -> recent.mapNotNull { id -> filteredById[id] }
        "albums", "artists" -> groups[group].orEmpty()
        "lists" -> membership[group].orEmpty().mapNotNull { id -> filteredById[id] }
        "smart" -> smart[group].orEmpty()
        "folders" -> filtered.filter { it.id in folderIds }
        else -> filtered
    }

    LaunchedEffect(musicPage, mode, group, query) {
        selectingMultiple = false
        selectedIds = emptySet()
        selectedPositions = emptySet()
    }

    LaunchedEffect(visible, resumeTrackId, musicPage, mode, group, query) {
        if (restoreOnEntry && musicPage == "library" && tracks.isNotEmpty()) {
            restoreOnEntry = false
            if (mode == "all" && group == null && query.isBlank() && visible.any { it.id == resumeTrackId }) {
                focusTrack = resumeTrackId
            }
        }
    }

    LaunchedEffect(focusTrack, visible, musicPage, mode, group, query) {
        val track = focusTrack ?: return@LaunchedEffect
        if (musicPage != "library" || mode != "all" || group != null || query.isNotBlank()) return@LaunchedEffect
        val index = visible.indexOfFirst { it.id == track }
        if (index < 0) { focusTrack = null; return@LaunchedEffect }
        withFrameNanos { }
        // In the all-songs view the track rows are the last items in the list.
        val firstTrack = listState.layoutInfo.totalItemsCount - visible.size
        if (firstTrack >= 0) {
            listState.scrollToItem(firstTrack + index)
            withFrameNanos { }
            runCatching { lastTrackFocus.requestFocus() }
        }
        focusTrack = null
    }

    val collectionKey = when(mode) {
        "lists" -> "playlist:" + group.orEmpty()
        "folders" -> "folder:" + group.orEmpty()
        "all" -> "library"
        else -> mode + ":" + group.orEmpty()
    }
    val collectionResume = remember(collectionKey,resumeRevision,visible) {
        NativeStreamPlaybackService.lastMusic(context,collectionKey)?.takeIf { resume ->
            val ids = visible.map { it.id }
            val counts = ids.groupingBy { it }.eachCount()
            resume.queue.current in ids &&
                resume.queue.ids.groupingBy { it }.eachCount().none { (id,count) -> (counts[id] ?: 0) in 1 until count }
        }
    }
    fun startSelection(index: Int) {
        if (index in visible.indices) NativeStreamPlaybackService.startMusic(context, visible.map { it.id }, index,
            if (mode == "lists") group.orEmpty() else "", collection=collectionKey)
    }
    LaunchedEffect(playback.musicId, playback.playing, historyRevision) {
        if (historyRevision != 0 || (playback.musicId.isNotBlank() && playback.playing)) {
            try {
                val history = withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.recentTrackIds() to it.playCounts() } }
                recent = history.first
                playCounts = history.second
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = t("error") }
        }
    }

    Scaffold(bottomBar = {
        if (browsingMusic) Surface(Modifier.navigationBarsPadding()) {
            TextButton(onClick = { searchDraft = query; showLibrarySearch = true },
                enabled = job == null, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(if (musicPage == "library") nativeMusicMenuText(language, 5) else t("search"))
            }
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                TextButton(onClick = { back() }) { Text(t("back")) }
                Text(when (musicPage) {
                    "platforms" -> nativeMusicMenuText(language, 0)
                    "organize" -> nativeMusicMenuText(language, 1)
                    "settings" -> nativeMusicMenuText(language, 2)
                    "cloud" -> nativeMusicMenuText(language, 4)
                    "collection" -> t(mode)
                    else -> t("title")
                }, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            }
            if (status.isNotBlank()) item { Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            if (job != null) item { TextButton(onClick = { job?.cancel(); status = t("cancel") }) { Text(t("cancel")) } }
            when (musicPage) {
                "platforms" -> {
                    item { OutlinedButton(onClick = { radioOpen = true }, enabled = job == null, modifier = Modifier.fillMaxWidth()) { Text(t("radio")) } }
                    items(listOf("Jamendo", "Audius", "Internet Archive"), key = { "online:" + it }) { provider ->
                        OutlinedButton(onClick = { onlineProvider = provider }, enabled = job == null, modifier = Modifier.fillMaxWidth()) { Text(provider) }
                    }
                }
                "organize" -> {
                    item { NativeHomeDestinationRow(nativeMusicMenuText(language, 4)) { musicPage = "cloud" } }
                    item { Button(onClick = { filesPicker.launch(arrayOf("audio/*")) }, enabled = job == null,
                        modifier = Modifier.fillMaxWidth()) { Text(t("files")) } }
                    item { Button(onClick = { folderPicker.launch(null) }, enabled = job == null,
                        modifier = Modifier.fillMaxWidth()) { Text(t("folder")) } }
                    if (visible.isNotEmpty()) item {
                        OutlinedButton(onClick = { identifyMusic(visible) }, enabled = job == null) { Text(t("identifyBatch")) }
                    }
                    if (NativeShazam.available(context)) item {
                        OutlinedButton(onClick = { showShazam = true }, enabled = job == null) { Text(t("shazamAction")) }
                    }
                    item { Button(onClick = { creatingFolder = true }, enabled = job == null) { Text(t("newFolder")) } }
                    item { Button(onClick = { creatingList = true }, enabled = job == null) { Text(t("newList")) } }
                    items(listOf("albums", "artists", "folders", "lists", "smart"), key = { "collection:" + it }) { destination ->
                        NativeHomeDestinationRow(t(destination)) { openCollection(destination) }
                    }
                }
                "cloud" -> {
                    item {
                        OutlinedButton(onClick = { filesPicker.launch(arrayOf("audio/*")) }, enabled = job == null, modifier = Modifier.fillMaxWidth()) { Text(t("cloudImport")) }
                        Text(t("cloudHelp"))
                    }
                    item { Button(onClick = { folderPicker.launch(null) }, enabled = job == null,
                        modifier = Modifier.fillMaxWidth()) { Text(t("folder")) } }
                }
                "settings" -> {
                    item { OutlinedButton(onClick = { showAcoustAccount = true }, enabled = job == null) { Text(t("acoustAccount")) } }
                    item { OutlinedButton(onClick = { showMusicEq = true }, enabled = job == null) { Text(t("eq")) } }
                }
            }
            if (browsingMusic) {
                if (playback.musicId.isNotBlank()) item {
                    NativeMusicTransport(language)
                }
                if (collectionResume != null && query.isBlank() && (mode !in listOf("folders","lists","albums","artists","smart") || group!=null)) item {
                    Button(enabled=job==null,onClick={
                        NativeStreamPlaybackService.resumeMusic(context,collectionKey,visible.map { it.id })
                    }) { Text(t("resumeLibrary")+collectionResume.title) }
                }
                val savedTrack = tracks.firstOrNull { it.id == resumeTrackId }
                if (musicPage == "library" && savedTrack != null) item {
                    Button(enabled = job == null, onClick = {
                        NativeStreamPlaybackService.resumeMusic(context)
                        mode = "all"; group = null; query = ""; focusTrack = savedTrack.id
                    }) { Text(t("resumeLibrary") + savedTrack.title) }
                }
                if (visible.isNotEmpty() && !(mode in listOf("smart", "lists", "albums", "artists", "folders") && group == null)) item {
                    Button(onClick = { startSelection(0) }, enabled = job == null, modifier = Modifier.fillMaxWidth()) { Text(t("playAll")) }
                }
                if (musicPage == "library") {
                    item {
                        NativeHomeDestinationRow(nativeMusicMenuText(language, 0)) { musicPage = "platforms" }
                        NativeHomeMenuDivider()
                        NativeHomeDestinationRow(nativeMusicMenuText(language, 1)) { musicPage = "organize" }
                        NativeHomeMenuDivider()
                        NativeHomeDestinationRow(nativeMusicMenuText(language, 2)) { musicPage = "settings" }
                    }
                    item {
                        Text(nativeMusicMenuText(language, 3), style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() })
                        val libraryModes = listOf("all", "favorites", "recent")
                        ReaderCompactChoice(nativeMusicMenuText(language, 8), libraryModes.map { t(it) },
                            libraryModes.indexOf(mode).coerceAtLeast(0)) {
                            mode = libraryModes[it]; group = null
                        }
                    }
                }
                if (musicPage == "collection" && visible.isNotEmpty()) item {
                    OutlinedButton(onClick = { identifyMusic(visible) }, enabled = job == null) { Text(t("identifyBatch")) }
                }
                if (query.isNotBlank()) item {
                    Text(t("search") + ": " + query)
                    TextButton(onClick = { query = ""; scope.launch { listState.scrollToItem(0) } }) {
                        Text(nativeMusicMenuText(language, 6))
                    }
                }
                item {
                    ReaderCompactChoice(
                        label = t("sort"),
                        choices = sortFields.map { t(it) },
                        selected = sortFields.indexOf(sort).coerceAtLeast(0)
                    ) { index ->
                        sortFields.getOrNull(index)?.let { key ->
                            sort = key
                            sortPreferences.edit().putString("field", key).apply()
                        }
                    }
                }
                if (mode == "folders" && group == null) {
                    item { Button(onClick = { creatingFolder = true }, enabled = job == null) { Text(t("newFolder")) } }
                    items(folders, key = { it.first }) { entry ->
                        TextButton(onClick = { group = entry.first }, modifier = Modifier.fillMaxWidth()) {
                            Text(entry.second + " (" + folderMembership[entry.first].orEmpty().size + ")")
                        }
                    }
                } else if (mode == "smart" && group == null) {
                    item {
                        Button(onClick = { creatingSmartFolder = true },
                            enabled = job == null && smartFoldersAvailable == true && customFolders.size < NativeMusicSmartFolders.LIMIT) {
                            Text(NativeMusicSmartFolders.text(language,"create"))
                        }
                    }
                    if (smartFoldersAvailable == false) item {
                        Text(t("error"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    items(smart.keys.toList(), key = { it }) { key ->
                        TextButton(onClick = { group = key }, modifier = Modifier.fillMaxWidth()) {
                            Text(smartName(key) + " (" + smart.getValue(key).size + ")")
                        }
                    }
                } else if (mode == "lists" && group == null) {
                    item { Button(onClick = { creatingList = true }, enabled = job == null) { Text(t("newList")) } }
                    items(playlists, key = { it.first }) { entry ->
                        TextButton(onClick = { group = entry.first }, modifier = Modifier.fillMaxWidth()) {
                            Text(entry.second + " (" + membership[entry.first].orEmpty().size + ")")
                        }
                    }
                } else if (mode == "lists" && group != null) {
                    val listId = group.orEmpty()
                    val entry = playlists.find { it.first == listId }
                    item {
                        Text(entry?.second.orEmpty(), Modifier.semantics { heading() })
                        TextButton(onClick = { deletingList = entry }, enabled = job == null && entry != null) { Text(t("removeList")) }
                    }
                    val allIds = membership[listId].orEmpty()
                    item {
                        OutlinedButton(onClick={selectingMultiple=!selectingMultiple;selectedPositions=emptySet()},enabled=job==null){Text(bulkLabel(if(selectingMultiple) 1 else 0))}
                        if(selectingMultiple){
                            Text(bulkLabel(2)+": "+selectedPositions.size)
                            TextButton(onClick={selectedPositions=allIds.indices.filter { allIds[it] in filteredById }.toSet()}){Text(bulkLabel(3))}
                            TextButton(onClick={selectedPositions=emptySet()}){Text(bulkLabel(4))}
                            Button(onClick={listRemoval=Triple(listId,allIds.toList(),selectedPositions.toSet())},enabled=job==null && selectedPositions.isNotEmpty() && playback.musicId.isBlank()){Text(t("removeFromList"))}
                            if(playback.musicId.isNotBlank()) Text(bulkLabel(9))
                        }
                    }
                    items(allIds.size, key = { index -> "$listId:$index" }) { index ->
                        val track = filteredById[allIds[index]]
                        if(track!=null && selectingMultiple){
                            Row(Modifier.fillMaxWidth().toggleable(value=index in selectedPositions,enabled=job==null,role=Role.Checkbox,onValueChange={ checked -> selectedPositions=if(checked) selectedPositions+index else selectedPositions-index })){
                                Checkbox(checked=index in selectedPositions,onCheckedChange=null,enabled=job==null)
                                Text((index+1).toString()+". "+track.title)
                            }
                        } else if (track != null) Column {
                            OutlinedButton(onClick = { selectedOccurrence = allIds.take(index).count { id -> id in filteredById }; selected = track }, enabled = job == null, modifier = Modifier.fillMaxWidth()) {
                                Text(listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString(" — "))
                            }
                            fun change(delta: Int?) {
                                val updated = allIds.toMutableList()
                                val id = updated.removeAt(index)
                                if (delta != null) updated.add(index + delta, id)
                                runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.replacePlaylist(listId, updated) } } }
                            }
                            TextButton(onClick = { change(-1) }, enabled = job == null && index > 0) { Text(t("up")) }
                            TextButton(onClick = { change(1) }, enabled = job == null && index < allIds.lastIndex) { Text(t("down")) }
                            TextButton(onClick = { change(null) }, enabled = job == null) { Text(t("removeFromList")) }
                        }
                    }
                } else if (mode in listOf("albums", "artists") && group == null) {
                    items(groups.keys.sortedBy { it.lowercase() }) { name ->
                        TextButton(onClick = { group = name }, modifier = Modifier.fillMaxWidth()) {
                            Text(name.ifBlank { t("unknown") } + " (" + groups.getValue(name).size + ")")
                        }
                    }
                } else {
                    if (mode == "folders" && group != null) item {
                        val entry = folders.find { it.first == group }
                        Text(entry?.second.orEmpty(), Modifier.semantics { heading() })
                        TextButton(onClick = { renamingFolder = entry }, enabled = job == null && entry != null) { Text(t("renameFolder")) }
                        TextButton(onClick = { deletingFolder = entry }, enabled = job == null && entry != null) { Text(t("deleteFolder")) }
                    } else if (group != null) item {
                        Text(if (mode == "smart") smartName(group.orEmpty()) else group.orEmpty().ifBlank { t("unknown") }, Modifier.semantics { heading() })
                        if (mode == "smart") customFolders.firstOrNull { it.key == group }?.let { folder ->
                            Text(NativeMusicSmartFolders.text(language,folder.rule.name) + ": " + folder.value)
                            TextButton(onClick = { deletingSmartFolder = folder }, enabled = job == null) {
                                Text(NativeMusicSmartFolders.text(language,"remove"))
                            }
                        }
                    }
                    if (visible.isEmpty()) item { Text(t("empty")) }
                    if (visible.isNotEmpty()) item {
                        OutlinedButton(onClick={
                            selectingMultiple = !selectingMultiple
                            selectedIds = emptySet()
                        },enabled=job==null) { Text(bulkLabel(if(selectingMultiple) 1 else 0)) }
                        if(selectingMultiple) {
                            Text(bulkLabel(2)+": "+selectedIds.size)
                            TextButton(onClick={selectedIds=visible.map { it.id }.toSet()},enabled=job==null) {Text(bulkLabel(3))}
                            TextButton(onClick={selectedIds=emptySet()},enabled=job==null) {Text(bulkLabel(4))}
                            if(mode=="folders" && group!=null) {
                                Button(onClick={bulkRemoval=group to selectedIds},enabled=job==null && selectedIds.isNotEmpty()) {Text(bulkLabel(5))}
                            }
                            Button(onClick={bulkRemoval=null to selectedIds},enabled=job==null && selectedIds.isNotEmpty() && playback.musicId.isBlank()) {Text(bulkLabel(6))}
                            if (visible.any { it.id in selectedIds && NativeMusicOwnedFiles.file(context,it)!=null }) {
                                Button(onClick={copyRemoval=selectedIds.toSet()},enabled=job==null && playback.musicId.isBlank()){Text(bulkLabel(12))}
                            }
                            if(playback.musicId.isNotBlank()) Text(bulkLabel(9))
                        }
                    }
                    items(visible, key = { it.id }) { track ->
                        val lastTrack = track.id == resumeTrackId
                        if(selectingMultiple) {
                            Row(Modifier.fillMaxWidth().toggleable(
                                value=track.id in selectedIds, enabled=job==null,
                                role=Role.Checkbox, onValueChange={ checked ->
                                    selectedIds=if(checked) selectedIds+track.id else selectedIds-track.id
                                })) {
                                Checkbox(checked=track.id in selectedIds,onCheckedChange=null,enabled=job==null)
                                Text(listOf(track.title,track.artist).filter { it.isNotBlank() }.joinToString(" — "))
                            }
                        } else Column {
                            val rowModifier = if (lastTrack && mode == "all") {
                                Modifier.focusRequester(lastTrackFocus).semantics { this.selected = true }
                            } else Modifier
                            OutlinedButton(onClick = { selectedOccurrence = visible.indexOfFirst { it.id == track.id }; selected = track },
                                enabled = job == null, modifier = Modifier.fillMaxWidth().then(rowModifier)) {
                                Text(listOf(track.title, track.artist, track.album).filter { it.isNotBlank() }.joinToString(" — "))
                            }
                            if (lastTrack) {
                                TextButton(enabled = job == null, onClick = {
                                    NativeStreamPlaybackService.resumeMusic(context)
                                }) { Text(t("resumeLibrary") + track.title) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLibrarySearch) AlertDialog(onDismissRequest = { showLibrarySearch = false },
        title = { Text(nativeMusicMenuText(language, 5)) },
        text = { OutlinedTextField(searchDraft, { searchDraft = it.take(200) },
            label = { Text(t("search")) }, singleLine = true) },
        confirmButton = { TextButton(onClick = {
            query = searchDraft.trim(); showLibrarySearch = false
            scope.launch { listState.scrollToItem(0) }
        }) { Text(nativeMusicMenuText(language, 7)) } },
        dismissButton = { TextButton(onClick = { showLibrarySearch = false }) { Text(t("cancel")) } })
    if (showMusicEq) NativeMusicEqDialog(language, playback) { showMusicEq = false }
    if (showShazam) NativeShazamDialog(language) { showShazam = false }
    if (showAcoustAccount) NativeAcoustAccountDialog(language, recognitionSettings) { showAcoustAccount = false }
    recognitionReview?.let { result ->
        var rename by remember(result) { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { recognitionReview = null }, title = { Text(t("acoustReview")) },
            text = { Column {
                LazyColumn(Modifier.heightIn(max = 240.dp)) {
                    items(result.matches, key = { it.track.id }) { row ->
                        Text(row.track.fileName + " → " + row.match.artist + " — " + row.match.title)
                    }
                }
                Row(Modifier.fillMaxWidth().toggleable(rename, enabled = playback.musicId.isBlank(),
                    role = Role.Checkbox, onValueChange = { rename = it }).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(checked = rename, onCheckedChange = null, enabled = playback.musicId.isBlank())
                    Text(t("acoustRename"))
                }
                Text(t("renamePrivate"))
            } }, confirmButton = { TextButton(enabled = job == null && recognitionSettings.consent(), onClick = {
                recognitionReview = null
                val shouldRename = rename && playback.musicId.isBlank()
                runWork {
                    var applied = 0
                    var failed = 0
                    for (row in result.matches) {
                        currentCoroutineContext().ensureActive()
                        if (!recognitionSettings.consent()) break
                        try {
                            withContext(Dispatchers.IO) {
                                NativeMusicStore(context).use { store ->
                                    val current = store.tracksByIds(listOf(row.track.id))[row.track.id]
                                    require(current == row.track)
                                    if (shouldRename && NativeStreamPlaybackService.state.value.musicId.isBlank() &&
                                        NativeMusicOwnedFiles.file(context, row.track) != null) {
                                        val name = row.match.artist + " - " + row.match.title
                                        require(NativeMusicOwnedFiles.validBaseName(name))
                                        NativeMusicOwnedFiles.rename(context, row.track, name, row.match)
                                    } else {
                                        check(store.editMetadata(row.track.id, row.match.title, row.match.artist, row.track.album))
                                    }
                                }
                            }
                            applied++
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failed++ }
                    }
                    status = t("acoustMatched") + ": " + applied + ". " + t("failed") + ": " + failed
                }
            }) { Text(t("acoustApply")) } }, dismissButton = { TextButton(onClick = { recognitionReview = null }) { Text(t("cancel")) } })
    }
    if (creatingFolder || renamingFolder != null) {
        val entry = renamingFolder
        var name by remember(entry?.first) { mutableStateOf(entry?.second.orEmpty()) }
        fun dismiss() { creatingFolder = false; renamingFolder = null }
        AlertDialog(onDismissRequest = { dismiss() }, title = { Text(t(if (entry == null) "newFolder" else "renameFolder")) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(t("folderName")) }, singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
                val value = name.trim()
                dismiss()
                runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { store ->
                    if (entry == null) store.createFolder(value) else store.renameFolder(entry.first, value)
                } } }
            }) { Text(t("save")) } },
            dismissButton = { TextButton(onClick = { dismiss() }) { Text(t("cancel")) } })
    }
    deletingFolder?.let { entry ->
        AlertDialog(onDismissRequest = { deletingFolder = null }, title = { Text(t("deleteFolder") + ": " + entry.second) },
            text = { Text(t("confirm")) }, confirmButton = { TextButton(onClick = {
                deletingFolder = null; group = null
                runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.removeFolder(entry.first) } } }
            }) { Text(t("deleteFolder")) } },
            dismissButton = { TextButton(onClick = { deletingFolder = null }) { Text(t("cancel")) } })
    }
    addingToFolder?.let { track ->
        AlertDialog(onDismissRequest = { addingToFolder = null }, title = { Text(t("addFolder") + ": " + track.title) },
            text = { LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(folders, key = { it.first }) { entry ->
                    TextButton(enabled = track.id !in folderMembership[entry.first].orEmpty(), onClick = {
                        addingToFolder = null
                        runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.addToFolder(entry.first, track.id) } } }
                    }) { Text(entry.second) }
                }
                if (folders.isEmpty()) item {
                    TextButton(onClick = { addingToFolder = null; openCollection("folders"); creatingFolder = true }) { Text(t("newFolder")) }
                }
            } }, confirmButton = { TextButton(onClick = { addingToFolder = null }) { Text(t("cancel")) } })
    }
    if (creatingSmartFolder) {
        var name by remember { mutableStateOf("") }
        var criterion by remember { mutableStateOf("") }
        var rule by remember { mutableStateOf(NativeMusicSmartRule.TITLE) }
        val rules = NativeMusicSmartRule.entries
        AlertDialog(onDismissRequest = { creatingSmartFolder = false },
            title = { Text(NativeMusicSmartFolders.text(language,"create")) },
            text = { Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it.take(120) },
                    label = { Text(NativeMusicSmartFolders.text(language,"name")) }, singleLine = true)
                ReaderCompactChoice(NativeMusicSmartFolders.text(language, "rule"),
                    rules.map { NativeMusicSmartFolders.text(language,it.name) }, rules.indexOf(rule)) { index ->
                    rules.getOrNull(index)?.let { rule = it; criterion = "" }
                }
                OutlinedTextField(criterion, { criterion = it.take(200) },
                    label = { Text(NativeMusicSmartFolders.text(language,"value")) }, singleLine = true)
            } },
            confirmButton = { TextButton(enabled = job == null && NativeMusicSmartFolders.valid(name,rule,criterion), onClick = {
                val n = name; val r = rule; val v = criterion
                creatingSmartFolder = false
                runWork { withContext(Dispatchers.IO) { NativeMusicSmartFolderStore.add(context,n,r,v) } }
            }) { Text(t("save")) } },
            dismissButton = { TextButton(onClick = { creatingSmartFolder = false }) { Text(t("cancel")) } })
    }
    deletingSmartFolder?.let { folder ->
        AlertDialog(onDismissRequest = { deletingSmartFolder = null },
            title = { Text(NativeMusicSmartFolders.text(language,"remove") + ": " + folder.name) },
            text = { Text(NativeMusicSmartFolders.text(language,"keep")) },
            confirmButton = { TextButton(enabled = job == null, onClick = {
                deletingSmartFolder = null
                runWork {
                    withContext(Dispatchers.IO) { NativeMusicSmartFolderStore.remove(context, folder.id) }
                    group = null
                }
            }) { Text(NativeMusicSmartFolders.text(language,"remove")) } },
            dismissButton = { TextButton(onClick = { deletingSmartFolder = null }) { Text(t("cancel")) } })
    }
    if (creatingList) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { creatingList = false }, title = { Text(t("newList")) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(t("listName")) }) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
                creatingList = false
                val value = name
                runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.createPlaylist(value) } } }
            }) { Text(t("save")) } },
            dismissButton = { TextButton(onClick = { creatingList = false }) { Text(t("cancel")) } })
    }
    addingToList?.let { track ->
        AlertDialog(onDismissRequest = { addingToList = null }, title = { Text(t("addList") + ": " + track.title) },
            text = { LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(playlists, key = { it.first }) { entry ->
                    TextButton(onClick = {
                        addingToList = null
                        runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { store ->
                            store.replacePlaylist(entry.first, store.playlistTrackIds(entry.first) + track.id)
                        } } }
                    }) { Text(entry.second) }
                }
                if (playlists.isEmpty()) item {
                    TextButton(onClick = { addingToList = null; openCollection("lists"); creatingList = true }) { Text(t("newList")) }
                }
            } }, confirmButton = { TextButton(onClick = { addingToList = null }) { Text(t("cancel")) } })
    }
    deletingList?.let { entry ->
        AlertDialog(onDismissRequest = { deletingList = null }, title = { Text(t("removeList") + ": " + entry.second) },
            text = { Text(t("confirm")) }, confirmButton = { TextButton(onClick = {
                deletingList = null; group = null
                runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.removePlaylist(entry.first) } } }
            }) { Text(t("removeList")) } },
            dismissButton = { TextButton(onClick = { deletingList = null }) { Text(t("cancel")) } })
    }
    selected?.let { track ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(track.title) },
            text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                    val count = NativeMusicLibrary.duplicates(track, tracks).size
                    if (count > 0) Text(t("duplicates") + ": " + count)
                    TextButton(onClick = {
                        selected = null
                        if (visible.getOrNull(selectedOccurrence)?.id == track.id) startSelection(selectedOccurrence)
                        else NativeStreamPlaybackService.startMusic(context, listOf(track.id), 0)
                    }) { Text(t("play")) }
                    TextButton(onClick = { selected = null; addingToList = track }) { Text(t("addList")) }
                    TextButton(onClick = { selected = null; addingToFolder = track }) { Text(t("addFolder")) }
                    if (mode == "folders" && group != null) TextButton(onClick = {
                        val folderId = group.orEmpty()
                        selected = null
                        runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.removeFromFolder(folderId, track.id) } } }
                    }) { Text(t("removeFolderTrack")) }
                    TextButton(onClick = {
                        selected = null
                        try {
                            val source = Uri.parse(track.uri)
                            val uri = if (source.scheme == "file") {
                                val file = java.io.File(requireNotNull(source.path)).canonicalFile
                                require(file.toPath().startsWith(java.io.File(context.filesDir, "music-imports").canonicalFile.toPath()))
                                androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".readerprovider", file)
                            } else source
                            require(uri.scheme == "content")
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = context.contentResolver.getType(uri)?.takeIf { it.startsWith("audio/") } ?: "audio/*"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                clipData = ClipData.newRawUri(track.fileName, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, t("share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) { status = t("error") }
                    }) { Text(t("share")) }
                    if (Uri.parse(track.uri).scheme == "file") TextButton(
                        enabled = playback.musicId.isBlank(),
                        onClick = { selected = null; renamingFile = track }
                    ) { Text(t("renameFile")) }
                    TextButton(onClick = { selected = null; identifyMusic(listOf(track)) }) { Text(t("identify")) }
                    TextButton(onClick = { selected = null; editing = track }) { Text(t("edit")) }
                    TextButton(onClick = {
                        selected = null
                        runWork { withContext(Dispatchers.IO) {
                            NativeMusicStore(context).use { it.favorite(track.id, !track.favorite) }
                        } }
                    }) { Text(t(if (track.favorite) "removeFavorite" else "addFavorite")) }
                    TextButton(onClick = { selected = null; removing = track }) { Text(t("remove")) }
                }
            }, confirmButton = { TextButton(onClick = { selected = null }) { Text(t("back")) } })
    }
    renamingFile?.let { track ->
        var name by remember(track.id) { mutableStateOf(track.fileName.substringBeforeLast('.', track.fileName)) }
        AlertDialog(onDismissRequest = { renamingFile = null }, title = { Text(t("renameFile")) },
            text = { Column {
                Text(t("renamePrivate"))
                OutlinedTextField(name, { name = it }, label = { Text(t("fileName")) }, singleLine = true)
            } },
            confirmButton = { TextButton(enabled = playback.musicId.isBlank() && NativeMusicOwnedFiles.validBaseName(name), onClick = {
                renamingFile = null
                runWork { withContext(Dispatchers.IO + NonCancellable) {
                    NativeMusicOwnedFiles.rename(context, track, name)
                } }
            }) { Text(t("save")) } },
            dismissButton = { TextButton(onClick = { renamingFile = null }) { Text(t("cancel")) } })
    }
    editing?.let { track ->
        var title by remember(track.id) { mutableStateOf(track.title) }
        var artist by remember(track.id) { mutableStateOf(track.artist) }
        var album by remember(track.id) { mutableStateOf(track.album) }
        AlertDialog(onDismissRequest = { editing = null }, title = { Text(t("edit")) },
            text = { Column {
                OutlinedTextField(title, { title = it }, label = { Text(t("song")) })
                OutlinedTextField(artist, { artist = it }, label = { Text(t("artist")) })
                OutlinedTextField(album, { album = it }, label = { Text(t("album")) })
            } }, confirmButton = { TextButton(onClick = {
                val edited = NativeMusicLibrary.edit(track, title, artist, album)
                editing = null
                runWork { withContext(Dispatchers.IO) {
                    NativeMusicStore(context).use { it.editMetadata(edited.id, edited.title, edited.artist, edited.album) }
                } }
            }) { Text(t("save")) } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(t("cancel")) } })
    }
    copyRemoval?.let { ids ->
        AlertDialog(onDismissRequest={copyRemoval=null},title={Text(bulkLabel(12)+": "+ids.size)},
            text={Text(bulkLabel(13))},dismissButton={TextButton(onClick={copyRemoval=null}){Text(t("cancel"))}},
            confirmButton={TextButton(enabled=job==null && playback.musicId.isBlank(),onClick={
                copyRemoval=null
                runWork {
                    val result=withContext(Dispatchers.IO){NativeMusicOwnedFiles.removeSelected(context,ids)}
                    selectedIds=emptySet();selectingMultiple=false
                    status=bulkLabel(10)+": "+result.removed+". "+bulkLabel(14)+": "+result.bytes+". "+t("failed")+": "+result.failed+". "+bulkLabel(15)+": "+result.skipped
                }
            }){Text(bulkLabel(12))}})
    }
    listRemoval?.let { (listId,original,positions) ->
        AlertDialog(onDismissRequest={listRemoval=null},title={Text(t("removeFromList")+": "+positions.size)},
            text={Text(bulkLabel(11))},dismissButton={TextButton(onClick={listRemoval=null}){Text(t("cancel"))}},
            confirmButton={TextButton(enabled=job==null && playback.musicId.isBlank(),onClick={
                listRemoval=null
                runWork {
                    withContext(Dispatchers.IO){
                        check(NativeStreamPlaybackService.state.value.musicId.isBlank())
                        NativeMusicStore(context).use { store ->
                            check(store.playlistTrackIds(listId)==original)
                            store.replacePlaylist(listId,original.filterIndexed { index,_ -> index !in positions })
                        }
                    }
                    selectedPositions=emptySet();selectingMultiple=false;status=bulkLabel(10)+": "+positions.size
                }
            }){Text(t("removeFromList"))}})
    }
    bulkRemoval?.let { (folderId, ids) ->
        val label = bulkLabel(if(folderId==null) 6 else 5)
        AlertDialog(onDismissRequest={bulkRemoval=null},title={Text(label+": "+ids.size)},
            text={Text(bulkLabel(if(folderId==null) 7 else 8))},
            confirmButton={TextButton(enabled=job==null && (folderId!=null || playback.musicId.isBlank()),onClick={
                bulkRemoval=null
                if(folderId!=null || NativeStreamPlaybackService.state.value.musicId.isBlank()) {
                    runWork {
                        val removed=withContext(Dispatchers.IO) {
                            if(folderId==null && NativeStreamPlaybackService.state.value.musicId.isNotBlank()) error("active queue")
                            NativeMusicStore(context).use { store ->
                                if(folderId==null) store.removeSelected(ids) else store.removeSelectedFromFolder(folderId,ids)
                            }
                        }
                        selectedIds=emptySet();selectingMultiple=false
                        status=bulkLabel(10)+": "+removed+" / "+ids.size
                    }
                }
            }){Text(label)}},
            dismissButton={TextButton(onClick={bulkRemoval=null}){Text(t("cancel"))}})
    }
    removing?.let { track ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text(t("remove") + ": " + track.title) },
            text = { Text(t("confirm")) }, confirmButton = { TextButton(onClick = {
                removing = null
                runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.remove(track.id) } } }
            }) { Text(t("remove")) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(t("cancel")) } })
    }
}

private fun nativeMusicBulkLabel(language: String,key: Int): String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Seleccionar varias canciones","Select multiple songs","Sélectionner plusieurs morceaux","Mehrere Titel auswählen","Seleziona più brani","Selecionar várias faixas"),
        listOf("Terminar selección","Finish selection","Terminer la sélection","Auswahl beenden","Termina selezione","Terminar seleção"),
        listOf("Seleccionadas","Selected","Sélectionnés","Ausgewählt","Selezionati","Selecionadas"),
        listOf("Seleccionar todas las visibles","Select all visible","Tout sélectionner","Alle sichtbaren auswählen","Seleziona tutti i visibili","Selecionar todas as visíveis"),
        listOf("Deseleccionar todas","Deselect all","Tout désélectionner","Auswahl aufheben","Deseleziona tutti","Desmarcar todas"),
        listOf("Quitar de esta carpeta","Remove from this folder","Retirer de ce dossier","Aus diesem Ordner entfernen","Rimuovi da questa cartella","Remover desta pasta"),
        listOf("Eliminar de la biblioteca","Remove from library","Retirer de la bibliothèque","Aus Bibliothek entfernen","Rimuovi dalla libreria","Remover da biblioteca"),
        listOf("Se quitarán los registros seleccionados de la biblioteca y sus listas y carpetas. No se borrarán los archivos.","Selected library records and their list and folder references will be removed. Files will not be deleted.","Les entrées sélectionnées et leurs références seront retirées. Les fichiers seront conservés.","Die ausgewählten Bibliothekseinträge und Verweise werden entfernt. Dateien bleiben erhalten.","Saranno rimosse le voci selezionate e i riferimenti. I file non saranno eliminati.","Os registos selecionados e as referências serão removidos. Os ficheiros serão mantidos."),
        listOf("Solo se quitarán de esta carpeta virtual.","Only this virtual folder membership will be removed.","Seuls les liens de ce dossier virtuel seront retirés.","Nur die Zuordnung zu diesem virtuellen Ordner wird entfernt.","Saranno rimossi solo da questa cartella virtuale.","Serão removidas apenas desta pasta virtual."),
        listOf("Detén la reproducción para eliminar de la biblioteca.","Stop playback to remove from the library.","Arrêtez la lecture pour retirer de la bibliothèque.","Beende die Wiedergabe zum Entfernen aus der Bibliothek.","Interrompi la riproduzione per rimuovere dalla libreria.","Pare a reprodução para remover da biblioteca."),
        listOf("Eliminadas","Removed","Retirés","Entfernt","Rimossi","Removidas"),
        listOf("Solo se quitarán las posiciones seleccionadas de esta lista. Se conservan las canciones y sus archivos.","Only the selected occurrences in this playlist are removed. Songs and files are kept.","Seules les occurrences sélectionnées de cette liste seront retirées. Les fichiers sont conservés.","Nur ausgewählte Einträge dieser Liste werden entfernt. Titel und Dateien bleiben erhalten.","Saranno rimosse solo le occorrenze selezionate dalla lista. I brani e i file saranno conservati.","Serão removidas apenas as ocorrências selecionadas desta lista. As faixas e ficheiros serão mantidos."),
        listOf("Eliminar copias privadas","Delete private copies","Supprimer les copies privées","Private Kopien löschen","Elimina copie private","Eliminar cópias privadas"),
        listOf("Se borrarán definitivamente las copias privadas seleccionadas y sus registros. Se conservarán los originales externos. Las copias compartidas se omitirán.","Selected private copies and their records will be permanently deleted. External originals and shared copies are kept.","Les copies privées et leurs entrées seront supprimées définitivement. Les originaux externes et les copies partagées sont conservés.","Ausgewählte private Kopien und Einträge werden endgültig gelöscht. Externe Originale und geteilte Kopien bleiben erhalten.","Le copie private e i relativi record saranno eliminati definitivamente. Originali esterni e copie condivise restano.","As cópias privadas e os registos serão eliminados definitivamente. Originais externos e cópias partilhadas serão mantidos."),
        listOf("Bytes de archivos eliminados","Deleted file bytes","Octets supprimés","Gelöschte Dateibytes","Byte dei file eliminati","Bytes dos ficheiros eliminados"),
        listOf("Omitidas","Skipped","Ignorées","Übersprungen","Saltate","Ignoradas")
    )[key][index]
}
