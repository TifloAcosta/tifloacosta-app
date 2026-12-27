package com.tifloacosta.nativeprototype

internal object NativeFavoritesText {
    private val languages=listOf("es","en","pt","fr","it","de")
    private val rows=mapOf(
        "title" to listOf("Contenidos favoritos","Favorite content","Conteúdos favoritos","Contenus favoris","Contenuti preferiti","Favorisierte Inhalte"),
        "empty" to listOf("Todavía no tienes favoritos. Desde Recursos, Actualidad o Vídeos puedes añadir contenidos con las acciones de TalkBack.","You have no favorites yet. Add content from Resources, News or Videos using TalkBack actions.","Ainda não tens favoritos. Adiciona conteúdos de Recursos, Atualidade ou Vídeos com as ações do TalkBack.","Tu n’as pas encore de favoris. Ajoute des contenus depuis Ressources, Actualités ou Vidéos avec les actions TalkBack.","Non hai ancora preferiti. Aggiungi contenuti da Risorse, Notizie o Video con le azioni TalkBack.","Du hast noch keine Favoriten. Füge Inhalte aus Ressourcen, Aktuelles oder Videos über TalkBack-Aktionen hinzu."),
        "missing" to listOf("Favoritos no disponibles en el catálogo actual. Se conservarán hasta que vuelva a estar disponible el contenido.","Favorites not available in the current catalogue. They will be retained until content becomes available again.","Favoritos indisponíveis no catálogo atual. Serão conservados até o conteúdo voltar a estar disponível.","Favoris absents du catalogue actuel. Ils seront conservés jusqu’à ce que le contenu soit à nouveau disponible.","Preferiti non disponibili nel catalogo attuale. Saranno conservati finché i contenuti non torneranno disponibili.","Favoriten fehlen im aktuellen Katalog. Sie bleiben erhalten, bis die Inhalte wieder verfügbar sind."),
        "resource" to listOf("Recurso favorito","Favorite resource","Recurso favorito","Ressource favorite","Risorsa preferita","Favorisierte Ressource"),
        "news" to listOf("Noticia favorita","Favorite news article","Notícia favorita","Article favori","Notizia preferita","Favorisierte Nachricht"),
        "video" to listOf("Vídeo favorito","Favorite video","Vídeo favorito","Vidéo favorite","Video preferito","Favorisiertes Video"),
        "open" to listOf("Abrir favorito","Open favorite","Abrir favorito","Ouvrir le favori","Apri preferito","Favorit öffnen"),
        "remove" to listOf("Quitar de favoritos","Remove from favorites","Retirar dos favoritos","Retirer des favoris","Rimuovi dai preferiti","Aus Favoriten entfernen"),
        "add" to listOf("Añadir a favoritos","Add to favorites","Adicionar aos favoritos","Ajouter aux favoris","Aggiungi ai preferiti","Zu Favoriten hinzufügen"),
        "removed" to listOf("Eliminado de Favoritos","Removed from favorites","Retirado dos favoritos","Retiré des favoris","Rimosso dai preferiti","Aus Favoriten entfernt"),
        "added" to listOf("Añadido a Favoritos","Added to favorites","Adicionado aos favoritos","Ajouté aux favoris","Aggiunto ai preferiti","Zu Favoriten hinzugefügt"),
        "youtube" to listOf("Abrir en YouTube","Open in YouTube","Abrir no YouTube","Ouvrir dans YouTube","Apri in YouTube","In YouTube öffnen"),
        "refresh" to listOf("Actualizar catálogo","Refresh catalogue","Atualizar catálogo","Actualiser le catalogue","Aggiorna catalogo","Katalog aktualisieren"),
        "actions" to listOf("Acciones","Actions","Ações","Actions","Azioni","Aktionen"),
        "error" to listOf("No se pudo completar la operación de Favoritos. No se han borrado favoritos automáticamente.","Favorites operation could not be completed. No favorites have been automatically deleted.","Não foi possível concluir a operação de favoritos. Não foram eliminados favoritos automaticamente.","Impossible de terminer l’opération de favoris. Aucun favori n’a été supprimé automatiquement.","Impossibile completare l’operazione dei preferiti. Nessun preferito è stato eliminato automaticamente.","Favoritenvorgang fehlgeschlagen. Keine Favoriten wurden automatisch gelöscht."),
        "unplayable" to listOf("No se dispone de un enlace de vídeo válido.","No valid video link is available.","Não há uma ligação de vídeo válida.","Aucun lien vidéo valide n’est disponible.","Nessun link video valido disponibile.","Kein gültiger Videolink verfügbar.")
    )
    init { require(rows.values.all { it.size==languages.size }) }
    fun get(language: String,key: String)=rows.getValue(key)[languages.indexOf(language).coerceAtLeast(0)]
}

