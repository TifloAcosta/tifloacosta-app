package com.tifloacosta.nativeprototype

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
    var seeking by remember(playback.musicId) { mutableStateOf<Float?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(playback.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text("${playback.queueIndex} / ${playback.queueSize}")
        if (playback.failed) Text(t("error"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        else if (playback.preparing) Text(t("loading"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Button(onClick = { NativeStreamPlaybackService.toggle(context) }, modifier = Modifier.fillMaxWidth()) {
            Text(t(if (playback.playing || playback.preparing) "pause" else "play"))
        }
        OutlinedButton(onClick = { NativeStreamPlaybackService.previous(context) }, enabled = !playback.preparing && (playback.queueIndex > 1 || playback.repeat == NativeMusicRepeat.ALL), modifier = Modifier.fillMaxWidth()) { Text(t("previous")) }
        OutlinedButton(onClick = { NativeStreamPlaybackService.next(context) }, enabled = !playback.preparing && (playback.queueIndex < playback.queueSize || playback.repeat == NativeMusicRepeat.ALL), modifier = Modifier.fillMaxWidth()) { Text(t("next")) }
        OutlinedButton(onClick = { NativeStreamPlaybackService.shuffle(context) }, enabled = !playback.preparing, modifier = Modifier.fillMaxWidth().semantics { selected = playback.shuffle }) { Text(t("shuffle")) }
        OutlinedButton(onClick = { NativeStreamPlaybackService.repeat(context) }, enabled = !playback.preparing, modifier = Modifier.fillMaxWidth()) {
            Text(t(when(playback.repeat) {
                NativeMusicRepeat.OFF -> "repeatOff"
                NativeMusicRepeat.ONE -> "repeatOne"
                NativeMusicRepeat.ALL -> "repeatAll"
            }))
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
        OutlinedButton(onClick = { NativeStreamPlaybackService.stop(context) }, modifier = Modifier.fillMaxWidth()) { Text(t("stop")) }
    }
}
