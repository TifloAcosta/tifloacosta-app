package com.tifloacosta.nativeprototype

internal object NativeEditorialNewsText {
    private val languages = listOf("es","en","pt","fr","it","de")
    private val rows = mapOf(
        "readings" to listOf("Mis lecturas","My reading","Minhas leituras","Mes lectures","Le mie letture","Meine Lektüre"),
        "activity" to listOf("Leer después e historial","Read later and history","Ler depois e histórico","Lire plus tard et historique","Leggi dopo e cronologia","Später lesen und Verlauf"),
        "later" to listOf("Leer después","Read later","Ler depois","Lire plus tard","Leggi dopo","Später lesen"),
        "history" to listOf("Historial","History","Histórico","Historique","Cronologia","Verlauf"),
        "addLater" to listOf("Guardar para leer después","Save to read later","Guardar para ler depois","Enregistrer pour lire plus tard","Salva per leggere dopo","Für später speichern"),
        "removeLater" to listOf("Quitar de Leer después","Remove from Read later","Remover de Ler depois","Retirer de Lire plus tard","Rimuovi da Leggi dopo","Aus Später lesen entfernen"),
        "addedLater" to listOf("Noticia guardada para leer después.","Article saved to read later.","Notícia guardada para ler depois.","Article enregistré pour lire plus tard.","Notizia salvata per leggere dopo.","Artikel für später gespeichert."),
        "removedLater" to listOf("Noticia retirada de Leer después.","Article removed from Read later.","Notícia removida de Ler depois.","Article retiré de Lire plus tard.","Notizia rimossa da Leggi dopo.","Artikel aus Später lesen entfernt."),
        "clearHistory" to listOf("Borrar historial","Clear history","Limpar histórico","Effacer l’historique","Cancella cronologia","Verlauf löschen"),
        "historyConfirm" to listOf("¿Borrar solo el historial de noticias? Se conservará Leer después.","Clear only news history? Read later will be kept.","Limpar apenas o histórico de notícias? Ler depois será mantido.","Effacer uniquement l’historique des actualités ? Lire plus tard sera conservé.","Cancellare solo la cronologia delle notizie? Leggi dopo sarà conservato.","Nur den Nachrichtenverlauf löschen? Später lesen bleibt erhalten."),
        "removeHistory" to listOf("Eliminar del historial","Remove from history","Remover do histórico","Retirer de l’historique","Rimuovi dalla cronologia","Aus Verlauf entfernen"),
        "empty" to listOf("No hay noticias guardadas.","No saved articles.","Não há notícias guardadas.","Aucun article enregistré.","Nessuna notizia salvata.","Keine gespeicherten Artikel."),
        "format" to listOf("Seleccionar contenidos multimedia","Select multimedia content","Selecionar conteúdos multimédia","Sélectionner des contenus multimédias","Seleziona contenuti multimediali","Multimediainhalte auswählen"),
        "chooseFormat" to listOf("Selecciona un formato","Select a format","Selecione um formato","Sélectionnez un format","Seleziona un formato","Format auswählen"),
        "filters" to listOf("Filtrar noticias","Filter news","Filtrar notícias","Filtrer les actualités","Filtra le notizie","Nachrichten filtern"),
        "newsLanguage" to listOf("Idioma de las noticias","News language","Idioma das notícias","Langue des actualités","Lingua delle notizie","Sprache der Nachrichten"),
        "appLanguage" to listOf("Idioma de la aplicación","App language","Idioma da aplicação","Langue de l’application","Lingua dell’app","App-Sprache"),
        "source" to listOf("Medio de origen","Original publisher","Meio de origem","Média d’origine","Fonte originale","Ursprüngliches Medium"),
        "sourceUnknown" to listOf("Fuente no indicada","Source not specified","Fonte não indicada","Source non indiquée","Fonte non indicata","Quelle nicht angegeben"),
        "publisher" to listOf("Medio","Publisher","Meio","Média","Fonte","Medium"),
        "published" to listOf("Publicado","Published","Publicado","Publié","Pubblicato","Veröffentlicht"),
        "search" to listOf("Buscar noticias","Search news","Pesquisar notícias","Rechercher des actualités","Cerca notizie","Nachrichten suchen"),
        "read" to listOf("Leer","Read","Ler","Lire","Leggi","Lesen"),
        "results" to listOf("Noticias","News","Notícias","Actualités","Notizie","Nachrichten"),
        "article" to listOf("Noticia","Article","Notícia","Article","Notizia","Artikel"),
        "summaryOnly" to listOf("Solo está disponible el resumen publicado.","Only the published summary is available.","Só está disponível o resumo publicado.","Seul le résumé publié est disponible.","È disponibile solo il riassunto pubblicato.","Nur die veröffentlichte Zusammenfassung ist verfügbar."),
        "noText" to listOf("Esta noticia no incluye texto para leer en la aplicación.","This article has no text to read in the app.","Esta notícia não inclui texto para ler na aplicação.","Cet article ne contient pas de texte à lire dans l’application.","Questa notizia non contiene testo da leggere nell’app.","Dieser Artikel enthält keinen in der App lesbaren Text."),
        "share" to listOf("Compartir","Share","Partilhar","Partager","Condividi","Teilen"),
        "shareText" to listOf("Compartir texto","Share text","Partilhar texto","Partager le texte","Condividi testo","Text teilen"),
        "saveReader" to listOf("Guardar en TifloLector","Save in TifloLector","Guardar no TifloLector","Enregistrer dans TifloLector","Salva in TifloLector","In TifloLector speichern"),
        "savedReader" to listOf("Noticia guardada en TifloLector.","Article saved in TifloLector.","Notícia guardada no TifloLector.","Article enregistré dans TifloLector.","Notizia salvata in TifloLector.","Artikel in TifloLector gespeichert."),
        "alreadyReader" to listOf("La noticia ya está guardada en TifloLector.","Article already saved in TifloLector.","A notícia já está guardada no TifloLector.","Article déjà enregistré dans TifloLector.","Notizia già salvata in TifloLector.","Artikel bereits in TifloLector gespeichert."),
        "translate" to listOf("Traducir noticia al idioma de la aplicación","Translate article to app language","Traduzir notícia para o idioma da aplicação","Traduire l’article dans la langue de l’application","Traduci notizia nella lingua dell’app","Artikel in die App-Sprache übersetzen"),
        "translation" to listOf("Traducción","Translation","Tradução","Traduction","Traduzione","Übersetzung"),
        "translationNotice" to listOf("La primera traducción puede necesitar descargar un modelo. El texto se traduce en el dispositivo.","The first translation may need to download a model. Text is translated on the device.","A primeira tradução pode precisar de descarregar um modelo. O texto é traduzido no dispositivo.","La première traduction peut nécessiter le téléchargement d’un modèle. Le texte est traduit sur l’appareil.","La prima traduzione può richiedere il download di un modello. Il testo viene tradotto sul dispositivo.","Für die erste Übersetzung muss möglicherweise ein Modell heruntergeladen werden. Der Text wird auf dem Gerät übersetzt."),
        "refresh" to listOf("Actualizar noticias","Refresh news","Atualizar notícias","Actualiser les actualités","Aggiorna notizie","Nachrichten aktualisieren"),
        "original" to listOf("Abrir fuente original","Open original source","Abrir fonte original","Ouvrir la source originale","Apri fonte originale","Originalquelle öffnen"),
        "addFavorite" to listOf("Añadir a favoritos","Add to favorites","Adicionar aos favoritos","Ajouter aux favoris","Aggiungi ai preferiti","Zu Favoriten hinzufügen"),
        "removeFavorite" to listOf("Quitar de favoritos","Remove from favorites","Remover dos favoritos","Retirer des favoris","Rimuovi dai preferiti","Aus Favoriten entfernen"),
        "video" to listOf("Reproducir vídeo en TifloAcosta","Play video in TifloAcosta","Reproduzir vídeo no TifloAcosta","Lire la vidéo dans TifloAcosta","Riproduci video in TifloAcosta","Video in TifloAcosta abspielen"),
        "archive" to listOf("La noticia ya no está en el catálogo actual. Se conserva la referencia original.","This article is no longer in the current catalogue. Its original reference is kept.","A notícia já não está no catálogo atual. A referência original é mantida.","L’article ne figure plus dans le catalogue actuel. Sa référence originale est conservée.","La notizia non è più nel catalogo attuale. Il riferimento originale è conservato.","Der Artikel ist nicht mehr im aktuellen Katalog. Seine ursprüngliche Referenz bleibt erhalten.")
    )
    fun get(language:String,key:String) = rows.getValue(key)[languages.indexOf(language).coerceAtLeast(0)]
}

