package com.tifloacosta.nativeprototype

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object NativeInboxText {
    private val rows = mapOf(
        "title" to listOf("Elementos compartidos", "Shared items", "Éléments partagés", "Geteilte Elemente", "Elementi condivisi", "Itens partilhados"),
        "empty" to listOf("No hay elementos pendientes.", "No pending items.", "Aucun élément en attente.", "Keine ausstehenden Elemente.", "Nessun elemento in attesa.", "Sem itens pendentes."),
        "capture" to listOf("Guardando elementos recibidos…", "Saving received items…", "Enregistrement des éléments reçus…", "Empfangene Elemente werden gespeichert…", "Salvataggio degli elementi ricevuti…", "A guardar itens recebidos…"),
        "captureFailed" to listOf("No se pudieron guardar algunos elementos. Vuelve a compartirlos:", "Some items could not be saved. Share them again:", "Certains éléments n’ont pas pu être enregistrés. Partagez-les à nouveau :", "Einige Elemente konnten nicht gespeichert werden. Erneut teilen:", "Alcuni elementi non sono stati salvati. Condividili di nuovo:", "Não foi possível guardar alguns itens. Partilhe-os novamente:"),
        "readFailed" to listOf("No se pudo leer la bandeja. Los archivos siguen conservados.", "Unable to read the inbox. Files have been retained.", "Impossible de lire la boîte. Les fichiers sont conservés.", "Der Eingang konnte nicht gelesen werden. Die Dateien bleiben erhalten.", "Impossibile leggere la raccolta. I file sono conservati.", "Não foi possível ler a caixa. Os ficheiros foram conservados."),
        "working" to listOf("Importando", "Importing", "Importation", "Importieren", "Importazione", "A importar"),
        "done" to listOf("Importados", "Imported", "Importés", "Importiert", "Importati", "Importados"),
        "failed" to listOf("No incorporados; siguen pendientes", "Not imported; still pending", "Non importés ; encore en attente", "Nicht importiert; weiter ausstehend", "Non importati; ancora in attesa", "Não importados; continuam pendentes"),
        "reader" to listOf("Importar en TifloLector", "Import into TifloLector", "Importer dans TifloLector", "In TifloLector importieren", "Importa in TifloLector", "Importar no TifloLector"),
        "music" to listOf("Importar en Mi música", "Import into My Music", "Importer dans Ma musique", "In Meine Musik importieren", "Importa in La mia musica", "Importar em A minha música"),
        "audioBatch" to listOf("Importar todos los audios", "Import all audio", "Importer tous les audios", "Alle Audios importieren", "Importa tutti gli audio", "Importar todos os áudios"),
        "open" to listOf("Abrir enlace", "Open link", "Ouvrir le lien", "Link öffnen", "Apri link", "Abrir ligação"),
        "download" to listOf("Ir a Descargas", "Go to Downloads", "Aller aux téléchargements", "Zu Downloads", "Vai a Download", "Ir para Transferências"),
        "search" to listOf("Buscar este texto", "Search this text", "Rechercher ce texte", "Diesen Text suchen", "Cerca questo testo", "Pesquisar este texto"),
        "share" to listOf("Compartir", "Share", "Partager", "Teilen", "Condividi", "Partilhar"),
        "delete" to listOf("Eliminar de la bandeja", "Remove from inbox", "Supprimer de la boîte", "Aus Eingang entfernen", "Rimuovi dalla raccolta", "Remover da caixa"),
        "confirm" to listOf("Se eliminará solo esta copia pendiente, no el archivo original.", "Only this pending copy will be removed, not the original.", "Seule cette copie en attente sera supprimée, pas l’original.", "Nur diese ausstehende Kopie wird entfernt, nicht das Original.", "Verrà eliminata solo questa copia in attesa, non l’originale.", "Só esta cópia pendente será eliminada, não o original."),
        "back" to listOf("Volver", "Back", "Retour", "Zurück", "Indietro", "Voltar"),
        "cancel" to listOf("Cancelar", "Cancel", "Annuler", "Abbrechen", "Annulla", "Cancelar"),
        "dismiss" to listOf("Cerrar aviso", "Dismiss notice", "Fermer l’avis", "Hinweis schließen", "Chiudi avviso", "Fechar aviso"),
        "text" to listOf("Texto recibido", "Received text", "Texte reçu", "Empfangener Text", "Testo ricevuto", "Texto recebido"),
        "link" to listOf("Enlace recibido", "Received link", "Lien reçu", "Empfangener Link", "Link ricevuto", "Ligação recebida"),
        "audio" to listOf("Audio", "Audio", "Audio", "Audio", "Audio", "Áudio"),
        "file" to listOf("Archivo", "File", "Fichier", "Datei", "File", "Ficheiro"),
        "error" to listOf("No se pudo completar la acción. El elemento sigue en la bandeja.", "Action failed. The item is still in the inbox.", "Action impossible. L’élément reste dans la boîte.", "Aktion fehlgeschlagen. Das Element bleibt im Eingang.", "Azione non riuscita. L’elemento rimane nella raccolta.", "Não foi possível concluir a ação. O item continua na caixa.")
    )
    fun get(language: String, key: String): String =
        rows.getValue(key)[listOf("es", "en", "fr", "de", "it", "pt").indexOf(language).coerceAtLeast(0)]
}

@Composable
internal fun NativeSharedInboxScreen(language: String, request: String?, onBack: () -> Unit,
    onReader: (String?) -> Unit, onMusic: () -> Unit, onDownload: (String) -> Unit, onSearch: (String) -> Unit) {
    val context = LocalContext.current
    val feedbackView = LocalView.current
    val readerPreferences = remember(context) { context.getSharedPreferences("native-reader-preferences", 0) }
    val inbox = remember(context) { NativeSharedInbox(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<NativeSharedItem>>(emptyList()) }
    var selected by remember { mutableStateOf<NativeSharedItem?>(null) }
    var confirm by remember { mutableStateOf<NativeSharedItem?>(null) }
    var audioBatch by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var readerConfirmation by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var readFailed by remember { mutableStateOf(false) }
    fun t(key: String) = NativeInboxText.get(language, key)
    suspend fun reload() {
        try {
            entries = withContext(Dispatchers.IO) { inbox.list() }
            readFailed = false
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { readFailed = true }
    }
    suspend fun importItems(batch: List<NativeSharedItem>, music: Boolean, automatic: Boolean) {
        if (batch.isEmpty()) return
        readerConfirmation = false
        busy = true
        var failed = 0
        val books = mutableListOf<String>()
        var count = 0
        try {
            for ((index, item) in batch.withIndex()) {
                status = t("working") + " ${index + 1} / ${batch.size}"
                try {
                    val bookId = withContext(Dispatchers.IO) {
                        NativeIncomingShares.operations.withLock {
                            if (music) { inbox.importMusic(item); null }
                            else inbox.importReader(item)
                        }
                    }
                    bookId?.let { books.add(it) }
                    count++
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed++ }
            }
            reload()
            readerConfirmation = !music
            status = t("done") + ": $count. " + t("failed") + ": $failed."
            if (!music) NativeReaderFeedback.confirmImport(feedbackView, readerPreferences, batch.size, count)
            if (failed == 0 && count > 0 && NativeIncomingShares.capturing == 0 &&
                (!automatic || entries.isEmpty()) && !readFailed) {
                if (music) onMusic() else onReader(books.singleOrNull())
            }
        } finally { busy = false }
    }
    LaunchedEffect(request) {
        reload()
        if (!busy && !readFailed && NativeIncomingShares.capturing == 0) {
            val ids = NativeIncomingShares.takeAutoIds()
            val batch = entries.filter { it.id in ids && it.autoReader }
            importItems(batch, music = false, automatic = true)
        }
    }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        readerConfirmation = false
        busy = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = t("error") }
            finally { busy = false; reload() }
        }
    }
    fun share(item: NativeSharedItem) {
        act {
            val send = if (item.kind == "file") {
                val uri = withContext(Dispatchers.IO) { inbox.uri(item) }
                Intent(Intent.ACTION_SEND).apply {
                    type = item.mime.ifBlank { "application/octet-stream" }
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(item.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                val value = withContext(Dispatchers.IO) { item.file.readText(Charsets.UTF_8) }
                Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, value) }
            }
            context.startActivity(Intent.createChooser(send, t("share")))
        }
    }
    BackHandler { if (!busy) onBack() }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onBack, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(t("back")) }
        Text(t("title"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        if (NativeIncomingShares.capturing > 0) Text(t("capture"), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (NativeIncomingShares.failures > 0) {
            Text(t("captureFailed") + " " + NativeIncomingShares.failures,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            TextButton(onClick = { NativeIncomingShares.clearFailures() }) { Text(t("dismiss")) }
        }
        if (status.isNotEmpty()) Text(status, modifier =
            if (readerConfirmation) NativeReaderFeedback.announcementModifier(readerPreferences)
            else Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (readFailed) Text(t("readFailed"), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        else if (entries.isEmpty() && NativeIncomingShares.capturing == 0) Text(t("empty"))
        if (entries.count { it.audio } > 1)
            Button(onClick = { audioBatch = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(t("audioBatch")) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(entries, key = { it.id }) { item ->
                val label = when {
                    item.kind == "text" -> t("text") + ": " + item.preview
                    item.kind == "link" -> t("link") + ": " + item.preview
                    item.audio -> t("audio") + ": " + item.name
                    else -> t("file") + ": " + item.name
                }
                // A single, clearly named focus target; actions live in its dialog.
                TextButton(onClick = { selected = item }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(label) }
                HorizontalDivider()
            }
        }
    }
    fun start(batch: List<NativeSharedItem>, music: Boolean) {
        if (busy) return
        selected = null; audioBatch = false; busy = true
        scope.launch { importItems(batch, music, automatic = false) }
    }
    if (audioBatch) {
        val batch = entries.filter { it.audio }
        AlertDialog(onDismissRequest = { audioBatch = false },
            title = { Text(t("audioBatch")) },
            text = { Column {
                if (batch.all { it.readable }) TextButton(onClick = { start(batch, false) }) { Text(t("reader")) }
                TextButton(onClick = { start(batch, true) }) { Text(t("music")) }
            } }, confirmButton = { TextButton(onClick = { audioBatch = false }) { Text(t("cancel")) } })
    }
    selected?.let { item ->
        var preview by remember(item.id) { mutableStateOf("") }
        LaunchedEffect(item.id) {
            if (item.kind != "file") preview = withContext(Dispatchers.IO) {
                runCatching { item.file.readText(Charsets.UTF_8) }.getOrDefault("")
            }
        }
        AlertDialog(onDismissRequest = { selected = null }, title = {
            Text(if (item.kind == "file") item.name else t(item.kind))
        }, text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            if (preview.isNotBlank()) Text(preview.take(4096) + if (preview.length > 4096) "…" else "")
            if (item.readable && item.kind != "link") TextButton(onClick = { start(listOf(item), false) }) { Text(t("reader")) }
            if (item.audio) TextButton(onClick = { start(listOf(item), true) }) { Text(t("music")) }
            if (item.kind == "link" && NativeInboxRules.isWebLink(preview)) {
                TextButton(onClick = {
                    selected = null
                    act {
                        if (NativeInboxRules.isWebLink(preview) && runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(preview))); true
                        }.getOrDefault(false))
                            withContext(Dispatchers.IO) { NativeIncomingShares.operations.withLock { inbox.remove(item) } }
                        else status = t("error")
                    }
                }) { Text(t("open")) }
                if (MediaLogic.validWebUrl(preview)) TextButton(onClick = { selected = null; onDownload(preview) }) { Text(t("download")) }
            }
            if (item.kind == "text" && preview.isNotBlank() && preview.length <= 2048)
                TextButton(onClick = { selected = null; onSearch(preview) }) { Text(t("search")) }
            TextButton(onClick = { selected = null; share(item) }) { Text(t("share")) }
            TextButton(onClick = { selected = null; confirm = item }) { Text(t("delete")) }
        } }, confirmButton = { TextButton(onClick = { selected = null }) { Text(t("cancel")) } })
    }
    confirm?.let { item ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(t("delete")) },
            text = { Text(t("confirm")) },
            confirmButton = { TextButton(onClick = {
                confirm = null
                act { withContext(Dispatchers.IO) { NativeIncomingShares.operations.withLock { inbox.remove(item) } }; status = "" }
            }) { Text(t("delete")) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(t("cancel")) } })
    }
}
