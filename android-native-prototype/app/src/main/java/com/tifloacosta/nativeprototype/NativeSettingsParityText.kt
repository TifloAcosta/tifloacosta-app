package com.tifloacosta.nativeprototype

/** Settings section and expansion labels, in each of the six supported languages. */
internal object NativeSettingsParityText {
    private val languages = listOf("es", "en", "fr", "de", "it", "pt")
    private val labels = mapOf(
        "backups" to listOf("Copias de seguridad", "Backups", "Sauvegardes", "Sicherungen", "Backup", "Cópias de segurança"),
        "shared" to listOf("Elementos compartidos", "Shared items", "Éléments partagés", "Geteilte Elemente", "Elementi condivisi", "Itens partilhados"),
        "pending" to listOf("Revisar elementos pendientes", "Review pending items", "Examiner les éléments en attente", "Ausstehende Elemente prüfen", "Esamina gli elementi in sospeso", "Rever itens pendentes"),
        "contact" to listOf("Contacto y redes", "Contact and social networks", "Contact et réseaux sociaux", "Kontakt und soziale Netzwerke", "Contatti e social network", "Contacto e redes sociais"),
        "openContact" to listOf("Abrir contacto y redes", "Open contact and social networks", "Ouvrir contact et réseaux sociaux", "Kontakt und soziale Netzwerke öffnen", "Apri contatti e social network", "Abrir contacto e redes sociais"),
        "privacyAccessibility" to listOf("Privacidad y accesibilidad", "Privacy and accessibility", "Confidentialité et accessibilité", "Datenschutz und Barrierefreiheit", "Privacy e accessibilità", "Privacidade e acessibilidade"),
        "help" to listOf("Ayuda y diagnóstico", "Help and diagnostics", "Aide et diagnostic", "Hilfe und Diagnose", "Aiuto e diagnostica", "Ajuda e diagnóstico"),
        "expanded" to listOf("Expandido", "Expanded", "Développé", "Erweitert", "Espanso", "Expandido"),
        "collapsed" to listOf("Contraído", "Collapsed", "Réduit", "Reduziert", "Compresso", "Recolhido")
    )
    init { require(labels.values.all { it.size == languages.size }) }

    fun get(language: String, key: String): String =
        labels.getValue(key)[languages.indexOf(language).coerceAtLeast(0)]
}
