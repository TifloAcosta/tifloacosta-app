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
internal fun NativeRadioScreen(language: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun t(key: String) = NativeMusicText.get(language, key)
    val prefs = remember { context.getSharedPreferences("native-radio-v1", android.content.Context.MODE_PRIVATE) }
    var favorites by remember { mutableStateOf(NativeRadioFavorites.load(prefs)) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf(prefs.getString("name", "").orEmpty()) }
    var country by rememberSaveable { mutableStateOf(prefs.getString("country", "").orEmpty()) }
    var lang by rememberSaveable { mutableStateOf(prefs.getString("language", "").orEmpty()) }
    var genre by rememberSaveable { mutableStateOf(prefs.getString("genre", "").orEmpty()) }
    var stations by remember { mutableStateOf(emptyList<NativeRadioStation>()) }
    var status by remember { mutableStateOf("") }
    var offset by remember { mutableIntStateOf(0) }
    var searched by remember { mutableStateOf(false) }
    var canMore by remember { mutableStateOf(true) }
    var filters by remember { mutableStateOf(listOf("", "", "", "")) }
    var job by remember { mutableStateOf<Job?>(null) }
    var activeUrl by rememberSaveable { mutableStateOf(prefs.getString("activeUrl", "").orEmpty()) }
    val playback by NativeStreamPlaybackService.state.collectAsState()
    fun search(next: Boolean) {
        if (job != null) return
        if (!next) {
            filters = listOf(name, country, lang, genre); offset = 0; stations = emptyList(); onlyFavorites = false; canMore = true; searched = false
            prefs.edit().putString("name", name).putString("country", country).putString("language", lang).putString("genre", genre).apply()
        }
        val requested = offset
        job = scope.launch {
            status = t("loading")
            try {
                val result = NativeRadioDirectory.search(filters[0], filters[1], filters[2], filters[3], requested)
                val previousSize = stations.size
                stations = (stations + result).distinctBy { it.id }
                canMore = result.isNotEmpty() && stations.size > previousSize
                offset = requested + 50
                searched = true
                status = t("radioResults") + ": " + stations.size
            } catch (e: CancellationException) { throw e }
            catch (e: NativeOnlineMusicException) { status = t(e.textKey) }
            catch (_: Exception) { status = t("error") }
            finally { job = null }
        }
    }
    BackHandler { onBack() }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { TextButton(onClick = onBack) { Text(t("back")) }
            Text(t("radio"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() }) }
        if (activeUrl.isNotBlank() && playback.url == activeUrl) item {
            Text(playback.title)
            if (playback.failed) Text(t("error"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (playback.preparing) Text(t("loading"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Button(onClick = { NativeStreamPlaybackService.toggle(context) }) { Text(t(if (playback.playing || playback.preparing) "pause" else "play")) }
            TextButton(onClick = { NativeStreamPlaybackService.stop(context) }) { Text(t("stop")) }
        }
        item { OutlinedTextField(name, { name = it }, label = { Text(t("radioName")) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(country, { country = it }, label = { Text(t("radioCountry")) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(lang, { lang = it }, label = { Text(t("radioLanguage")) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(genre, { genre = it }, label = { Text(t("radioGenre")) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { Button(onClick = { search(false) }, enabled = job == null) { Text(t("radioSearch")) } }
        if (job != null) item { TextButton(onClick = { job?.cancel(); status = t("cancel") }) { Text(t("cancel")) } }
        if (status.isNotBlank()) item { Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        item { FilterChip(selected = onlyFavorites, onClick = { onlyFavorites = !onlyFavorites }, label = { Text(t("favorites")) }) }
        items(if (onlyFavorites) favorites else stations, key = { it.id }) { station ->
            Column {
            OutlinedButton(onClick = {
                try {
                    NativeStreamPlaybackService.start(context, NativeEpisode(station.name, station.url), onlineMusic = true)
                    activeUrl = station.url
                    prefs.edit().putString("activeUrl", activeUrl).apply()
                    scope.launch { try { NativeRadioDirectory.countClick(station.id) } catch (e: CancellationException) { throw e } catch (_: Exception) {} }
                } catch (_: Exception) { status = t("error") }
            }, modifier = Modifier.fillMaxWidth()) {
                Text(listOf(station.name, station.country, station.language).filter { it.isNotBlank() }.joinToString(" — "))
            }
            val saved = favorites.any { it.id == station.id }
            TextButton(onClick = {
                val updated = if (saved) favorites.filterNot { it.id == station.id } else favorites + station
                if (NativeRadioFavorites.save(prefs, updated)) favorites = updated else status = t("error")
            }, modifier = Modifier.semantics { contentDescription = t(if (saved) "removeFavorite" else "addFavorite") + ": " + station.name }) { Text(t(if (saved) "removeFavorite" else "addFavorite")) }
            }
        }
        if (searched && canMore && !onlyFavorites) item { TextButton(onClick = { search(true) }, enabled = job == null) { Text(t("radioMore")) } }
    }
}
