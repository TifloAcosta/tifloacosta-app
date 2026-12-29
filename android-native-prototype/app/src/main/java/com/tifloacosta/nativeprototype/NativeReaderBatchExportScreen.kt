package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/** Prepare every document privately before showing the system save dialog.
 * A failure in a source can never publish a partially converted archive. */
@Composable
internal fun NativeReaderBatchExportScreen(
    store: NativeReaderStore, ids: List<String>, language: String, onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var formatIndex by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var stagedName by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }

    fun stagedFile(): File? = stagedName.takeIf { it.matches(Regex("reader-batch-[0-9a-f-]{36}\\.zip")) }
        ?.let { File(context.cacheDir, it) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val file = stagedFile()
        if (uri == null) {
            file?.delete()
            stagedName = ""
            busy = false
            status = ""
        } else {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        require(file != null && file.isFile && file.length() > 0L)
                        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                            file.inputStream().use { input -> input.copyTo(out) }
                        } ?: throw IOException("Output unavailable")
                    }
                    status = readerBatchExportText(language, 4)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    status = readerBatchExportText(language, 5)
                } finally {
                    file?.delete()
                    stagedName = ""
                    busy = false
                }
            }
        }
    }

    val blocked = busy || stagedName.isNotEmpty()
    BackHandler { if (!blocked) onBack() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(onClick = onBack, enabled = !blocked) { Text(NativeUiText.get(language, "back")) }
        Text(readerBatchExportText(language, 0), style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        Text(NativeReaderLibraryStrings.get(language, "selectedCount") + ": " + ids.size)
        Text(readerBatchExportText(language, 1))
        val formats = NativeReaderBatchDocumentExport.Format.entries
        ReaderCompactChoice(readerBatchExportText(language, 2), formats.map {
            when (it) {
                NativeReaderBatchDocumentExport.Format.DAISY2, NativeReaderBatchDocumentExport.Format.DAISY3 ->
                    it.label + " (" + readerBatchExportText(language, 8) + ")"
                NativeReaderBatchDocumentExport.Format.PDF -> it.label + " (" + readerBatchExportText(language, 9) + ")"
                else -> it.label
            }
        }, formatIndex.coerceIn(formats.indices),
            enabled = !blocked) { formatIndex = it }
        if (!busy && stagedName.isNotEmpty()) {
            TextButton(onClick = {
                stagedFile()?.delete()
                stagedName = ""
                status = ""
            }) { Text(NativeReaderToolsStrings.get(language, "cancel")) }
        }
        Button(enabled = !blocked && ids.size in 1..NativeReaderBatchDocumentExport.MAX_DOCUMENTS,
            modifier = Modifier.fillMaxWidth(), onClick = {
                busy = true
                status = readerBatchExportText(language, 3)
                val format = formats[formatIndex.coerceIn(formats.indices)]
                scope.launch {
                    var staging: File? = null
                    try {
                        withContext(Dispatchers.IO) {
                            val books = store.list().associateBy { it.id }
                            val sources = ids.map { id ->
                                val book = books[id] ?: throw IOException("Document unavailable")
                                require(book.length > 0)
                                NativeReaderBatchDocumentExport.Source(id, book.title, book.format) { store.read(book) }
                            }
                            // Remove only aged temporary archives created by this feature.
                            val now = System.currentTimeMillis()
                            context.cacheDir.listFiles()?.filter {
                                it.name.matches(Regex("reader-batch-[0-9a-f-]{36}\\.zip")) &&
                                    now - it.lastModified() > 86400000L
                            }?.forEach { it.delete() }
                            val tmp = File(context.cacheDir, "reader-batch-" + UUID.randomUUID() + ".zip")
                            require(tmp.createNewFile())
                            staging = tmp
                            tmp.outputStream().use {
                                NativeReaderBatchDocumentExport.write(it, sources, format, language) { title, text, sourceFormat ->
                                    NativeReaderTaggedPdf.render(context, title, text, sourceFormat)
                                }
                            }
                            require(tmp.length() > 0L)
                        }
                        stagedName = requireNotNull(staging).name
                        save.launch("TifloLector-${format.archiveTag}.zip")
                    } catch (e: CancellationException) {
                        staging?.delete()
                        stagedName = ""
                        throw e
                    } catch (e: NativeReaderTaggedPdf.UnsupportedText) {
                        staging?.delete()
                        stagedName = ""
                        status = readerBatchExportText(language, 10)
                    } catch (e: Exception) {
                        staging?.delete()
                        stagedName = ""
                        status = readerBatchExportText(language, 5)
                    } finally {
                        busy = false
                    }
                }
            }) { Text(readerBatchExportText(language, 6)) }
        if (status.isNotBlank()) Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

internal fun readerBatchExportText(language: String, key: Int): String {
    val i = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Convertir documentos seleccionados","Convert selected documents","Convertir les documents sélectionnés","Ausgewählte Dokumente konvertieren","Converti documenti selezionati","Converter documentos selecionados"),
        listOf("Se guardará un ZIP con un archivo por documento. Esta conversión conserva el texto extraído, no las ilustraciones ni el diseño original.","A ZIP will contain one file per document. This conversion preserves extracted text, not illustrations or original layout.","Un ZIP contiendra un fichier par document. La conversion conserve le texte extrait, sans les illustrations ni la mise en page originale.","Ein ZIP enthält eine Datei pro Dokument. Der extrahierte Text bleibt erhalten, nicht Illustrationen oder ursprüngliches Layout.","Uno ZIP conterrà un file per documento. La conversione conserva il testo estratto, non le illustrazioni o il layout originale.","Será guardado um ZIP com um ficheiro por documento. A conversão conserva o texto extraído, não as ilustrações nem a apresentação original."),
        listOf("Formato de salida","Output format","Format de sortie","Ausgabeformat","Formato di uscita","Formato de saída"),
        listOf("Preparando los documentos…","Preparing documents…","Préparation des documents…","Dokumente werden vorbereitet…","Preparazione documenti…","A preparar os documentos…"),
        listOf("Archivo ZIP guardado correctamente.","ZIP saved successfully.","ZIP enregistré.","ZIP erfolgreich gespeichert.","ZIP salvato correttamente.","ZIP guardado com sucesso."),
        listOf("No se pudo completar la conversión o el guardado. Comprueba los documentos, el espacio y el destino. Los originales se conservan.","Conversion or saving failed. Check the documents, storage and destination. Originals are preserved.","Échec de la conversion ou de l’enregistrement. Vérifiez les documents, l’espace et la destination. Les originaux sont conservés.","Konvertierung oder Speicherung fehlgeschlagen. Prüfe Dokumente, Speicher und Ziel. Originale bleiben erhalten.","Conversione o salvataggio non riusciti. Controlla documenti, spazio e destinazione. Gli originali sono conservati.","Falha na conversão ou gravação. Verifique documentos, espaço e destino. Os originais são preservados."),
        listOf("Convertir y guardar ZIP","Convert and save ZIP","Convertir et enregistrer le ZIP","Konvertieren und ZIP speichern","Converti e salva ZIP","Converter e guardar ZIP"),
        listOf("Selecciona como máximo 200 documentos con texto.","Select no more than 200 documents with text.","Sélectionnez au maximum 200 documents contenant du texte.","Wähle höchstens 200 Dokumente mit Text.","Seleziona al massimo 200 documenti con testo.","Selecione no máximo 200 documentos com texto."),
        listOf("solo texto", "text only", "texte seul", "nur Text", "solo testo", "apenas texto"),
        listOf("texto etiquetado", "tagged text", "texte balisé", "getaggter Text", "testo con tag", "texto etiquetado"),
        listOf("El PDF no admite algunos caracteres o la escritura bidireccional de este documento. Prueba otro formato. Los originales se conservan.",
            "PDF cannot render some characters or bidirectional writing in this document. Try another format. Originals are preserved.",
            "Le PDF ne peut pas afficher certains caractères ou l’écriture bidirectionnelle de ce document. Essayez un autre format. Les originaux sont conservés.",
            "PDF unterstützt einige Zeichen oder die bidirektionale Schrift dieses Dokuments nicht. Versuche ein anderes Format. Originale bleiben erhalten.",
            "Il PDF non supporta alcuni caratteri o la scrittura bidirezionale di questo documento. Prova un altro formato. Gli originali sono conservati.",
            "O PDF não suporta alguns caracteres ou a escrita bidirecional deste documento. Experimente outro formato. Os originais são preservados.")
    )[key][i]
}
