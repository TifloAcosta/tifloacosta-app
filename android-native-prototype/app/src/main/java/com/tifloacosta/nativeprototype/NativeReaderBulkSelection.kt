package com.tifloacosta.nativeprototype

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.IOException
import java.util.Locale

internal object NativeReaderBulkSelection {
    fun visible(books: List<ReaderBook>, selected: Set<String>): List<ReaderBook> =
        books.filter { it.id in selected }.distinctBy { it.id }

    /** Reject a stale selection before any change, and preserve the rest of the index. */
    fun transform(books: List<ReaderBook>, ids: Set<String>,
        change: (ReaderBook) -> ReaderBook): List<ReaderBook> {
        require(ids.isNotEmpty())
        if (!books.map { it.id }.containsAll(ids)) throw IOException("Algún documento seleccionado ya no existe.")
        return books.map {
            if (it.id !in ids) it else change(it).also { next ->
                require(next.id == it.id) { "No se puede modificar el identificador del libro." }
            }
        }
    }
}

internal object NativeReaderBulkShare {
    data class Prepared(val uris: List<Uri>, val mime: String, val fallbackCount: Int)

    /** Use the current private originals directly, without copying files or granting write access. */
    fun prepare(context: Context, store: NativeReaderStore, ids: Set<String>): Prepared {
        require(ids.isNotEmpty() && ids.size <= 200)
        val books = NativeReaderBulkSelection.visible(store.list(), ids)
        if (books.size != ids.size) throw IOException("Algún documento seleccionado ya no existe.")
        var fallbackCount = 0
        val types = mutableSetOf<String>()
        val uris = books.map { book ->
            val file = store.originalFile(book) ?: run {
                if (book.length <= 0) throw IOException("No se conserva un archivo compartible: " + book.title)
                fallbackCount++
                store.textFile(book)
            }
            if (!file.isFile || file.length() <= 0) throw IOException("No se conserva un archivo compartible: " + book.title)
            val extension = file.extension.lowercase(Locale.ROOT)
            val safeTitle = book.title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
                .trim().take(120).ifBlank { "document" }
            types += MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
            FileProvider.getUriForFile(context, context.packageName + ".readerprovider", file,
                if (safeTitle.endsWith(".$extension", true)) safeTitle else "$safeTitle.$extension")
        }
        val mime = types.singleOrNull() ?: types.map { it.substringBefore('/') }.distinct()
            .singleOrNull()?.let { "$it/*" } ?: "*/*"
        return Prepared(uris, mime, fallbackCount)
    }

    /** The chooser is opened only on explicit action; no recipient is selected automatically. */
    fun present(context: Context, prepared: Prepared, title: String) {
        val uris = ArrayList(prepared.uris)
        val intent = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = prepared.mime
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.first())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            clipData = ClipData.newUri(context.contentResolver, title, uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }
}

internal fun readerBulkText(language: String, key: Int): String {
    val index = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Compartir seleccionados","Share selected","Partager la sélection","Auswahl teilen","Condividi selezionati","Partilhar selecionados"),
        listOf("Mover seleccionados a carpeta","Move selected to folder","Déplacer la sélection vers un dossier","Auswahl in Ordner verschieben","Sposta selezionati nella cartella","Mover selecionados para pasta"),
        listOf("Añadir seleccionados a favoritos","Add selected to favorites","Ajouter la sélection aux favoris","Auswahl zu Favoriten hinzufügen","Aggiungi selezionati ai preferiti","Adicionar selecionados aos favoritos"),
        listOf("Quitar seleccionados de favoritos","Remove selected from favorites","Retirer la sélection des favoris","Auswahl aus Favoriten entfernen","Rimuovi selezionati dai preferiti","Remover selecionados dos favoritos"),
        listOf("Eliminar seleccionados","Delete selected","Supprimer la sélection","Auswahl löschen","Elimina selezionati","Eliminar selecionados"),
        listOf("Sin carpeta","No folder","Sans dossier","Ohne Ordner","Senza cartella","Sem pasta"),
        listOf("Crear carpeta nueva y mover","Create new folder and move","Créer un dossier et déplacer","Neuen Ordner erstellen und verschieben","Crea nuova cartella e sposta","Criar pasta nova e mover"),
        listOf("Documentos actualizados","Documents updated","Documents mis à jour","Dokumente aktualisiert","Documenti aggiornati","Documentos atualizados"),
        listOf("Preparando documentos…","Preparing documents…","Préparation des documents…","Dokumente werden vorbereitet…","Preparazione documenti…","A preparar documentos…"),
        listOf("No se conservan algunos originales. Se compartirán en su lugar los textos recuperados de esos documentos. ¿Continuar?","Some originals are unavailable. Their extracted text will be shared instead. Continue?","Certains originaux sont indisponibles. Le texte extrait sera partagé à leur place. Continuer ?","Einige Originale fehlen. Stattdessen wird der extrahierte Text geteilt. Fortfahren?","Alcuni originali non sono disponibili. Verrà condiviso il testo estratto. Continuare?","Alguns originais não estão disponíveis. Será partilhado o texto extraído. Continuar?"),
        listOf("Compartir","Share","Partager","Teilen","Condividi","Partilhar"),
        listOf("No se pudo completar la operación","Could not complete the operation","Impossible de terminer l’opération","Vorgang konnte nicht abgeschlossen werden","Impossibile completare l’operazione","Não foi possível concluir a operação"),
        listOf("No se pueden compartir más de 200 documentos a la vez. Reduce la selección.","Select no more than 200 documents to share at once.","Sélectionnez au maximum 200 documents à partager.","Wähle höchstens 200 Dokumente zum Teilen aus.","Seleziona al massimo 200 documenti da condividere.","Selecione no máximo 200 documentos para partilhar."),
        listOf("Documentos eliminados","Documents deleted","Documents supprimés","Dokumente gelöscht","Documenti eliminati","Documentos eliminados")
    )[key][index]
}
