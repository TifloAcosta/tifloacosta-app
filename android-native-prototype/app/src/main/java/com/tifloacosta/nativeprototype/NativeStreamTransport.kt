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
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(stream.title, maxLines = 2, style = MaterialTheme.typography.titleSmall)
            if (stream.duration > 0) {
                val time = streamTime(stream.position) + " / " + streamTime(stream.duration)
                if (stream.cinema && !stream.preparing && !stream.failed) {
                    Slider(
                        value = stream.position.coerceIn(0, stream.duration).toFloat(),
                        onValueChange = { NativeStreamPlaybackService.seek(context, it.toInt()) },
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
            val playLabel = label(if (stream.playing || stream.preparing) "pause" else "play")
            val stopLabel = if (stream.cinema) NativeMusicText.get(language, "acoustClose") else NativeStreamLabels.stop(language)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { NativeStreamPlaybackService.toggle(context) },
                    modifier = Modifier.semantics { contentDescription = playLabel }) {
                    Text(playLabel)
                }
                TextButton(onClick = { NativeStreamPlaybackService.stop(context) },
                    modifier = Modifier.semantics { contentDescription = stopLabel }) {
                    Text(stopLabel)
                }
            }
        }
    }
}

internal object NativeStreamLabels {
    fun stop(language: String): String = when(language) {
        "en" -> "Stop"; "pt" -> "Parar"; "fr" -> "Arrêter"; "it" -> "Ferma"; "de" -> "Stoppen"; else -> "Detener"
    }
}
