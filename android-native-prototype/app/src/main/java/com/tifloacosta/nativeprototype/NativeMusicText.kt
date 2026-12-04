package com.tifloacosta.nativeprototype

internal object NativeMusicText {
    private val languages = listOf("es", "en", "fr", "de", "it", "pt")
    private val rows = mapOf(
        "title" to listOf("Mi música", "My music", "Ma musique", "Meine Musik", "La mia musica", "A minha música"),
        "files" to listOf("Importar canciones", "Import songs", "Importer des titres", "Titel importieren", "Importa brani", "Importar músicas"),
        "folder" to listOf("Importar carpeta", "Import folder", "Importer un dossier", "Ordner importieren", "Importa cartella", "Importar pasta"),
        "all" to listOf("Todas las canciones", "All songs", "Tous les titres", "Alle Titel", "Tutti i brani", "Todas as músicas"),
        "favorites" to listOf("Favoritos", "Favorites", "Favoris", "Favoriten", "Preferiti", "Favoritos"),
        "albums" to listOf("Álbumes", "Albums", "Albums", "Alben", "Album", "Álbuns"),
        "artists" to listOf("Intérpretes", "Artists", "Artistes", "Interpreten", "Artisti", "Artistas"),
        "recent" to listOf("Historial", "History", "Historique", "Verlauf", "Cronologia", "Histórico"),
        "search" to listOf("Buscar canciones", "Search songs", "Rechercher des titres", "Titel suchen", "Cerca brani", "Pesquisar músicas"),
        "cancel" to listOf("Cancelar", "Cancel", "Annuler", "Abbrechen", "Annulla", "Cancelar"),
        "loading" to listOf("Procesando", "Processing", "Traitement", "Verarbeitung", "Elaborazione", "A processar"),
        "error" to listOf("No se pudo completar la operación", "Operation failed", "Échec de l’opération", "Vorgang fehlgeschlagen", "Operazione non riuscita", "Não foi possível concluir"),
        "imported" to listOf("Importadas", "Imported", "Importés", "Importiert", "Importati", "Importadas"),
        "existing" to listOf("Existentes", "Existing", "Existants", "Vorhanden", "Esistenti", "Existentes"),
        "failed" to listOf("Errores", "Errors", "Erreurs", "Fehler", "Errori", "Erros"),
        "unknown" to listOf("Sin clasificar", "Unclassified", "Non classé", "Nicht zugeordnet", "Non classificato", "Sem classificação"),
        "empty" to listOf("No hay canciones", "No songs", "Aucun titre", "Keine Titel", "Nessun brano", "Sem músicas"),
        "edit" to listOf("Editar datos", "Edit details", "Modifier les données", "Daten bearbeiten", "Modifica dati", "Editar dados"),
        "song" to listOf("Título", "Title", "Titre", "Titel", "Titolo", "Título"),
        "artist" to listOf("Intérprete", "Artist", "Artiste", "Interpret", "Artista", "Artista"),
        "album" to listOf("Álbum", "Album", "Album", "Album", "Album", "Álbum"),
        "save" to listOf("Guardar", "Save", "Enregistrer", "Speichern", "Salva", "Guardar"),
        "addFavorite" to listOf("Añadir a favoritos", "Add to favorites", "Ajouter aux favoris", "Zu Favoriten hinzufügen", "Aggiungi ai preferiti", "Adicionar aos favoritos"),
        "removeFavorite" to listOf("Quitar de favoritos", "Remove from favorites", "Retirer des favoris", "Aus Favoriten entfernen", "Rimuovi dai preferiti", "Remover dos favoritos"),
        "remove" to listOf("Quitar de la biblioteca", "Remove from library", "Retirer de la bibliothèque", "Aus Bibliothek entfernen", "Rimuovi dalla libreria", "Remover da biblioteca"),
        "confirm" to listOf("El archivo original se conservará.", "The original file will be kept.", "Le fichier original sera conservé.", "Die Originaldatei bleibt erhalten.", "Il file originale sarà conservato.", "O ficheiro original será mantido."),
        "duplicates" to listOf("Posibles duplicados", "Possible duplicates", "Doublons possibles", "Mögliche Duplikate", "Possibili duplicati", "Possíveis duplicados"),
        "lists" to listOf("Listas de reproducción", "Playlists", "Listes de lecture", "Wiedergabelisten", "Playlist", "Listas de reprodução"),
        "newList" to listOf("Crear lista", "Create playlist", "Créer une liste", "Liste erstellen", "Crea playlist", "Criar lista"),
        "listName" to listOf("Nombre de la lista", "Playlist name", "Nom de la liste", "Listenname", "Nome playlist", "Nome da lista"),
        "addList" to listOf("Añadir a lista", "Add to playlist", "Ajouter à une liste", "Zur Liste hinzufügen", "Aggiungi alla playlist", "Adicionar à lista"),
        "removeList" to listOf("Eliminar lista", "Delete playlist", "Supprimer la liste", "Liste löschen", "Elimina playlist", "Eliminar lista"),
        "removeFromList" to listOf("Quitar de la lista", "Remove from playlist", "Retirer de la liste", "Aus Liste entfernen", "Rimuovi dalla playlist", "Remover da lista"),
        "up" to listOf("Subir posición", "Move up", "Déplacer vers le haut", "Nach oben", "Sposta su", "Mover para cima"),
        "down" to listOf("Bajar posición", "Move down", "Déplacer vers le bas", "Nach unten", "Sposta giù", "Mover para baixo"),
        "back" to listOf("Atrás", "Back", "Retour", "Zurück", "Indietro", "Voltar")
    )
    fun get(language: String, key: String): String = rows.getValue(key)[languages.indexOf(language).takeIf { it >= 0 } ?: 0]
}
