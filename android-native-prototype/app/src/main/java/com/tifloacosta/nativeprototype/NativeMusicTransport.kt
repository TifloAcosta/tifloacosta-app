package com.tifloacosta.nativeprototype

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import android.os.SystemClock
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
internal fun NativeMusicTransport(language: String) {
    val context = LocalContext.current
    val playback by NativeStreamPlaybackService.state.collectAsState()
    fun t(key: String) = NativeMusicText.get(language, key)
    if (playback.musicId.isBlank()) return
    fun time(ms: Int): String {
        val s = ms.coerceAtLeast(0) / 1000
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    }
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    if (showEq) NativeMusicEqDialog(language, playback) { showEq = false }
    var seeking by remember(playback.musicId) { mutableStateOf<Float?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(playback.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        if (playback.queueIndex in 1..playback.queueSize) {
            Text(nativeMusicQueueProgress(language,playback.queueIndex,playback.queueSize))
        }
        if (playback.failed) Text(t("error"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        else if (playback.preparing) Text(t("loading"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Button(onClick = { NativeStreamPlaybackService.toggle(context) }, modifier = Modifier.fillMaxWidth()) {
            Text(t(if (playback.playing || playback.preparing) "pause" else "play"))
        }
        OutlinedButton(onClick = { NativeStreamPlaybackService.previous(context) }, enabled = !playback.preparing && (playback.queueIndex > 1 || playback.repeat == NativeMusicRepeat.ALL), modifier = Modifier.fillMaxWidth()) { Text(t("previous")) }
        OutlinedButton(onClick = { NativeStreamPlaybackService.next(context) }, enabled = !playback.preparing && (playback.queueIndex < playback.queueSize || playback.repeat == NativeMusicRepeat.ALL), modifier = Modifier.fillMaxWidth()) { Text(t("next")) }
        OutlinedButton(onClick = { showOptions = !showOptions },
            modifier = Modifier.fillMaxWidth().semantics {
                stateDescription = t(if (showOptions) "expanded" else "collapsed")
            }) { Text(t("options")) }
        if (showOptions) {
            OutlinedButton(onClick = { NativeStreamPlaybackService.jumpMusic(context, false) }, enabled = !playback.preparing && playback.duration > 0, modifier = Modifier.fillMaxWidth()) { Text(t("jumpBack")) }
            OutlinedButton(onClick = { NativeStreamPlaybackService.jumpMusic(context, true) }, enabled = !playback.preparing && playback.duration > 0, modifier = Modifier.fillMaxWidth()) { Text(t("jumpForward")) }
            OutlinedButton(onClick = { NativeStreamPlaybackService.shuffle(context) }, enabled = !playback.preparing, modifier = Modifier.fillMaxWidth().semantics { stateDescription = t(if (playback.shuffle) "active" else "inactive") }) { Text(t("shuffle")) }
            OutlinedButton(onClick = { NativeStreamPlaybackService.repeat(context) }, enabled = !playback.preparing, modifier = Modifier.fillMaxWidth()) {
                Text(t(when(playback.repeat) {
                    NativeMusicRepeat.OFF -> "repeatOff"
                    NativeMusicRepeat.ONE -> "repeatOne"
                    NativeMusicRepeat.ALL -> "repeatAll"
                }))
            }
            OutlinedButton(onClick = { NativeStreamPlaybackService.setMusicSleep(context, 15) }, enabled = !playback.preparing, modifier = Modifier.fillMaxWidth()) { Text(t("sleep15")) }
            OutlinedButton(onClick = { NativeStreamPlaybackService.setMusicSleep(context, 30) }, enabled = !playback.preparing, modifier = Modifier.fillMaxWidth()) { Text(t("sleep30")) }
            val deadline by NativeStreamPlaybackService.musicSleepDeadline.collectAsState()
            if (deadline > 0L) {
                var remaining by remember(deadline) { mutableStateOf((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)) }
                LaunchedEffect(deadline) {
                    while (remaining > 0L) {
                        delay(1000)
                        remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    }
                }
                Text(t("sleepRemaining") + ": " + time(remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
                OutlinedButton(onClick = { NativeStreamPlaybackService.setMusicSleep(context, 0) }, modifier = Modifier.fillMaxWidth()) { Text(t("sleepCancel")) }
            }
            if (playback.duration > 0) {
                val position = seeking ?: playback.position.toFloat()
                Text(time(position.toInt()) + " / " + time(playback.duration))
                Slider(value = position.coerceIn(0f, playback.duration.toFloat()),
                    onValueChange = { seeking = it },
                    onValueChangeFinished = {
                        seeking?.let { NativeStreamPlaybackService.seek(context, it.toInt()) }
                        seeking = null
                    }, valueRange = 0f..playback.duration.toFloat(),
                    modifier = Modifier.semantics {
                        contentDescription = t("position")
                        stateDescription = time(position.toInt()) + " / " + time(playback.duration)
                    })
            }
            OutlinedButton(onClick = { showEq = true }, modifier = Modifier.fillMaxWidth()) { Text(t("eq")) }
        }
        OutlinedButton(onClick = { NativeStreamPlaybackService.stop(context) }, modifier = Modifier.fillMaxWidth()) { Text(t("stop")) }
    }
}

@Composable
internal fun NativeMusicEqDialog(language: String, playback: NativeStreamState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    fun t(key: String) = NativeMusicText.get(language, key)
    val choices = buildList {
        add("general" to NativeMusicEqualizer.key("general"))
        if (playback.musicId.isNotBlank()) add("song" to NativeMusicEqualizer.key("track", playback.musicId))
        if (playback.musicAlbum.isNotBlank()) add("album" to NativeMusicEqualizer.key("album", playback.musicArtist + "\u0000" + playback.musicAlbum))
        if (playback.playlistId.isNotBlank()) add("lists" to NativeMusicEqualizer.key("playlist", playback.playlistId))
    }
    var profile by remember(playback.musicId, playback.playlistId) { mutableStateOf(choices.first().second) }
    var values by remember(profile) { mutableStateOf(NativeMusicEqualizer.read(context, profile) ?: NativeMusicEqualizer.flat) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t("eq")) }, text = {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
            if (!playback.eqAvailable && !playback.preparing && playback.musicId.isNotBlank()) Text(t("eqUnavailable"))
            ReaderCompactChoice(t("profile"),choices.map { t(it.first) },
                choices.indexOfFirst { it.second == profile }.coerceAtLeast(0)) { index ->
                choices.getOrNull(index)?.let { profile = it.second }
            }
            val presetIndex = NativeMusicPresets.matchingIndex(values)
            val presetLabels = NativeMusicPresets.labels(language)
            ReaderCompactChoice(NativeMusicPresets.label(language),
                if (presetIndex == NativeMusicPresets.presets.size) presetLabels else presetLabels.dropLast(1),
                presetIndex) { index ->
                NativeMusicPresets.presets.getOrNull(index)?.let { values = it.gains }
            }
            listOf("bass", "low", "mid", "high", "air").forEachIndexed { index, label ->
                val value = values[index]
                Text(t(label) + ": " + value + " dB")
                Slider(value = value.toFloat(), onValueChange = { gain ->
                    values = values.toMutableList().apply { set(index, kotlin.math.round(gain).toInt()) }
                }, valueRange = -10f..10f, steps = 19, modifier = Modifier.semantics {
                    contentDescription = t(label)
                    stateDescription = "$value dB"
                })
            }
            TextButton(onClick = { values = NativeMusicEqualizer.flat }) { Text(t("flat")) }
            if (profile != choices.first().second) TextButton(onClick = {
                NativeMusicEqualizer.remove(context, profile)
                NativeStreamPlaybackService.refreshEqualizer(context)
                onDismiss()
            }) { Text(t("inherit")) }
        }
    }, confirmButton = { TextButton(onClick = {
        NativeMusicEqualizer.write(context, profile, values)
        NativeStreamPlaybackService.refreshEqualizer(context)
        onDismiss()
    }) { Text(t("save")) } }, dismissButton = { TextButton(onClick = onDismiss) { Text(t("cancel")) } })
}

/** Position within the current queue, not a count of songs actually heard. */
internal fun nativeMusicQueueProgress(language: String, index: Int, total: Int): String {
    require(index in 1..total)
    val remaining = total - index
    return when(language) {
        "en" -> "Song $index of $total. $remaining remaining after this song."
        "fr" -> "Morceau $index sur $total. $remaining après ce morceau."
        "de" -> "Titel $index von $total. $remaining weitere Titel danach."
        "it" -> "Brano $index di $total. $remaining dopo questo brano."
        "pt" -> "Faixa $index de $total. Restam $remaining depois desta faixa."
        else -> "Canción $index de $total. Quedan $remaining después de esta canción."
    }
}
