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
    var tracks by remember { mutableStateOf(emptyList<NativeMusicTrack>()) }
    var recent by remember { mutableStateOf(emptyList<String>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf("all") }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var selected by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var editing by remember { mutableStateOf<NativeMusicTrack?>(null) }
    var removing by remember { mutableStateOf<NativeMusicTrack?>(null) }

    suspend fun reload() {
        val data = withContext(Dispatchers.IO) {
            NativeMusicStore(context).use { it.tracks() to it.recentTrackIds() }
        }
        tracks = data.first
        recent = data.second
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

    val filtered = NativeMusicLibrary.search(tracks, query)
    val groups = when (mode) {
        "albums" -> NativeMusicLibrary.albums(filtered)
        "artists" -> NativeMusicLibrary.artists(filtered)
        else -> emptyMap()
    }
    val visible = when (mode) {
        "favorites" -> filtered.filter { it.favorite }
        "recent" -> recent.mapNotNull { id -> filtered.find { it.id == id } }
        "albums", "artists" -> groups[group].orEmpty()
        else -> filtered
    }

    Scaffold { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                TextButton(onClick = { back() }) { Text(t("back")) }
                Text(t("title"), style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() })
            }
            item { Button(onClick = { filesPicker.launch(arrayOf("audio/*")) }, enabled = job == null,
                modifier = Modifier.fillMaxWidth()) { Text(t("files")) } }
            item { Button(onClick = { folderPicker.launch(null) }, enabled = job == null,
                modifier = Modifier.fillMaxWidth()) { Text(t("folder")) } }
            if (status.isNotBlank()) item { Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            if (job != null) item { TextButton(onClick = { job?.cancel(); status = t("cancel") }) { Text(t("cancel")) } }
            item { OutlinedTextField(value = query, onValueChange = { query = it },
                label = { Text(t("search")) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            items(listOf("all", "favorites", "albums", "artists", "recent")) { key ->
                OutlinedButton(onClick = { mode = key; group = null },
                    modifier = Modifier.fillMaxWidth().semantics { this.selected = mode == key }) { Text(t(key)) }
            }
            if (mode in listOf("albums", "artists") && group == null) {
                items(groups.keys.sortedBy { it.lowercase() }) { name ->
                    TextButton(onClick = { group = name }, modifier = Modifier.fillMaxWidth()) {
                        Text(name.ifBlank { t("unknown") } + " (" + groups.getValue(name).size + ")")
                    }
                }
            } else {
                if (group != null) item { Text(group.orEmpty().ifBlank { t("unknown") }, Modifier.semantics { heading() }) }
                if (visible.isEmpty()) item { Text(t("empty")) }
                items(visible, key = { it.id }) { track ->
                    OutlinedButton(onClick = { selected = track }, enabled = job == null, modifier = Modifier.fillMaxWidth()) {
                        Text(listOf(track.title, track.artist, track.album).filter { it.isNotBlank() }.joinToString(" — "))
                    }
                }
            }
        }
    }

    selected?.let { track ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(track.title) },
            text = {
                Column {
                    val count = NativeMusicLibrary.duplicates(track, tracks).size
                    if (count > 0) Text(t("duplicates") + ": " + count)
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
