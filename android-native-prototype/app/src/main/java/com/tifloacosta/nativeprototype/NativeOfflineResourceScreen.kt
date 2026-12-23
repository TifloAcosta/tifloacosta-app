package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

internal object OfflineResourceText {
    private val strings = mapOf(
        "read" to listOf("Leer sin conexión", "Read offline", "Ler offline", "Lire hors ligne", "Leggi offline", "Offline lesen"),
        "save" to listOf("Guardar sin conexión", "Save offline", "Guardar offline", "Enregistrer hors ligne", "Salva offline", "Offline speichern"),
        "saved" to listOf("Guardado sin conexión", "Saved offline", "Guardado offline", "Enregistré hors ligne", "Salvato offline", "Offline gespeichert"),
        "error" to listOf("No se pudo completar la operación", "Operation could not be completed", "Não foi possível concluir a operação", "Impossible de terminer l’opération", "Impossibile completare l’operazione", "Vorgang fehlgeschlagen"),
        "cancel" to listOf("Cancelar", "Cancel", "Cancelar", "Annuler", "Annulla", "Abbrechen"),
        "cancelled" to listOf("Descarga cancelada", "Download cancelled", "Transferência cancelada", "Téléchargement annulé", "Download annullato", "Download abgebrochen"),
        "refresh" to listOf("Actualizar recursos", "Refresh resources", "Atualizar recursos", "Actualiser les ressources", "Aggiorna risorse", "Ressourcen aktualisieren"),
        "onlySaved" to listOf("Solo documentos guardados", "Saved documents only", "Apenas documentos guardados", "Documents enregistrés uniquement", "Solo documenti salvati", "Nur gespeicherte Dokumente"),
        "all" to listOf("Todos los documentos", "All documents", "Todos os documentos", "Tous les documents", "Tutti i documenti", "Alle Dokumente"),
        "notSaved" to listOf("Documento no guardado", "Document not saved", "Documento não guardado", "Document non enregistré", "Documento non salvato", "Dokument nicht gespeichert"),
        "delete" to listOf("Eliminar copia sin conexión", "Remove offline copy", "Eliminar cópia offline", "Supprimer la copie hors ligne", "Elimina copia offline", "Offline-Kopie löschen"),
        "deleted" to listOf("Copia sin conexión eliminada", "Offline copy removed", "Cópia offline eliminada", "Copie hors ligne supprimée", "Copia offline eliminata", "Offline-Kopie gelöscht"),
        "share" to listOf("Compartir documento", "Share document", "Partilhar documento", "Partager le document", "Condividi documento", "Dokument teilen"),
        "sharing" to listOf("Preparando documento para compartir", "Preparing document to share", "A preparar documento para partilha", "Préparation du document à partager", "Preparazione del documento da condividere", "Dokument wird zum Teilen vorbereitet"),
        "shareError" to listOf("No se pudo compartir el documento", "Could not share the document", "Não foi possível partilhar o documento", "Impossible de partager le document", "Impossibile condividere il documento", "Dokument konnte nicht geteilt werden"),
        "batch" to listOf("Guardar selección sin conexión", "Save selection offline", "Guardar seleção offline", "Enregistrer la sélection hors ligne", "Salva selezione offline", "Auswahl offline speichern")
    )
    fun get(language: String, key: String): String =
        strings.getValue(key)[listOf("es","en","pt","fr","it","de").indexOf(language).coerceAtLeast(0)]
}

/** HTML semantics remain in WebView's accessibility tree; no JavaScript or local file access. */
@Composable
internal fun NativeOfflineResourceScreen(item: CatalogItem, html: String, language: String, onActions: (() -> Unit)? = null, onBack: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        TextButton(onClick = onBack) { Text(NativeUiText.get(language, "back")) }
        Text(item.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        if (onActions != null) TextButton(onClick = onActions) { Text(NativeResourceText.get(language, "actions")) }
        else NativeResourceShareButton(item, language)
        key(item.readerUrl, html) {
            AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), factory = {
                WebView(it).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.blockNetworkLoads = true
                    settings.domStorageEnabled = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (!request.isForMainFrame) return true
                            val uri = request.url
                            if (uri.scheme == "https" && uri.host == "tifloacosta.com" && uri.path == "/") {
                                onBack()
                            } else if (uri.scheme == "https" || uri.scheme == "http" || uri.scheme == "mailto") {
                                val original = Uri.parse(item.readerUrl)
                                if (uri.fragment != null && uri.buildUpon().fragment(null).build() ==
                                    original.buildUpon().fragment(null).build()) return false
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            }
                            return true
                        }
                    }
                    loadDataWithBaseURL(item.readerUrl, html, "text/html", "UTF-8", null)
                }
            }, onRelease = { it.stopLoading(); it.destroy() })
        }
    }
}
