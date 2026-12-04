package com.tifloacosta.nativeprototype

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
internal fun NativeMusicScreen(language: String, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    fun t(key: String) = NativeMusicText.get(language, key)
    val playback by NativeStreamPlaybackService.state.collectAsState()
    var selectedOccurrence by remember { mutableIntStateOf(-1) }
    var tracks by remember { mutableStateOf(emptyList<NativeMusicTrack>()) }
    var recent by remember { mutableStateOf(emptyList<String>()) }
    var playlists by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var membership by remember { mutableStateOf(emptyMap<String, List<String>>()) }
    var creatingList by remember { mutableStateOf(false) }
    var addingToList by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var deletingList by remember { mutableStateOf<Pair<String, String>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf("all") }
    var sort by rememberSaveable { mutableStateOf("song") }
    var showSort by remember { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var selected by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var editing by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var removing by remember { mutableStateOf<NativeMusicTrack?>(null) }

    suspend fun reload() {
        val data = withContext(Dispatchers.IO) {
            NativeMusicStore(context).use { store ->
                val lists = store.playlists()
                Triple(store.tracks(), store.recentTrackIds(), lists.associateWith { store.playlistTrackIds(it.first) })
            }
        }
        tracks = data.first
        recent = data.second
        playlists = data.third.keys.toList()
        membership = data.third.mapKeys { it.key.first }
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
    fun importFiles(files: List<Uri>, tree: Uri? = null) {
        runWork {
            status = t("loading")
            val batch = NativeMusicBatchImport(context)
            val documents = if (tree == null) files else batch.folderDocuments(tree)
            val result = batch.importDocuments(documents, tree) { done, total ->
                withContext(Dispatchers.Main) { status = t("loading") + ": $done / $total" }
            }
            status = t("imported") + ": " + result.imported + ". " + t("existing") + ": " +
                result.existing + ". " + t("failed") + ": " + result.failed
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
        else if (group != null) group = null
        else if (mode != "all") { mode = "all"; query = "" }
        else onBack()
    }
    BackHandler { back() }

    val filtered = NativeMusicLibrary.sorted(NativeMusicLibrary.search(tracks, query), sort)
    val smart = remember(tracks, recent, filtered) { NativeMusicLibrary.smartFolders(tracks, filtered, recent.toSet()) }
    val groups = when (mode) {
        "albums" -> NativeMusicLibrary.albums(filtered)
        "artists" -> NativeMusicLibrary.artists(filtered)
        else -> emptyMap()
    }
    val visible = when (mode) {
        "favorites" -> filtered.filter { it.favorite }
        "recent" -> recent.mapNotNull { id -> filtered.find { it.id == id } }
        "albums", "artists" -> groups[group].orEmpty()
        "lists" -> membership[group].orEmpty().mapNotNull { id -> filtered.find { it.id == id } }
        "smart" -> smart[group].orEmpty()
        else -> filtered
    }

    fun startSelection(index: Int) {
        if (index in visible.indices) NativeStreamPlaybackService.startMusic(context, visible.map { it.id }, index, if (mode == "lists") group.orEmpty() else "")
    }
    LaunchedEffect(playback.musicId, playback.playing) {
        if (playback.musicId.isNotBlank() && playback.playing) {
            recent = withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.recentTrackIds() } }
        }
    }

    Scaffold { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                TextButton(onClick = { back() }) { Text(t("back")) }
                Text(t("title"), style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() })
            }
            if (playback.musicId.isNotBlank()) item {
                NativeMusicTransport(language)
            }
            if (visible.isNotEmpty() && !(mode in listOf("smart", "lists", "albums", "artists") && group == null)) item {
                Button(onClick = { startSelection(0) }, enabled = job == null, modifier = Modifier.fillMaxWidth()) { Text(t("playAll")) }
            }
            item { Button(onClick = { filesPicker.launch(arrayOf("audio/*")) }, enabled = job == null,
                modifier = Modifier.fillMaxWidth()) { Text(t("files")) } }
            item { Button(onClick = { folderPicker.launch(null) }, enabled = job == null,
                modifier = Modifier.fillMaxWidth()) { Text(t("folder")) } }
            if (status.isNotBlank()) item { Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            if (job != null) item { TextButton(onClick = { job?.cancel(); status = t("cancel") }) { Text(t("cancel")) } }
            item { OutlinedTextField(value = query, onValueChange = { query = it },
                label = { Text(t("search")) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item {
                Box {
                    OutlinedButton(onClick = { showSort = true }, modifier = Modifier.fillMaxWidth()) { Text(t("sort") + ": " + t(sort)) }
                    DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                        listOf("song", "artist", "album", "duration", "fileName").forEach { key ->
                            DropdownMenuItem(text = { Text(t(key)) }, onClick = { sort = key; showSort = false }, modifier = Modifier.semantics { this.selected = sort == key })
                        }
                    }
                }
            }
            items(listOf("all", "favorites", "albums", "artists", "recent", "lists", "smart")) { key ->
                OutlinedButton(onClick = { mode = key; group = null },
                    modifier = Modifier.fillMaxWidth().semantics { this.selected = mode == key }) { Text(t(key)) }
            }
            if (mode == "smart" && group == null) {
                items(smart.keys.toList()) { key ->
                    TextButton(onClick = { group = key }, modifier = Modifier.fillMaxWidth()) { Text(t(key) + " (" + smart.getValue(key).size + ")") }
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
                items(allIds.size, key = { index -> "$listId:$index" }) { index ->
                    val track = filtered.find { it.id == allIds[index] }
                    if (track != null) Column {
                        OutlinedButton(onClick = { selectedOccurrence = allIds.take(index).count { id -> filtered.any { it.id == id } }; selected = track }, enabled = job == null, modifier = Modifier.fillMaxWidth()) {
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
                if (group != null) item { Text(if (mode == "smart") t(group.orEmpty()) else group.orEmpty().ifBlank { t("unknown") }, Modifier.semantics { heading() }) }
                if (visible.isEmpty()) item { Text(t("empty")) }
                items(visible, key = { it.id }) { track ->
                    OutlinedButton(onClick = { selectedOccurrence = visible.indexOfFirst { it.id == track.id }; selected = track }, enabled = job == null, modifier = Modifier.fillMaxWidth()) {
                        Text(listOf(track.title, track.artist, track.album).filter { it.isNotBlank() }.joinToString(" — "))
                    }
                }
            }
        }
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
                    TextButton(onClick = { addingToList = null; mode = "lists"; group = null; creatingList = true }) { Text(t("newList")) }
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
                Column {
                    val count = NativeMusicLibrary.duplicates(track, tracks).size
                    if (count > 0) Text(t("duplicates") + ": " + count)
                    TextButton(onClick = {
                        selected = null
                        if (visible.getOrNull(selectedOccurrence)?.id == track.id) startSelection(selectedOccurrence)
                        else NativeStreamPlaybackService.startMusic(context, listOf(track.id), 0)
                    }) { Text(t("play")) }
                    TextButton(onClick = { selected = null; addingToList = track }) { Text(t("addList")) }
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
    removing?.let { track ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text(t("remove") + ": " + track.title) },
            text = { Text(t("confirm")) }, confirmButton = { TextButton(onClick = {
                removing = null
                runWork { withContext(Dispatchers.IO) { NativeMusicStore(context).use { it.remove(track.id) } } }
            }) { Text(t("remove")) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(t("cancel")) } })
    }
}
