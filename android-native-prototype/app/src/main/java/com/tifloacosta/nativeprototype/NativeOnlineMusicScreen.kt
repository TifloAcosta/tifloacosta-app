package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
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
internal fun NativeOnlineMusicScreen(provider: String, language: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun t(key: String) = NativeMusicText.get(language, key)
    var query by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf("") }
    var appliedQuery by remember { mutableStateOf("") }
    var appliedGenre by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf(emptyList<NativeOnlineMusicItem>()) }
    var recording by remember { mutableStateOf<NativeOnlineMusicItem?>(null) }
    var tracks by remember { mutableStateOf(emptyList<NativeOnlineMusicItem>()) }
    var status by remember { mutableStateOf("") }
    var offset by remember { mutableIntStateOf(0) }
    var canMore by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var activeUrl by rememberSaveable { mutableStateOf("") }
    val playback by NativeStreamPlaybackService.state.collectAsState()

    fun runWork(work: suspend () -> Unit) {
        if (job != null) return
        job = scope.launch {
            status = t("loading")
            try { work() }
            catch (e: CancellationException) { status = t("cancel"); throw e }
            catch (e: NativeOnlineMusicException) { status = t(e.textKey) }
            catch (_: Exception) { status = t("error") }
            finally { job = null }
        }
    }

    fun search(more: Boolean) {
        if (job != null) return
        if (!more) {
            appliedQuery = query
            appliedGenre = genre
            rows = emptyList()
            offset = 0
            canMore = false
        }
        runWork {
            val result = when (provider) {
                "Jamendo" -> NativeOnlineMusicDirectory.jamendo(appliedQuery, appliedGenre, offset)
                "Audius" -> NativeOnlineMusicDirectory.audius(appliedQuery, offset)
                else -> NativeOnlineMusicDirectory.archive(appliedQuery, offset)
            }
            val previousSize = rows.size
            rows = (rows + result).distinctBy { it.id }
            offset += 30
            canMore = result.isNotEmpty() && rows.size > previousSize
            status = if (rows.isEmpty()) t("empty") else ""
        }
    }

    fun back() {
        if (job != null) job?.cancel()
        else if (recording != null) { recording = null; tracks = emptyList(); status = "" }
        else onBack()
    }

    BackHandler { back() }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            TextButton(onClick = { back() }) { Text(t("back")) }
            Text(recording?.title ?: provider, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        }
        if (activeUrl.isNotBlank() && playback.url == activeUrl) item {
            Text(playback.title)
            if (playback.failed) Text(t("error"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (playback.preparing) Text(t("loading"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Button(onClick = { NativeStreamPlaybackService.toggle(context) }) { Text(t(if (playback.playing || playback.preparing) "pause" else "play")) }
            TextButton(onClick = { NativeStreamPlaybackService.stop(context) }) { Text(t("stop")) }
        }
        if (recording == null) {
            item { OutlinedTextField(query, { query = it }, label = { Text(t("search")) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            if (provider == "Jamendo") item {
                var expanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { expanded = true }) { Text(t("radioGenre") + ": " + t(if (genre.isBlank()) "allGenres" else "genre_" + genre)) }
                    DropdownMenu(expanded, { expanded = false }) {
                        listOf("", "rock", "pop", "jazz", "classical", "electronic", "folk", "ambient", "blues").forEach { value ->
                            DropdownMenuItem(text = { Text(t(if (value.isBlank()) "allGenres" else "genre_" + value)) }, onClick = { genre = value; expanded = false })
                        }
                    }
                }
            }
            item { Button(onClick = { search(false) }, enabled = job == null) { Text(t("search")) } }
        }
        if (status.isNotBlank()) item { Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (job != null) item { TextButton(onClick = { job?.cancel() }) { Text(t("cancel")) } }
        items(if (recording == null) rows else tracks, key = { it.id }) { row ->
            OutlinedButton(enabled = job == null, modifier = Modifier.fillMaxWidth(), onClick = {
                if (row.url.isBlank()) {
                    recording = row
                    tracks = emptyList()
                    runWork {
                        tracks = NativeOnlineMusicDirectory.archiveTracks(row.id)
                        status = if (tracks.isEmpty()) t("empty") else ""
                    }
                } else {
                    try {
                        NativeStreamPlaybackService.start(context, NativeEpisode(row.title, row.url), onlineMusic = true)
                        activeUrl = row.url
                    } catch (_: Exception) { status = t("error") }
                }
            }) { Text(listOf(row.title, row.artist).filter { it.isNotBlank() }.joinToString(" — ")) }
        }
        if (recording == null && canMore) item { TextButton(onClick = { search(true) }, enabled = job == null) { Text(t("radioMore")) } }
        if (recording != null && job == null) item {
            TextButton(onClick = {
                val id = recording?.id ?: return@TextButton
                try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://archive.org/details/" + android.net.Uri.encode(id)))) }
                catch (_: Exception) { status = t("error") }
            }) { Text("Internet Archive") }
        }
    }
}
