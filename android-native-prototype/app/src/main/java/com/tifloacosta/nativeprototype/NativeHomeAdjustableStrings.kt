package com.tifloacosta.nativeprototype

/** Localized home navigation labels and accessibility action names. */
internal object NativeHomeAdjustableStrings {
    private val keys = listOf("previous", "next", "trial", "searchPrompt", "sections", "results", "channelVideos", "refreshCatalog")
    private val catalog = mapOf(
        "es" to listOf("Opción anterior", "Opción siguiente", "TifloAcosta Nativa Pruebas", "Buscar con TifloAcosta", "Secciones", "Resultados de búsqueda", "Vídeos del canal", "Actualizar contenido"),
        "en" to listOf("Previous option", "Next option", "TifloAcosta Native Trial", "Search with TifloAcosta", "Sections", "Search results", "Channel videos", "Refresh content"),
        "pt" to listOf("Opção anterior", "Opção seguinte", "TifloAcosta Nativa de Testes", "Pesquisar com TifloAcosta", "Secções", "Resultados de pesquisa", "Vídeos do canal", "Atualizar conteúdo"),
        "fr" to listOf("Option précédente", "Option suivante", "TifloAcosta Native – Essai", "Rechercher avec TifloAcosta", "Sections", "Résultats de recherche", "Vidéos de la chaîne", "Actualiser le contenu"),
        "it" to listOf("Opzione precedente", "Opzione successiva", "TifloAcosta Nativa – Prova", "Cerca con TifloAcosta", "Sezioni", "Risultati di ricerca", "Video del canale", "Aggiorna contenuto"),
        "de" to listOf("Vorherige Option", "Nächste Option", "TifloAcosta Native Testversion", "Mit TifloAcosta suchen", "Bereiche", "Suchergebnisse", "Kanalvideos", "Inhalte aktualisieren")
    )
    init { require(catalog.values.all { it.size == keys.size }) }
    fun get(language: String, key: String): String {
        val index = keys.indexOf(key)
        require(index >= 0) { "Unknown home accessibility label: $key" }
        return (catalog[language] ?: catalog.getValue("es"))[index]
    }
}
