package com.tifloacosta.nativeprototype

import java.text.Normalizer
import java.util.Locale
import java.util.UUID

internal enum class NativeMusicSmartRule { TITLE, ARTIST, PLAY_COUNT }
internal data class NativeMusicSmartFolder(val id: String, val name: String, val rule: NativeMusicSmartRule, val value: String) {
    val key: String get() = "custom:$id"
}

internal object NativeMusicSmartFolders {
    const val LIMIT = 200
    fun valid(name: String, rule: NativeMusicSmartRule, value: String): Boolean {
        val n = name.trim()
        val v = value.trim()
        return n.length in 1..120 && v.length in 1..200 &&
            (rule != NativeMusicSmartRule.PLAY_COUNT || (v.all { it in '0'..'9' } && v.toLongOrNull() != null))
    }

    fun create(name: String, rule: NativeMusicSmartRule, value: String) =
        NativeMusicSmartFolder(UUID.randomUUID().toString(), name.trim(), rule, value.trim()).also {
            require(valid(it.name, it.rule, it.value))
        }

    private fun folded(value: String) = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

    fun matching(folder: NativeMusicSmartFolder, tracks: List<NativeMusicTrack>, counts: Map<String, Long>): List<NativeMusicTrack> {
        if (!valid(folder.name, folder.rule, folder.value)) return emptyList()
        val value = folder.value.trim()
        val query = folded(value)
        val count = value.toLongOrNull() ?: 0L
        return tracks.filter { track ->
            when (folder.rule) {
                NativeMusicSmartRule.TITLE -> folded(track.title).contains(query)
                NativeMusicSmartRule.ARTIST -> folded(track.artist).contains(query)
                NativeMusicSmartRule.PLAY_COUNT -> (counts[track.id] ?: 0L).coerceAtLeast(0L) >= count
            }
        }
    }

    fun text(language: String, key: String): String {
        val column = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
        return when(key) {
            "create" -> listOf("Crear carpeta inteligente","Create smart folder","Créer un dossier intelligent","Intelligenten Ordner erstellen","Crea cartella smart","Criar pasta inteligente")
            "name" -> listOf("Nombre de la carpeta","Folder name","Nom du dossier","Ordnername","Nome cartella","Nome da pasta")
            "rule" -> listOf("Criterio","Rule","Critère","Kriterium","Criterio","Critério")
            "value" -> listOf("Valor del criterio","Rule value","Valeur du critère","Kriteriumswert","Valore del criterio","Valor do critério")
            "TITLE" -> listOf("Título contiene","Title contains","Le titre contient","Titel enthält","Titolo contiene","Título contém")
            "ARTIST" -> listOf("Artista contiene","Artist contains","L’artiste contient","Interpret enthält","Artista contiene","Artista contém")
            "PLAY_COUNT" -> listOf("Reproducciones como mínimo","Minimum plays","Nombre minimal de lectures","Mindestanzahl Wiedergaben","Riproduzioni minime","Número mínimo de reproduções")
            "remove" -> listOf("Eliminar carpeta inteligente","Delete smart folder","Supprimer le dossier intelligent","Intelligenten Ordner löschen","Elimina cartella smart","Eliminar pasta inteligente")
            "keep" -> listOf("No se eliminará ninguna canción.","No songs will be deleted.","Aucun morceau ne sera supprimé.","Keine Titel werden gelöscht.","Nessun brano verrà eliminato.","Nenhuma faixa será eliminada.")
            else -> error("unknown smart folder text")
        }[column]
    }
}
