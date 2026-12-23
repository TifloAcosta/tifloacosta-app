package com.tifloacosta.nativeprototype

/** Ordered sections mirror iOS; Android keeps its additional playback/library controls. */
internal object NativePodcastNavigation {
    val platforms = listOf(
        "Spotify" to "https://open.spotify.com/show/6z5BbrUhRuMANB5BFJfdfB",
        "Apple Podcasts" to "https://podcasts.apple.com/es/podcast/canal-tifloacosta/id1567846456",
        "iVoox" to "https://www.ivoox.com/podcast-canal-tifloacosta_sq_f11282163_1.html",
        "Podimo" to "https://podimo.com/es/shows/canal-tifloacosta",
        "radio.es" to "https://www.radio.es/podcast/canal-tifloacosta"
    )

    private val languages = listOf("es","en","pt","fr","it","de")
    private val labels = mapOf(
        "player" to listOf("Reproductor de podcast","Podcast player","Leitor de podcasts","Lecteur de podcasts","Lettore di podcast","Podcast-Player"),
        "continue" to listOf("Continuar escuchando","Continue listening","Continuar a ouvir","Continuer l’écoute","Continua ad ascoltare","Weiterhören"),
        "noResume" to listOf("No hay episodios pendientes de terminar.","No unfinished episodes.","Não há episódios por terminar.","Aucun épisode inachevé.","Nessun episodio da terminare.","Keine unvollendeten Folgen."),
        "forget" to listOf("Olvidar posición","Forget position","Esquecer posição","Oublier la position","Dimentica posizione","Position vergessen"),
        "downloads" to listOf("Episodios descargados","Downloaded episodes","Episódios transferidos","Épisodes téléchargés","Episodi scaricati","Heruntergeladene Folgen"),
        "continuous" to listOf("Reproducir el siguiente episodio automáticamente","Play next episode automatically","Reproduzir automaticamente o próximo episódio","Lire automatiquement l’épisode suivant","Riproduci automaticamente l’episodio successivo","Nächste Folge automatisch abspielen"),
        "recent" to listOf("Episodios recientes","Recent episodes","Episódios recentes","Épisodes récents","Episodi recenti","Aktuelle Folgen"),
        "refresh" to listOf("Actualizar episodios","Refresh episodes","Atualizar episódios","Actualiser les épisodes","Aggiorna episodi","Folgen aktualisieren"),
        "subscriptions" to listOf("Seguir podcast y favoritos","Follow podcasts and favorites","Seguir podcasts e favoritos","Abonnements et favoris","Segui podcast e preferiti","Abonnements und Favoriten"),
        "platforms" to listOf("Escuchar en otras plataformas","Listen on other platforms","Ouvir noutras plataformas","Écouter sur d’autres plateformes","Ascolta su altre piattaforme","Auf anderen Plattformen hören"),
        "position" to listOf("Posición del episodio","Episode position","Posição do episódio","Position de l’épisode","Posizione dell’episodio","Wiedergabeposition"),
        "stop" to listOf("Cerrar reproductor","Close player","Fechar leitor","Fermer le lecteur","Chiudi lettore","Player schließen"),
        "share" to listOf("Compartir enlace","Share link","Partilhar ligação","Partager le lien","Condividi link","Link teilen"),
        "settings" to listOf("Ajustes de reproducción","Playback settings","Definições de reprodução","Réglages de lecture","Impostazioni di riproduzione","Wiedergabeeinstellungen"),
        "from" to listOf("Desde","From","Desde","À partir de","Da","Ab")
    )
    fun text(language: String,key: String) = labels.getValue(key)[languages.indexOf(language).coerceAtLeast(0)]

    /** Autoplay is a temporary ordered suffix, never a rewrite of the explicit user queue. */
    fun upcoming(current: NativeEpisode, collection: List<NativeEpisode>): List<NativeEpisode> {
        val index = collection.indexOfFirst { it.url == current.url }
        if(index < 0) return emptyList()
        return collection.asSequence().drop(index + 1)
            .filter { it.url != current.url && MediaLogic.validWebUrl(it.url) }
            .distinctBy { it.url }.take(100).toList()
    }
}
