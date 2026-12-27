package com.tifloacosta.nativeprototype

internal object NativeResourceText {
    private val rows = mapOf(
        "content" to listOf("Contenido de Recursos","Resource content","Conteúdo de Recursos","Contenu des Ressources","Contenuto delle Risorse","Ressourceninhalte"),
        "filters" to listOf("Filtrar recursos","Filter resources","Filtrar recursos","Filtrer les ressources","Filtra le risorse","Ressourcen filtern"),
        "language" to listOf("Idioma de los recursos","Resource language","Idioma dos recursos","Langue des ressources","Lingua delle risorse","Sprache der Ressourcen"),
        "searchResults" to listOf("Resultados de búsqueda","Search results","Resultados da pesquisa","Résultats de recherche","Risultati di ricerca","Suchergebnisse"),
        "search" to listOf("Buscar recursos","Search resources","Pesquisar recursos","Rechercher des ressources","Cerca risorse","Ressourcen suchen"),
        "folderSearch" to listOf("Buscar en esta carpeta","Search this folder","Pesquisar nesta pasta","Rechercher dans ce dossier","Cerca in questa cartella","In diesem Ordner suchen"),
        "actions" to listOf("Acciones del recurso","Resource actions","Ações do recurso","Actions de la ressource","Azioni della risorsa","Ressourcenaktionen"),
        "read" to listOf("Leer documento","Read document","Ler documento","Lire le document","Leggi documento","Dokument lesen"),
        "download" to listOf("Descargar archivo","Download file","Descarregar ficheiro","Télécharger le fichier","Scarica file","Datei herunterladen"),
        "exported" to listOf("Archivo guardado","File saved","Ficheiro guardado","Fichier enregistré","File salvato","Datei gespeichert"),
        "savedReader" to listOf("Documento guardado en TifloLector","Document saved in TifloLector","Documento guardado no TifloLector","Document enregistré dans TifloLector","Documento salvato in TifloLector","Dokument in TifloLector gespeichert"),
        "alreadyReader" to listOf("El documento ya está en TifloLector","Document already in TifloLector","O documento já está no TifloLector","Le document est déjà dans TifloLector","Il documento è già in TifloLector","Dokument bereits in TifloLector"),
        "lastUpdated" to listOf("Última actualización correcta","Last successful update","Última atualização bem-sucedida","Dernière mise à jour réussie","Ultimo aggiornamento riuscito","Letzte erfolgreiche Aktualisierung"),
        "neverUpdated" to listOf("No hay una actualización guardada","No saved update","Sem atualização guardada","Aucune mise à jour enregistrée","Nessun aggiornamento salvato","Keine gespeicherte Aktualisierung"),
        "historyConfirm" to listOf("¿Borrar solo el historial de recursos? Se conservará Leer después.","Clear only resource history? Read later will be kept.","Limpar apenas o histórico de recursos? Ler depois será mantido.","Effacer uniquement l’historique des ressources ? Lire plus tard sera conservé.","Cancellare solo la cronologia delle risorse? Leggi dopo sarà conservato.","Nur den Ressourcenverlauf löschen? Später lesen bleibt erhalten."),
        "empty" to listOf("No hay recursos en esta lista.","No resources in this list.","Não há recursos nesta lista.","Aucune ressource dans cette liste.","Nessuna risorsa in questo elenco.","Keine Ressourcen in dieser Liste."),
        "archive" to listOf("El recurso ya no aparece en el catálogo actual. Se conserva su referencia.","The resource is no longer in the current catalogue. Its reference is kept.","O recurso já não consta do catálogo atual. A referência é mantida.","La ressource ne figure plus dans le catalogue actuel. Sa référence est conservée.","La risorsa non è più nel catalogo corrente. Il riferimento è conservato.","Die Ressource ist nicht mehr im aktuellen Katalog. Ihre Referenz bleibt erhalten."),
        "unavailable" to listOf("No está disponible el documento HTML. Puedes abrir el original si está disponible.","HTML document unavailable. You can open the original if available.","Documento HTML indisponível. Pode abrir o original, se disponível.","Document HTML indisponible. Vous pouvez ouvrir l’original s’il est disponible.","Documento HTML non disponibile. Puoi aprire l’originale, se disponibile.","HTML-Dokument nicht verfügbar. Das Original kann geöffnet werden, falls verfügbar.")
    )
    fun get(language: String, key: String) = rows.getValue(key)[listOf("es","en","pt","fr","it","de").indexOf(language).coerceAtLeast(0)]
}

