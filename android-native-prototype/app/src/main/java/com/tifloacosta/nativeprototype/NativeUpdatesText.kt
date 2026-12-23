package com.tifloacosta.nativeprototype

internal object NativeUpdatesText {
    private val rows = mapOf(
        "latest" to listOf("Últimas incorporaciones de TifloAcosta","Latest from TifloAcosta","Últimas novidades de TifloAcosta","Derniers ajouts de TifloAcosta","Ultime novità di TifloAcosta","Neueste Beiträge von TifloAcosta"),
        "empty" to listOf("No hay incorporaciones recientes disponibles.","No recent additions available.","Não há novidades recentes disponíveis.","Aucun ajout récent disponible.","Nessuna novità recente disponibile.","Keine aktuellen Beiträge verfügbar."),
        "resource" to listOf("Recurso de TifloAcosta","TifloAcosta resource","Recurso de TifloAcosta","Ressource de TifloAcosta","Risorsa di TifloAcosta","Ressource von TifloAcosta"),
        "video" to listOf("Vídeo del canal TifloAcosta","TifloAcosta channel video","Vídeo do canal TifloAcosta","Vidéo de la chaîne TifloAcosta","Video del canale TifloAcosta","Video des Kanals TifloAcosta"),
        "update" to listOf("Actualizar contenidos","Update content","Atualizar conteúdos","Actualiser le contenu","Aggiorna contenuti","Inhalte aktualisieren"),
        "refresh" to listOf("Actualizar novedades","Refresh updates","Atualizar novidades","Actualiser les nouveautés","Aggiorna novità","Neuigkeiten aktualisieren"),
        "refreshing" to listOf("Actualizando novedades","Refreshing updates","A atualizar novidades","Actualisation en cours","Aggiornamento delle novità","Neuigkeiten werden aktualisiert"),
        "updated" to listOf("Novedades actualizadas","Updates refreshed","Novidades atualizadas","Nouveautés actualisées","Novità aggiornate","Neuigkeiten aktualisiert"),
        "cached" to listOf("No se pudo actualizar. Se muestran los contenidos guardados.","Could not refresh. Showing saved content.","Não foi possível atualizar. A mostrar conteúdos guardados.","Impossible d’actualiser. Le contenu enregistré est affiché.","Impossibile aggiornare. Vengono mostrati i contenuti salvati.","Aktualisierung fehlgeschlagen. Gespeicherte Inhalte werden angezeigt."),
        "failed" to listOf("No se pudo cargar el catálogo. Comprueba la conexión.","Could not load the catalogue. Check the connection.","Não foi possível carregar o catálogo. Verifique a ligação.","Impossible de charger le catalogue. Vérifiez la connexion.","Impossibile caricare il catalogo. Verifica la connessione.","Katalog konnte nicht geladen werden. Verbindung prüfen."),
        "youtube" to listOf("Abrir en YouTube","Open in YouTube","Abrir no YouTube","Ouvrir dans YouTube","Apri su YouTube","In YouTube öffnen"),
        "actions" to listOf("Acciones","Actions","Ações","Actions","Azioni","Aktionen")
    )
    fun get(language: String,key: String) = rows.getValue(key)[listOf("es","en","pt","fr","it","de").indexOf(language).coerceAtLeast(0)]
}
