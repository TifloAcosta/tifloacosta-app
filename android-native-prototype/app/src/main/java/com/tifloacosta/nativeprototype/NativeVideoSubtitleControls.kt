package com.tifloacosta.nativeprototype

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive

private fun captionLabel(language: String, key: Int): String {
    val index = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Abrir archivo de subtítulos","Open subtitle file","Ouvrir un fichier de sous-titres","Untertiteldatei öffnen","Apri file sottotitoli","Abrir ficheiro de legendas"),
        listOf("Leer subtítulos con TalkBack","Read subtitles with TalkBack","Lire les sous-titres avec TalkBack","Untertitel mit TalkBack lesen","Leggi sottotitoli con TalkBack","Ler legendas com TalkBack"),
        listOf("No se pudo leer el archivo de subtítulos.","Could not read the subtitle file.","Impossible de lire le fichier de sous-titres.","Die Untertiteldatei konnte nicht gelesen werden.","Impossibile leggere il file dei sottotitoli.","Não foi possível ler o ficheiro de legendas."),
        listOf("Subtítulos cargados.","Subtitles loaded.","Sous-titres chargés.","Untertitel geladen.","Sottotitoli caricati.","Legendas carregadas."),
        listOf("Quitar subtítulos","Remove subtitles","Retirer les sous-titres","Untertitel entfernen","Rimuovi sottotitoli","Remover legendas"),
        listOf("Leyendo archivo de subtítulos.","Reading subtitle file.","Lecture du fichier de sous-titres.","Untertiteldatei wird gelesen.","Lettura del file dei sottotitoli.","A ler ficheiro de legendas.")
    )[key][index]
}

/** Keep sidecar text local to the current video and do not speak while paused.
 * Live region is opt-in and does not change the player's focus or audio volume. */
@Composable
internal fun NativeVideoSubtitleControls(mediaKey: String, positionMs: Long,
                                         playing: Boolean, language: String, stream: NativeStreamState? = null) {
    key(mediaKey) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var timeline by remember { mutableStateOf<NativeVideoSubtitles.Timeline?>(null) }
        var announces by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("") }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && !busy) {
                busy = true
                status = captionLabel(language,5)
                scope.launch {
                    try {
                        val parsed = withContext(Dispatchers.IO) {
                            val data = context.contentResolver.openInputStream(uri)?.use { input ->
                                val out = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(8192)
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    if (n == 0) continue
                                    require(out.size()+n <= NativeVideoSubtitles.MAX_BYTES)
                                    out.write(buffer,0,n)
                                }
                                out.toByteArray()
                            } ?: error("No subtitle data")
                            val text = Charsets.UTF_8.newDecoder()
                                .decode(java.nio.ByteBuffer.wrap(data)).toString()
                            NativeVideoSubtitles.parse(text).also { require(it.isNotEmpty()) }
                        }
                        timeline = NativeVideoSubtitles.Timeline(parsed)
                        status = captionLabel(language,3)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        status = captionLabel(language,2)
                    } finally { busy = false }
                }
            }
        }
        val embedded = stream != null && stream.trackIndex >= 0
        val active = if (embedded) stream?.cueText.orEmpty() else timeline?.at(positionMs).orEmpty()
        Column {
            if (stream != null && !busy && stream.videoTracks.isNotEmpty()) {
                val column = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
                val noEmbedded = listOf("Sin pista integrada","No embedded track","Sans piste intégrée","Keine eingebettete Spur","Nessuna traccia integrata","Sem faixa integrada")[column]
                val trackIds = listOf(-1) + stream.videoTracks.map { it.index }
                val trackLabels = listOf(noEmbedded) + stream.videoTracks.map { track ->
                    videoLabel(language,1) + " " + (track.index + 1) + " " + track.language
                }
                ReaderCompactChoice(
                    label = videoLabel(language,1),
                    choices = trackLabels,
                    selected = trackIds.indexOf(stream.trackIndex).coerceAtLeast(0)
                ) { index ->
                    val target = trackIds.getOrNull(index)
                    if (target != null && target != stream.trackIndex) {
                        if (NativeStreamPlaybackService.selectVideoTrack(mediaKey,target)) {
                            if (target >= 0) {
                                timeline = null
                                status = captionLabel(language,3)
                            } else {
                                status = ""
                                announces = false
                            }
                        } else status = videoLabel(language,4)
                    }
                }
            }
            TextButton(enabled = !busy && !embedded,onClick = { launcher.launch(arrayOf("text/*","application/octet-stream","application/x-subrip","application/vtt")) }) {
                Text(captionLabel(language,0))
            }
            if (timeline != null || embedded) {
                TextButton(onClick = { announces = !announces }) {
                    Text(captionLabel(language,1) + ": " + if (announces) {
                        listOf("Activado","On","Activé","Ein","Attivo","Ativado")[listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)]
                    } else {
                        listOf("Desactivado","Off","Désactivé","Aus","Disattivato","Desativado")[listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)]
                    })
                }
                if (active.isNotEmpty()) Text(active,modifier=Modifier.semantics {
                    if (announces && playing) liveRegion = LiveRegionMode.Polite
                })
                if (!embedded) TextButton(enabled = !busy,onClick = { timeline = null; status = ""; announces = false }) {
                    Text(captionLabel(language,4))
                }
            }
            if (status.isNotEmpty()) Text(status,modifier=Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}
