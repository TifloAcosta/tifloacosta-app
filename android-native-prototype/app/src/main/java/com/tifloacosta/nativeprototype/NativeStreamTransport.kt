package com.tifloacosta.nativeprototype

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.util.Locale

internal fun streamTime(milliseconds: Int): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}

@Composable
internal fun NativeStreamTransport() {
    val stream by NativeStreamPlaybackService.state.collectAsState()
    if (stream.url.isBlank()) return
    val context = LocalContext.current
    val language = LocalNativeUiLanguage.current
    fun label(key: String) = NativePodcastStrings.get(language, key)
    fun cinemaLabel(key: String) = NativeCinemaText.get(language, key)
    var preview by remember(stream.cinemaSession) { mutableStateOf<Float?>(null) }
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(stream.title, maxLines = 2, style = MaterialTheme.typography.titleSmall,
                modifier = if (stream.cinema) Modifier.semantics { heading() } else Modifier)
            if (stream.cinema) {
                if (stream.preparing) Text(cinemaLabel("playbackLoading"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                if (stream.failed) Text(cinemaPlaybackError(language, stream), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (stream.duration > 0) {
                val position = (preview?.toInt() ?: stream.position).coerceIn(0, stream.duration)
                val time = if (stream.cinema) cinemaLabel("playbackPosition") + ": " + streamTime(position) +
                    ". " + cinemaLabel("playbackDuration") + ": " + streamTime(stream.duration)
                    else streamTime(stream.position) + " / " + streamTime(stream.duration)
                if (stream.cinema && !stream.preparing && !stream.failed) {
                    Slider(
                        value = position.toFloat(),
                        onValueChange = { preview = it },
                        onValueChangeFinished = {
                            preview?.let { NativeStreamPlaybackService.seekCinema(context, stream.cinemaSession, it.toInt()) }
                            preview = null
                        },
                        valueRange = 0f..stream.duration.toFloat(),
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = NativeMusicText.get(language, "position")
                            stateDescription = time
                        }
                    )
                } else {
                    Text(time)
                }
            }
            val playLabel = if (stream.cinema) cinemaLabel(when {
                stream.playing || stream.preparing -> "playbackPause"
                stream.failed -> "playbackRetry"
                else -> "playbackResume"
            }) else label(if (stream.playing || stream.preparing) "pause" else "play")
            val stopLabel = if (stream.cinema) cinemaLabel("playbackStop") else NativeStreamLabels.stop(language)
            if (stream.cinema) {
                TextButton(onClick = { NativeStreamPlaybackService.toggle(context) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = playLabel }) { Text(playLabel) }
                if (stream.duration > 0 && !stream.preparing && !stream.failed) {
                    TextButton(onClick = { NativeStreamPlaybackService.jumpCinema(context, stream.cinemaSession, false) },
                        modifier = Modifier.fillMaxWidth()) { Text(cinemaLabel("rewind")) }
                    TextButton(onClick = { NativeStreamPlaybackService.jumpCinema(context, stream.cinemaSession, true) },
                        modifier = Modifier.fillMaxWidth()) { Text(cinemaLabel("forward")) }
                    TextButton(onClick = {
                        preview = null
                        NativeStreamPlaybackService.seekCinema(context, stream.cinemaSession, 0)
                    }, modifier = Modifier.fillMaxWidth()) { Text(nativeCinemaRestartLabel(language)) }
                }
                TextButton(onClick = { NativeStreamPlaybackService.stop(context) },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = stopLabel }) { Text(stopLabel) }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { NativeStreamPlaybackService.toggle(context) },
                        modifier = Modifier.semantics { contentDescription = playLabel }) { Text(playLabel) }
                    TextButton(onClick = { NativeStreamPlaybackService.stop(context) },
                        modifier = Modifier.semantics { contentDescription = stopLabel }) { Text(stopLabel) }
                }
            }
        }
    }
}

internal fun nativeCinemaRestartLabel(language: String): String = when(language) {
    "en" -> "Go to the beginning"
    "fr" -> "Revenir au début"
    "de" -> "Zum Anfang"
    "it" -> "Torna all’inizio"
    "pt" -> "Voltar ao início"
    else -> "Volver al principio"
}

internal object NativeStreamLabels {
    fun stop(language: String): String = when(language) {
        "en" -> "Stop"; "pt" -> "Parar"; "fr" -> "Arrêter"; "it" -> "Ferma"; "de" -> "Stoppen"; else -> "Detener"
    }
}
