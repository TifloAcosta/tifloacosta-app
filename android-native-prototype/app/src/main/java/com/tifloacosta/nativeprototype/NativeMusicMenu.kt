package com.tifloacosta.nativeprototype

/** Navigation copy for the library and its independent destinations. */
internal fun nativeMusicMenuText(language: String, key: Int): String {
    val index = listOf("es", "en", "fr", "de", "it", "pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Plataformas musicales", "Music platforms", "Plateformes musicales", "Musikplattformen", "Piattaforme musicali", "Plataformas musicais"),
        listOf("Organizar mi música", "Organize my music", "Organiser ma musique", "Meine Musik organisieren", "Organizza la mia musica", "Organizar a minha música"),
        listOf("Ajustes de Mi música", "My music settings", "Réglages de ma musique", "Meine Musikeinstellungen", "Impostazioni della mia musica", "Definições da minha música"),
        listOf("Mi biblioteca", "My library", "Ma bibliothèque", "Meine Bibliothek", "La mia biblioteca", "A minha biblioteca"),
        listOf("Nubes", "Cloud storage", "Stockage cloud", "Cloud-Speicher", "Archiviazione cloud", "Armazenamento na nuvem"),
        listOf("Buscar en mi biblioteca", "Search my library", "Rechercher dans ma bibliothèque", "Meine Bibliothek durchsuchen", "Cerca nella mia biblioteca", "Pesquisar na minha biblioteca"),
        listOf("Limpiar búsqueda", "Clear search", "Effacer la recherche", "Suche zurücksetzen", "Cancella ricerca", "Limpar pesquisa"),
        listOf("Buscar", "Search", "Rechercher", "Suchen", "Cerca", "Pesquisar"),
        listOf("Mostrar", "Show", "Afficher", "Anzeigen", "Mostra", "Mostrar")
    )[key][index]
}

/** A group inside a collection is handled first by the screen; then follow this hierarchy. */
internal fun nativeMusicParentPage(page: String): String? = when (page) {
    "cloud", "collection" -> "organize"
    "platforms", "organize", "settings" -> "library"
    else -> null
}
