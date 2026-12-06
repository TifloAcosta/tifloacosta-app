package com.tifloacosta.nativeprototype

/** Podcast and OPML controls follow the selected app language, not the RSS feed language. */
internal object NativePodcastStrings {
    private val keys = listOf(
        "library", "follow", "import", "favoritesCount", "episodes", "play", "pause",
        "skipBack", "skipForward", "source", "loading", "feedError", "importSuccess",
        "newEpisodes", "importing", "importError", "savedList", "none", "preparing",
        "playError", "audioError", "subscriptionSaved", "favoritePlay", "favoriteRemove",
        "followedLoading", "noPlayable", "browse", "unfollow", "addFavorite",
        "removeFavorite", "added", "removed", "playEpisode", "title", "more",
        "export", "exporting", "exportSuccess", "exportError",
        "feedAddress", "addFeed", "addingFeed", "alreadyFollowed",
        "episodeQueue", "playQueue", "enqueueEpisode", "removeQueued", "queuedEpisode", "queueRemoved", "queueError",
        "discover", "closeDiscovery", "discoveryQuery", "searchEpisodes", "searchDirectory",
        "discovering", "noDiscoveryResults", "discoveryError", "followResult", "resumePodcast", "podcastSpeed", "backInterval", "forwardInterval", "seconds",
        "sleepTimer", "sleepActive", "sleepMinutes", "sleepCancel",
        "addMarker", "showMarkers", "hideMarkers", "goToMarker", "removeMarker", "markerSaved", "markerRemoved", "markerError",
        "podcastDownloads", "hideDownloads", "downloadEpisode", "downloadStarted", "downloadPending",
        "downloadError", "removeDownload", "downloadWifi", "noDownloads",
        "podcastHistory", "hideHistory", "emptyHistory", "allFolders", "uncategorized",
        "moveSubscription", "folderName", "saveFolder", "folderSaved", "folderError",
        "episodeNotes", "episodeChapters", "episodeTranscript", "detailsError"
    )
    private val catalog = mapOf(
        "es" to listOf(
            "Biblioteca de pódcast", "Seguir el pódcast TifloAcosta", "Importar suscripciones OPML", "Episodios favoritos: %s", "Episodios", "Reproducir", "Pausar",
            "Retroceder %s segundos", "Avanzar %s segundos", "Abrir origen del episodio", "Cargando episodios", "No se pudo consultar el canal.", "Suscripciones importadas: %s.",
            "%s episodios nuevos desde la consulta anterior.", "Importando suscripciones…", "No se pudo importar el archivo OPML.", "Utilizando la lista de podcasts guardada", "Sin episodios", "Preparando audio",
            "No se puede reproducir", "Error de audio", "Suscripción guardada.", "Reproducir favorito: ", "Quitar favorito: ",
            "Consultando episodios seguidos", "Sin episodios compatibles", "Consultar episodios: ", "Dejar de seguir: ", "Añadir a favoritos: ",
            "Quitar de favoritos: ", "Añadido a favoritos.", "Retirado de favoritos.", "Reproducir: ", "Pódcast", "Mostrar diez más",
            "Exportar suscripciones OPML", "Exportando suscripciones…", "Suscripciones exportadas.", "No se pudo exportar el archivo OPML.",
            "Dirección RSS del pódcast", "Añadir pódcast por RSS", "Consultando el canal RSS…", "Ya sigues este pódcast.",
            "Cola de episodios", "Reproducir cola", "Añadir a la cola: ", "Quitar de la cola: ", "Episodio añadido a la cola.", "Episodio quitado de la cola.", "No se pudo actualizar la cola.",
            "Buscar pódcasts", "Cerrar buscador", "Título, autor o tema", "Buscar episodios", "Buscar en Apple Podcasts", "Buscando en Apple Podcasts…", "No se encontraron resultados disponibles.", "No se pudo consultar Apple Podcasts.", "Seguir: ",
            "Continuar escuchando: ",
            "Velocidad de reproducción: %s",
            "Intervalo de retroceso: %s segundos", "Intervalo de avance: %s segundos", "%s segundos",
            "Temporizador de apagado", "Temporizador activo", "Pausar en %s minutos", "Cancelar temporizador",
            "Añadir marcador", "Mostrar marcadores (%s)", "Ocultar marcadores", "Ir al marcador de %s", "Quitar marcador de %s", "Marcador guardado en %s.", "Marcador de %s eliminado.", "No se pudieron actualizar los marcadores.",
            "Descargas de pódcasts", "Ocultar descargas", "Descargar episodio: ", "Descarga solicitada.", "Descarga en espera o en curso", "No se pudo completar la descarga.", "Quitar descarga: ", "Solo descargar en redes no medidas", "No hay episodios descargados.",
            "Historial de pódcasts", "Ocultar historial", "Aún no has escuchado episodios.", "Todas las carpetas", "Sin carpeta", "Mover a carpeta: ", "Nombre de la carpeta", "Guardar carpeta", "Carpeta guardada.", "No se pudo guardar la carpeta.",
            "Notas del episodio", "Capítulos", "Transcripción", "No se pudo cargar este contenido del episodio."
        ),
        "en" to listOf(
            "Podcast library", "Follow TifloAcosta podcast", "Import OPML subscriptions", "Favorite episodes: %s", "Episodes", "Play", "Pause",
            "Skip back %s seconds", "Skip forward %s seconds", "Open episode source", "Loading episodes", "Could not load podcast feed", "Imported %s podcast subscriptions.",
            "%s new episodes since the previous check.", "Importing subscriptions…", "Could not import OPML.", "Using the saved podcast list", "No episodes", "Preparing audio",
            "Cannot play episode", "Audio error", "Subscription saved.", "Play favorite: ", "Remove favorite: ",
            "Loading followed episodes", "No playable episodes", "Browse episodes: ", "Unfollow: ", "Add favorite: ",
            "Remove favorite: ", "Added to favorites.", "Removed from favorites.", "Play: ", "Podcasts", "Show ten more",
            "Export OPML subscriptions", "Exporting subscriptions…", "Subscriptions exported.", "Could not export the OPML file.",
            "Podcast RSS address", "Add podcast by RSS", "Checking the RSS feed…", "You already follow this podcast.",
            "Episode queue", "Play queue", "Add to queue: ", "Remove from queue: ", "Episode added to the queue.", "Episode removed from the queue.", "Could not update the queue.",
            "Find podcasts", "Close search", "Title, creator, or topic", "Search episodes", "Search Apple Podcasts", "Searching Apple Podcasts…", "No available results found.", "Could not search Apple Podcasts.", "Follow: ",
            "Continue listening: ",
            "Playback speed: %s",
            "Rewind interval: %s seconds", "Fast-forward interval: %s seconds", "%s seconds",
            "Sleep timer", "Sleep timer active", "Pause in %s minutes", "Cancel sleep timer",
            "Add bookmark", "Show bookmarks (%s)", "Hide bookmarks", "Go to bookmark at %s", "Remove bookmark at %s", "Bookmark saved at %s.", "Bookmark at %s removed.", "Could not update bookmarks.",
            "Podcast downloads", "Hide downloads", "Download episode: ", "Download requested.", "Download pending or in progress", "Could not complete the download.", "Remove download: ", "Download only on unmetered networks", "No downloaded episodes.",
            "Podcast history", "Hide history", "No episodes played yet.", "All folders", "No folder", "Move to folder: ", "Folder name", "Save folder", "Folder saved.", "Could not save folder.",
            "Episode notes", "Chapters", "Transcript", "Could not load this episode content."
        ),
        "pt" to listOf(
            "Biblioteca de podcasts", "Seguir o podcast TifloAcosta", "Importar subscrições OPML", "Episódios favoritos: %s", "Episódios", "Reproduzir", "Pausar",
            "Recuar %s segundos", "Avançar %s segundos", "Abrir a origem do episódio", "A carregar episódios", "Não foi possível carregar o canal.", "Subscrições importadas: %s.",
            "%s episódios novos desde a última consulta.", "A importar subscrições…", "Não foi possível importar o OPML.", "A usar a lista de podcasts guardada", "Sem episódios", "A preparar áudio",
            "Não é possível reproduzir o episódio", "Erro de áudio", "Subscrição guardada.", "Reproduzir favorito: ", "Remover favorito: ",
            "A consultar episódios seguidos", "Sem episódios compatíveis", "Consultar episódios: ", "Deixar de seguir: ", "Adicionar aos favoritos: ",
            "Remover dos favoritos: ", "Adicionado aos favoritos.", "Removido dos favoritos.", "Reproduzir: ", "Podcasts", "Mostrar mais dez",
            "Exportar subscrições OPML", "A exportar subscrições…", "Subscrições exportadas.", "Não foi possível exportar o ficheiro OPML.",
            "Endereço RSS do podcast", "Adicionar podcast por RSS", "A verificar o feed RSS…", "Já segue este podcast.",
            "Fila de episódios", "Reproduzir fila", "Adicionar à fila: ", "Remover da fila: ", "Episódio adicionado à fila.", "Episódio removido da fila.", "Não foi possível atualizar a fila.",
            "Procurar podcasts", "Fechar pesquisa", "Título, autor ou tema", "Pesquisar episódios", "Pesquisar no Apple Podcasts", "A pesquisar no Apple Podcasts…", "Não foram encontrados resultados disponíveis.", "Não foi possível consultar o Apple Podcasts.", "Seguir: ",
            "Continuar a ouvir: ",
            "Velocidade de reprodução: %s",
            "Intervalo de recuo: %s segundos", "Intervalo de avanço: %s segundos", "%s segundos",
            "Temporizador de suspensão", "Temporizador ativo", "Pausar em %s minutos", "Cancelar temporizador",
            "Adicionar marcador", "Mostrar marcadores (%s)", "Ocultar marcadores", "Ir para o marcador em %s", "Remover marcador em %s", "Marcador guardado em %s.", "Marcador em %s removido.", "Não foi possível atualizar os marcadores.",
            "Transferências de podcasts", "Ocultar transferências", "Transferir episódio: ", "Transferência pedida.", "Transferência pendente ou em curso", "Não foi possível concluir a transferência.", "Remover transferência: ", "Transferir apenas em redes sem medição", "Não há episódios transferidos.",
            "Histórico de podcasts", "Ocultar histórico", "Ainda não ouviu episódios.", "Todas as pastas", "Sem pasta", "Mover para pasta: ", "Nome da pasta", "Guardar pasta", "Pasta guardada.", "Não foi possível guardar a pasta.",
            "Notas do episódio", "Capítulos", "Transcrição", "Não foi possível carregar este conteúdo."
        ),
        "fr" to listOf(
            "Bibliothèque de podcasts", "Suivre le podcast TifloAcosta", "Importer les abonnements OPML", "Épisodes favoris : %s", "Épisodes", "Lire", "Pause",
            "Reculer de %s secondes", "Avancer de %s secondes", "Ouvrir la source de l’épisode", "Chargement des épisodes", "Impossible de charger le flux du podcast.", "%s abonnements importés.",
            "%s nouveaux épisodes depuis la dernière consultation.", "Importation des abonnements…", "Impossible d’importer le fichier OPML.", "Utilisation de la liste enregistrée", "Aucun épisode", "Préparation de l’audio",
            "Impossible de lire cet épisode", "Erreur audio", "Abonnement enregistré.", "Lire le favori : ", "Retirer le favori : ",
            "Chargement des épisodes suivis", "Aucun épisode compatible", "Parcourir les épisodes : ", "Ne plus suivre : ", "Ajouter aux favoris : ",
            "Retirer des favoris : ", "Ajouté aux favoris.", "Retiré des favoris.", "Lire : ", "Podcasts", "Afficher dix épisodes de plus",
            "Exporter les abonnements OPML", "Exportation des abonnements…", "Abonnements exportés.", "Impossible d’exporter le fichier OPML.",
            "Adresse RSS du podcast", "Ajouter un podcast par RSS", "Vérification du flux RSS…", "Vous suivez déjà ce podcast.",
            "File des épisodes", "Lire la file", "Ajouter à la file : ", "Retirer de la file : ", "Épisode ajouté à la file.", "Épisode retiré de la file.", "Impossible de modifier la file.",
            "Trouver des podcasts", "Fermer la recherche", "Titre, auteur ou sujet", "Rechercher des épisodes", "Rechercher dans Apple Podcasts", "Recherche dans Apple Podcasts…", "Aucun résultat disponible.", "Impossible d’interroger Apple Podcasts.", "Suivre : ",
            "Reprendre l’écoute : ",
            "Vitesse de lecture : %s",
            "Intervalle de recul : %s secondes", "Intervalle d’avance : %s secondes", "%s secondes",
            "Minuterie de veille", "Minuterie active", "Mettre en pause dans %s minutes", "Annuler la minuterie",
            "Ajouter un marque-page", "Afficher les marque-pages (%s)", "Masquer les marque-pages", "Aller au marque-page à %s", "Supprimer le marque-page à %s", "Marque-page enregistré à %s.", "Marque-page à %s supprimé.", "Impossible de modifier les marque-pages.",
            "Téléchargements de podcasts", "Masquer les téléchargements", "Télécharger l’épisode : ", "Téléchargement demandé.", "Téléchargement en attente ou en cours", "Impossible de terminer le téléchargement.", "Supprimer le téléchargement : ", "Télécharger seulement sur les réseaux non limités", "Aucun épisode téléchargé.",
            "Historique des podcasts", "Masquer l’historique", "Aucun épisode écouté.", "Tous les dossiers", "Sans dossier", "Déplacer vers un dossier : ", "Nom du dossier", "Enregistrer le dossier", "Dossier enregistré.", "Impossible d’enregistrer le dossier.",
            "Notes de l’épisode", "Chapitres", "Transcription", "Impossible de charger ce contenu."
        ),
        "it" to listOf(
            "Biblioteca podcast", "Segui il podcast TifloAcosta", "Importa abbonamenti OPML", "Episodi preferiti: %s", "Episodi", "Riproduci", "Pausa",
            "Indietro di %s secondi", "Avanti di %s secondi", "Apri la fonte dell’episodio", "Caricamento episodi", "Impossibile caricare il feed podcast.", "Abbonamenti importati: %s.",
            "%s nuovi episodi dall’ultimo controllo.", "Importazione abbonamenti…", "Impossibile importare il file OPML.", "Uso dell’elenco podcast salvato", "Nessun episodio", "Preparazione audio",
            "Impossibile riprodurre l’episodio", "Errore audio", "Abbonamento salvato.", "Riproduci preferito: ", "Rimuovi preferito: ",
            "Caricamento episodi seguiti", "Nessun episodio compatibile", "Sfoglia episodi: ", "Non seguire più: ", "Aggiungi ai preferiti: ",
            "Rimuovi dai preferiti: ", "Aggiunto ai preferiti.", "Rimosso dai preferiti.", "Riproduci: ", "Podcast", "Mostra altri dieci",
            "Esporta abbonamenti OPML", "Esportazione degli abbonamenti…", "Abbonamenti esportati.", "Impossibile esportare il file OPML.",
            "Indirizzo RSS del podcast", "Aggiungi podcast tramite RSS", "Verifica del feed RSS…", "Segui già questo podcast.",
            "Coda degli episodi", "Riproduci coda", "Aggiungi alla coda: ", "Rimuovi dalla coda: ", "Episodio aggiunto alla coda.", "Episodio rimosso dalla coda.", "Impossibile aggiornare la coda.",
            "Cerca podcast", "Chiudi ricerca", "Titolo, autore o argomento", "Cerca episodi", "Cerca in Apple Podcasts", "Ricerca in Apple Podcasts…", "Nessun risultato disponibile.", "Impossibile consultare Apple Podcasts.", "Segui: ",
            "Continua ad ascoltare: ",
            "Velocità di riproduzione: %s",
            "Intervallo indietro: %s secondi", "Intervallo avanti: %s secondi", "%s secondi",
            "Timer di spegnimento", "Timer attivo", "Metti in pausa tra %s minuti", "Annulla timer",
            "Aggiungi segnalibro", "Mostra segnalibri (%s)", "Nascondi segnalibri", "Vai al segnalibro a %s", "Rimuovi segnalibro a %s", "Segnalibro salvato a %s.", "Segnalibro a %s rimosso.", "Impossibile aggiornare i segnalibri.",
            "Download dei podcast", "Nascondi download", "Scarica episodio: ", "Download richiesto.", "Download in attesa o in corso", "Impossibile completare il download.", "Rimuovi download: ", "Scarica solo su reti senza limiti di consumo", "Nessun episodio scaricato.",
            "Cronologia podcast", "Nascondi cronologia", "Nessun episodio ascoltato.", "Tutte le cartelle", "Nessuna cartella", "Sposta nella cartella: ", "Nome della cartella", "Salva cartella", "Cartella salvata.", "Impossibile salvare la cartella.",
            "Note dell’episodio", "Capitoli", "Trascrizione", "Impossibile caricare questo contenuto."
        ),
        "de" to listOf(
            "Podcast-Bibliothek", "TifloAcosta-Podcast folgen", "OPML-Abonnements importieren", "Lieblingsepisoden: %s", "Episoden", "Wiedergabe", "Pause",
            "%s Sekunden zurück", "%s Sekunden vor", "Episodenquelle öffnen", "Episoden werden geladen", "Podcast-Feed konnte nicht geladen werden.", "%s Podcast-Abonnements importiert.",
            "%s neue Episoden seit der letzten Prüfung.", "Abonnements werden importiert…", "OPML-Datei konnte nicht importiert werden.", "Gespeicherte Podcast-Liste wird verwendet", "Keine Episoden", "Audio wird vorbereitet",
            "Episode kann nicht abgespielt werden", "Audiofehler", "Abonnement gespeichert.", "Favorit abspielen: ", "Favorit entfernen: ",
            "Abonnierte Episoden werden geladen", "Keine abspielbaren Episoden", "Episoden durchsuchen: ", "Nicht mehr folgen: ", "Zu Favoriten hinzufügen: ",
            "Aus Favoriten entfernen: ", "Zu Favoriten hinzugefügt.", "Aus Favoriten entfernt.", "Abspielen: ", "Podcasts", "Zehn weitere anzeigen",
            "OPML-Abonnements exportieren", "Abonnements werden exportiert…", "Abonnements exportiert.", "OPML-Datei konnte nicht exportiert werden.",
            "RSS-Adresse des Podcasts", "Podcast per RSS hinzufügen", "RSS-Feed wird geprüft…", "Du folgst diesem Podcast bereits.",
            "Episodenwarteschlange", "Warteschlange abspielen", "Zur Warteschlange hinzufügen: ", "Aus der Warteschlange entfernen: ", "Episode hinzugefügt.", "Episode entfernt.", "Warteschlange konnte nicht aktualisiert werden.",
            "Podcasts suchen", "Suche schließen", "Titel, Autor oder Thema", "Episoden suchen", "In Apple Podcasts suchen", "Apple Podcasts wird durchsucht…", "Keine verfügbaren Ergebnisse gefunden.", "Apple Podcasts konnte nicht durchsucht werden.", "Folgen: ",
            "Weiterhören: ",
            "Wiedergabegeschwindigkeit: %s",
            "Rücksprungintervall: %s Sekunden", "Vorsprungintervall: %s Sekunden", "%s Sekunden",
            "Einschlaftimer", "Einschlaftimer aktiv", "In %s Minuten pausieren", "Timer abbrechen",
            "Lesezeichen hinzufügen", "Lesezeichen anzeigen (%s)", "Lesezeichen ausblenden", "Zum Lesezeichen bei %s", "Lesezeichen bei %s entfernen", "Lesezeichen bei %s gespeichert.", "Lesezeichen bei %s entfernt.", "Lesezeichen konnten nicht aktualisiert werden.",
            "Podcast-Downloads", "Downloads ausblenden", "Episode herunterladen: ", "Download angefordert.", "Download ausstehend oder läuft", "Download konnte nicht abgeschlossen werden.", "Download entfernen: ", "Nur in ungetakteten Netzen herunterladen", "Keine heruntergeladenen Episoden.",
            "Podcastverlauf", "Verlauf ausblenden", "Noch keine Episoden abgespielt.", "Alle Ordner", "Ohne Ordner", "In Ordner verschieben: ", "Ordnername", "Ordner speichern", "Ordner gespeichert.", "Ordner konnte nicht gespeichert werden.",
            "Episodennotizen", "Kapitel", "Transkript", "Dieser Inhalt konnte nicht geladen werden."
        )
    )
    init { require(catalog.values.all { it.size == keys.size }) }
    fun get(language: String, key: String, value: Any? = null): String {
        val index = keys.indexOf(key)
        require(index >= 0) { "Unknown podcast label: $key" }
        val template = (catalog[language] ?: catalog.getValue("es"))[index]
        return if (value == null) template else template.replace("%s", value.toString())
    }
}
