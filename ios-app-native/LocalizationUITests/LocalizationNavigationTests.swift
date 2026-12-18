import XCTest

/// Audit-only UI target. The OS is Spanish, while the app selects one of its
/// six supported languages. Stable root identifiers are invisible to users.
final class LocalizationNavigationTests: XCTestCase {
    private let roots = ["Actualidad","Recursos","TifloLector","Mi Música","Multicines Accesibles","Novedades","Descargar desde un enlace","Favoritos","Vídeos","Podcast","Configuración"]
    private let translations: [String: [String: String]] = [
        "es": [
            "Idioma y variante": "Idioma y variante",
            "Historial de Multicines": "Historial de Multicines",
            "No hay obras en el historial.": "No hay obras en el historial.",
            "No hay obras en favoritos.": "No hay obras en favoritos.",
            "Nubes": "Nubes",
            "Google Drive": "Google Drive",
            "Dropbox": "Dropbox",
            "Leer después e historial": "Leer después e historial",
            "Actualizar recursos": "Actualizar recursos",
            "Idioma de los recursos": "Idioma de los recursos",
            "Categoría": "Categoría",
            "Mis suscripciones de YouTube": "Mis suscripciones de YouTube",
            "Canales seguidos sin cuenta Google": "Canales seguidos sin cuenta Google",
            "Novedades de mis canales": "Novedades de mis canales",
            "Continuar viendo": "Continuar viendo",
            "Ver después": "Ver después",
            "Buscar en todo YouTube": "Buscar en todo YouTube",
            "Tipo de resultados": "Tipo de resultados",
            "Continuar escuchando": "Continuar escuchando",
            "Episodios descargados": "Episodios descargados",
            "Actualizar episodios": "Actualizar episodios",
            "Importar suscripciones OPML": "Importar suscripciones OPML",
            "Gestionar copias de seguridad": "Gestionar copias de seguridad",
            "Crear copia local": "Crear copia local",
            "Crear copia en iCloud": "Crear copia en iCloud",
            "Copias automáticas": "Copias automáticas",
            "Historial de copias": "Historial de copias",
            "Cerrar": "Cerrar",
            "Preferencias y favoritos": "Preferencias y favoritos",
            "Actualidad": "Actualidad",
            "Recursos": "Recursos",
            "TifloLector": "TifloLector",
            "Mi Música": "Mi Música",
            "Multicines Accesibles": "Multicines Accesibles",
            "Novedades": "Novedades",
            "Descargar desde un enlace": "Descargar desde un enlace",
            "Favoritos": "Favoritos",
            "Vídeos": "Vídeos",
            "Podcast": "Podcast",
            "Configuración": "Configuración",
            "Inicio": "Inicio",
            "Importar": "Importar",
            "Desde Archivos": "Desde Archivos",
            "Carpeta completa desde Archivos": "Carpeta completa desde Archivos",
            "Bibliotecas en línea": "Bibliotecas en línea",
            "Proyecto Gutenberg": "Proyecto Gutenberg",
            "Ajustes": "Ajustes",
            "Plataformas musicales": "Plataformas musicales",
            "Organizar mi música": "Organizar mi música",
            "Buscar obras": "Buscar obras",
            "Plataformas": "Plataformas",
            "Mi colección personal": "Mi colección personal",
            "Dónde ver una película": "Dónde ver una película",
            "Español": "Español",
            "Inglés": "Inglés",
            "Francés": "Francés",
            "Portugués": "Portugués",
            "Italiano": "Italiano",
            "Alemán": "Alemán",
            "Universo Audesc": "Universo Audesc",
            "Español de España": "Español de España",
            "Español latino": "Español latino",
            "Audiocinemateca": "Audiocinemateca",
            "Entrar en Audiocinemateca": "Entrar en Audiocinemateca",
            "Crear cuenta gratuita": "Crear cuenta gratuita",
            "Información y agradecimientos": "Información y agradecimientos",
            "Buscar en YouTube": "Buscar en YouTube",
            "Vídeos del canal TifloAcosta": "Vídeos del canal TifloAcosta",
            "Consultar y configurar atajos": "Consultar y configurar atajos",
            "Revisar elementos pendientes": "Revisar elementos pendientes",
            "Abrir contacto y redes": "Abrir contacto y redes",
            "Consultar privacidad y accesibilidad": "Consultar privacidad y accesibilidad",
            "Comunicar incidencia de accesibilidad": "Comunicar incidencia de accesibilidad"
        ],
        "en": [
            "Historial de Multicines": "Cinema history",
            "No hay obras en el historial.": "There are no works in the history.",
            "No hay obras en favoritos.": "There are no works in favorites.",
            "Nubes": "Cloud services",
            "Google Drive": "Google Drive",
            "Dropbox": "Dropbox",
            "Leer después e historial": "Read later and history",
            "Actualizar recursos": "Refresh resources",
            "Idioma de los recursos": "Resource language",
            "Categoría": "Category",
            "Mis suscripciones de YouTube": "My YouTube subscriptions",
            "Canales seguidos sin cuenta Google": "Followed channels without a Google account",
            "Novedades de mis canales": "New videos from my channels",
            "Continuar viendo": "Continue watching",
            "Ver después": "Watch later",
            "Buscar en todo YouTube": "Search all YouTube",
            "Tipo de resultados": "Result type",
            "Continuar escuchando": "Continue listening",
            "Episodios descargados": "Downloaded episodes",
            "Actualizar episodios": "Refresh episodes",
            "Importar suscripciones OPML": "Import OPML subscriptions",
            "Gestionar copias de seguridad": "Manage backups",
            "Crear copia local": "Create local backup",
            "Crear copia en iCloud": "Create iCloud backup",
            "Copias automáticas": "Automatic backups",
            "Historial de copias": "Backup history",
            "Cerrar": "Close",
            "Preferencias y favoritos": "Preferences and favorites",
            "Actualidad": "News",
            "Recursos": "Resources",
            "TifloLector": "TifloReader",
            "Mi Música": "My Music",
            "Multicines Accesibles": "Accessible Cinemas",
            "Novedades": "What's New",
            "Descargar desde un enlace": "Download from a link",
            "Favoritos": "Favorites",
            "Vídeos": "Videos",
            "Podcast": "Podcasts",
            "Configuración": "Settings",
            "Inicio": "Home",
            "Importar": "Import",
            "Desde Archivos": "From Files",
            "Carpeta completa desde Archivos": "Entire folder from Files",
            "Bibliotecas en línea": "Online libraries",
            "Proyecto Gutenberg": "Project Gutenberg",
            "Ajustes": "Settings",
            "Plataformas musicales": "Music platforms",
            "Organizar mi música": "Organize my music",
            "Buscar obras": "Search titles",
            "Plataformas": "Platforms",
            "Mi colección personal": "My personal collection",
            "Dónde ver una película": "Where to watch a film",
            "Español": "Spanish",
            "Inglés": "English",
            "Francés": "French",
            "Portugués": "Portuguese",
            "Italiano": "Italian",
            "Alemán": "German",
            "Universo Audesc": "Universo Audesc",
            "Español de España": "European Spanish",
            "Español latino": "Latin American Spanish",
            "Audiocinemateca": "Audiocinemateca",
            "Entrar en Audiocinemateca": "Enter Audiocinemateca",
            "Crear cuenta gratuita": "Create a free account",
            "Información y agradecimientos": "Information and acknowledgements",
            "Buscar en YouTube": "Search YouTube",
            "Vídeos del canal TifloAcosta": "TifloAcosta channel videos",
            "Consultar y configurar atajos": "View and configure shortcuts",
            "Revisar elementos pendientes": "Review pending items",
            "Abrir contacto y redes": "Open contact and social networks",
            "Consultar privacidad y accesibilidad": "View privacy and accessibility",
            "Comunicar incidencia de accesibilidad": "Report an accessibility issue"
        ],
        "pt": [
            "Historial de Multicines": "Histórico de cinema",
            "No hay obras en el historial.": "Não há obras no histórico.",
            "No hay obras en favoritos.": "Não há obras nos favoritos.",
            "Nubes": "Nuvens",
            "Google Drive": "Google Drive",
            "Dropbox": "Dropbox",
            "Leer después e historial": "Ler mais tarde e histórico",
            "Actualizar recursos": "Atualizar recursos",
            "Idioma de los recursos": "Idioma dos recursos",
            "Categoría": "Categoria",
            "Mis suscripciones de YouTube": "As minhas subscrições do YouTube",
            "Canales seguidos sin cuenta Google": "Canais seguidos sem conta Google",
            "Novedades de mis canales": "Novidades dos meus canais",
            "Continuar viendo": "Continuar a ver",
            "Ver después": "Ver mais tarde",
            "Buscar en todo YouTube": "Pesquisar em todo o YouTube",
            "Tipo de resultados": "Tipo de resultados",
            "Continuar escuchando": "Continuar a ouvir",
            "Episodios descargados": "Episódios transferidos",
            "Actualizar episodios": "Atualizar episódios",
            "Importar suscripciones OPML": "Importar subscrições OPML",
            "Gestionar copias de seguridad": "Gerir cópias de segurança",
            "Crear copia local": "Criar cópia local",
            "Crear copia en iCloud": "Criar cópia no iCloud",
            "Copias automáticas": "Cópias automáticas",
            "Historial de copias": "Histórico de cópias",
            "Cerrar": "Fechar",
            "Preferencias y favoritos": "Preferências e favoritos",
            "Actualidad": "Atualidade",
            "Recursos": "Recursos",
            "TifloLector": "TifloLector",
            "Mi Música": "A minha música",
            "Multicines Accesibles": "Cinemas Acessíveis",
            "Novedades": "Novidades",
            "Descargar desde un enlace": "Transferir a partir de uma ligação",
            "Favoritos": "Favoritos",
            "Vídeos": "Vídeos",
            "Podcast": "Podcast",
            "Configuración": "Definições",
            "Inicio": "Início",
            "Importar": "Importar",
            "Desde Archivos": "A partir de Ficheiros",
            "Carpeta completa desde Archivos": "Pasta completa de Ficheiros",
            "Bibliotecas en línea": "Bibliotecas online",
            "Proyecto Gutenberg": "Projeto Gutenberg",
            "Ajustes": "Definições",
            "Plataformas musicales": "Plataformas musicais",
            "Organizar mi música": "Organizar a minha música",
            "Buscar obras": "Pesquisar obras",
            "Plataformas": "Plataformas",
            "Mi colección personal": "A minha coleção pessoal",
            "Dónde ver una película": "Onde ver um filme",
            "Español": "Espanhol",
            "Inglés": "Inglês",
            "Francés": "Francês",
            "Portugués": "Português",
            "Italiano": "Italiano",
            "Alemán": "Alemão",
            "Universo Audesc": "Universo Audesc",
            "Español de España": "Espanhol de Espanha",
            "Español latino": "Espanhol latino-americano",
            "Audiocinemateca": "Audiocinemateca",
            "Entrar en Audiocinemateca": "Entrar na Audiocinemateca",
            "Crear cuenta gratuita": "Criar conta gratuita",
            "Información y agradecimientos": "Informações e agradecimentos",
            "Buscar en YouTube": "Pesquisar no YouTube",
            "Vídeos del canal TifloAcosta": "Vídeos do canal TifloAcosta",
            "Consultar y configurar atajos": "Consultar e configurar atalhos",
            "Revisar elementos pendientes": "Consultar elementos pendentes",
            "Abrir contacto y redes": "Abrir contactos e redes sociais",
            "Consultar privacidad y accesibilidad": "Consultar privacidade e acessibilidade",
            "Comunicar incidencia de accesibilidad": "Comunicar um problema de acessibilidade"
        ],
        "fr": [
            "Historial de Multicines": "Historique du cinéma",
            "No hay obras en el historial.": "Aucune œuvre dans l’historique.",
            "No hay obras en favoritos.": "Aucune œuvre dans les favoris.",
            "Nubes": "Cloud",
            "Google Drive": "Google Drive",
            "Dropbox": "Dropbox",
            "Leer después e historial": "Lire plus tard et historique",
            "Actualizar recursos": "Actualiser les ressources",
            "Idioma de los recursos": "Langue des ressources",
            "Categoría": "Catégorie",
            "Mis suscripciones de YouTube": "Mes abonnements YouTube",
            "Canales seguidos sin cuenta Google": "Chaînes suivies sans compte Google",
            "Novedades de mis canales": "Nouveautés de mes chaînes",
            "Continuar viendo": "Continuer à regarder",
            "Ver después": "Regarder plus tard",
            "Buscar en todo YouTube": "Rechercher sur tout YouTube",
            "Tipo de resultados": "Type de résultats",
            "Continuar escuchando": "Reprendre l’écoute",
            "Episodios descargados": "Épisodes téléchargés",
            "Actualizar episodios": "Actualiser les épisodes",
            "Importar suscripciones OPML": "Importer les abonnements OPML",
            "Gestionar copias de seguridad": "Gérer les sauvegardes",
            "Crear copia local": "Créer une sauvegarde locale",
            "Crear copia en iCloud": "Créer une sauvegarde iCloud",
            "Copias automáticas": "Sauvegardes automatiques",
            "Historial de copias": "Historique des sauvegardes",
            "Cerrar": "Fermer",
            "Preferencias y favoritos": "Préférences et favoris",
            "Actualidad": "Actualités",
            "Recursos": "Ressources",
            "TifloLector": "TifloLector",
            "Mi Música": "Ma musique",
            "Multicines Accesibles": "Cinémas accessibles",
            "Novedades": "Nouveautés",
            "Descargar desde un enlace": "Télécharger depuis un lien",
            "Favoritos": "Favoris",
            "Vídeos": "Vidéos",
            "Podcast": "Podcast",
            "Configuración": "Paramètres",
            "Inicio": "Accueil",
            "Importar": "Importer",
            "Desde Archivos": "Depuis Fichiers",
            "Carpeta completa desde Archivos": "Dossier complet depuis Fichiers",
            "Bibliotecas en línea": "Bibliothèques en ligne",
            "Proyecto Gutenberg": "Projet Gutenberg",
            "Ajustes": "Réglages",
            "Plataformas musicales": "Plateformes musicales",
            "Organizar mi música": "Organiser ma musique",
            "Buscar obras": "Rechercher des œuvres",
            "Plataformas": "Plateformes",
            "Mi colección personal": "Ma collection personnelle",
            "Dónde ver una película": "Où regarder un film",
            "Español": "Espagnol",
            "Inglés": "Anglais",
            "Francés": "Français",
            "Portugués": "Portugais",
            "Italiano": "Italien",
            "Alemán": "Allemand",
            "Universo Audesc": "Universo Audesc",
            "Español de España": "Espagnol d’Espagne",
            "Español latino": "Espagnol latino-américain",
            "Audiocinemateca": "Audiocinemateca",
            "Entrar en Audiocinemateca": "Accéder à Audiocinemateca",
            "Crear cuenta gratuita": "Créer un compte gratuit",
            "Información y agradecimientos": "Informations et remerciements",
            "Buscar en YouTube": "Rechercher sur YouTube",
            "Vídeos del canal TifloAcosta": "Vidéos de la chaîne TifloAcosta",
            "Consultar y configurar atajos": "Consulter et configurer les raccourcis",
            "Revisar elementos pendientes": "Consulter les éléments en attente",
            "Abrir contacto y redes": "Ouvrir les contacts et réseaux sociaux",
            "Consultar privacidad y accesibilidad": "Consulter la confidentialité et l’accessibilité",
            "Comunicar incidencia de accesibilidad": "Signaler un problème d’accessibilité"
        ],
        "it": [
            "Historial de Multicines": "Cronologia cinema",
            "No hay obras en el historial.": "Nessuna opera nella cronologia.",
            "No hay obras en favoritos.": "Non ci sono opere nei preferiti.",
            "Nubes": "Cloud",
            "Google Drive": "Google Drive",
            "Dropbox": "Dropbox",
            "Leer después e historial": "Leggi più tardi e cronologia",
            "Actualizar recursos": "Aggiorna risorse",
            "Idioma de los recursos": "Lingua delle risorse",
            "Categoría": "Categoria",
            "Mis suscripciones de YouTube": "Le mie iscrizioni YouTube",
            "Canales seguidos sin cuenta Google": "Canali seguiti senza account Google",
            "Novedades de mis canales": "Novità dai miei canali",
            "Continuar viendo": "Continua a guardare",
            "Ver después": "Guarda più tardi",
            "Buscar en todo YouTube": "Cerca in tutto YouTube",
            "Tipo de resultados": "Tipo di risultati",
            "Continuar escuchando": "Continua l’ascolto",
            "Episodios descargados": "Episodi scaricati",
            "Actualizar episodios": "Aggiorna episodi",
            "Importar suscripciones OPML": "Importa iscrizioni OPML",
            "Gestionar copias de seguridad": "Gestisci backup",
            "Crear copia local": "Crea backup locale",
            "Crear copia en iCloud": "Crea backup su iCloud",
            "Copias automáticas": "Backup automatici",
            "Historial de copias": "Cronologia dei backup",
            "Cerrar": "Chiudi",
            "Preferencias y favoritos": "Preferenze e preferiti",
            "Actualidad": "Attualità",
            "Recursos": "Risorse",
            "TifloLector": "TifloLector",
            "Mi Música": "La mia musica",
            "Multicines Accesibles": "Cinema accessibili",
            "Novedades": "Novità",
            "Descargar desde un enlace": "Scarica da un link",
            "Favoritos": "Preferiti",
            "Vídeos": "Video",
            "Podcast": "Podcast",
            "Configuración": "Impostazioni",
            "Inicio": "Home",
            "Importar": "Importa",
            "Desde Archivos": "Da File",
            "Carpeta completa desde Archivos": "Intera cartella da File",
            "Bibliotecas en línea": "Biblioteche online",
            "Proyecto Gutenberg": "Progetto Gutenberg",
            "Ajustes": "Impostazioni",
            "Plataformas musicales": "Piattaforme musicali",
            "Organizar mi música": "Organizza la mia musica",
            "Buscar obras": "Cerca opere",
            "Plataformas": "Piattaforme",
            "Mi colección personal": "La mia raccolta personale",
            "Dónde ver una película": "Dove vedere un film",
            "Español": "Spagnolo",
            "Inglés": "Inglese",
            "Francés": "Francese",
            "Portugués": "Portoghese",
            "Italiano": "Italiano",
            "Alemán": "Tedesco",
            "Universo Audesc": "Universo Audesc",
            "Español de España": "Spagnolo di Spagna",
            "Español latino": "Spagnolo latinoamericano",
            "Audiocinemateca": "Audiocinemateca",
            "Entrar en Audiocinemateca": "Accedi ad Audiocinemateca",
            "Crear cuenta gratuita": "Crea un account gratuito",
            "Información y agradecimientos": "Informazioni e ringraziamenti",
            "Buscar en YouTube": "Cerca su YouTube",
            "Vídeos del canal TifloAcosta": "Video del canale TifloAcosta",
            "Consultar y configurar atajos": "Visualizza e configura i comandi rapidi",
            "Revisar elementos pendientes": "Controlla gli elementi in sospeso",
            "Abrir contacto y redes": "Apri contatti e social network",
            "Consultar privacidad y accesibilidad": "Consulta privacy e accessibilità",
            "Comunicar incidencia de accesibilidad": "Segnala un problema di accessibilità"
        ],
        "de": [
            "Historial de Multicines": "Kinoverlauf",
            "No hay obras en el historial.": "Der Verlauf enthält keine Werke.",
            "No hay obras en favoritos.": "Es sind keine Werke in den Favoriten.",
            "Nubes": "Cloud-Dienste",
            "Google Drive": "Google Drive",
            "Dropbox": "Dropbox",
            "Leer después e historial": "Später lesen und Verlauf",
            "Actualizar recursos": "Ressourcen aktualisieren",
            "Idioma de los recursos": "Sprache der Ressourcen",
            "Categoría": "Kategorie",
            "Mis suscripciones de YouTube": "Meine YouTube-Abonnements",
            "Canales seguidos sin cuenta Google": "Gefolgte Kanäle ohne Google-Konto",
            "Novedades de mis canales": "Neuigkeiten meiner Kanäle",
            "Continuar viendo": "Weiter ansehen",
            "Ver después": "Später ansehen",
            "Buscar en todo YouTube": "Ganz YouTube durchsuchen",
            "Tipo de resultados": "Ergebnistyp",
            "Continuar escuchando": "Weiterhören",
            "Episodios descargados": "Heruntergeladene Folgen",
            "Actualizar episodios": "Folgen aktualisieren",
            "Importar suscripciones OPML": "OPML-Abonnements importieren",
            "Gestionar copias de seguridad": "Sicherungen verwalten",
            "Crear copia local": "Lokale Sicherung erstellen",
            "Crear copia en iCloud": "iCloud-Sicherung erstellen",
            "Copias automáticas": "Automatische Sicherungen",
            "Historial de copias": "Sicherungsverlauf",
            "Cerrar": "Schließen",
            "Preferencias y favoritos": "Einstellungen und Favoriten",
            "Actualidad": "Aktuelles",
            "Recursos": "Ressourcen",
            "TifloLector": "TifloLector",
            "Mi Música": "Meine Musik",
            "Multicines Accesibles": "Barrierefreie Kinos",
            "Novedades": "Neuigkeiten",
            "Descargar desde un enlace": "Über einen Link herunterladen",
            "Favoritos": "Favoriten",
            "Vídeos": "Videos",
            "Podcast": "Podcast",
            "Configuración": "Einstellungen",
            "Inicio": "Startseite",
            "Importar": "Importieren",
            "Desde Archivos": "Aus Dateien",
            "Carpeta completa desde Archivos": "Gesamten Ordner aus Dateien",
            "Bibliotecas en línea": "Online-Bibliotheken",
            "Proyecto Gutenberg": "Projekt Gutenberg",
            "Ajustes": "Einstellungen",
            "Plataformas musicales": "Musikplattformen",
            "Organizar mi música": "Meine Musik organisieren",
            "Buscar obras": "Titel suchen",
            "Plataformas": "Plattformen",
            "Mi colección personal": "Meine persönliche Sammlung",
            "Dónde ver una película": "Wo kann ich einen Film sehen?",
            "Español": "Spanisch",
            "Inglés": "Englisch",
            "Francés": "Französisch",
            "Portugués": "Portugiesisch",
            "Italiano": "Italienisch",
            "Alemán": "Deutsch",
            "Universo Audesc": "Universo Audesc",
            "Español de España": "Spanisch (Spanien)",
            "Español latino": "Lateinamerikanisches Spanisch",
            "Audiocinemateca": "Audiocinemateca",
            "Entrar en Audiocinemateca": "Audiocinemateca öffnen",
            "Crear cuenta gratuita": "Kostenloses Konto erstellen",
            "Información y agradecimientos": "Informationen und Danksagung",
            "Buscar en YouTube": "Auf YouTube suchen",
            "Vídeos del canal TifloAcosta": "Videos des TifloAcosta-Kanals",
            "Consultar y configurar atajos": "Kurzbefehle anzeigen und einrichten",
            "Revisar elementos pendientes": "Ausstehende Elemente prüfen",
            "Abrir contacto y redes": "Kontakte und soziale Netzwerke öffnen",
            "Consultar privacidad y accesibilidad": "Datenschutz und Barrierefreiheit anzeigen",
            "Comunicar incidencia de accesibilidad": "Barrierefreiheitsproblem melden"
        ]
    ]

    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    private func expected(_ key: String, _ language: String) -> String {
        guard let value = translations[language]?[key] else {
            XCTFail("Missing independently recorded expectation: \(language) / \(key)")
            return key
        }
        return value
    }

    private func launch(_ app: XCUIApplication, index: Int) {
        if app.state != .notRunning { app.terminate() }
        app.launchArguments = ["-AppleLanguages", "(es)", "-AppleLocale", "es_ES", "-native-ios-language", String(index)]
        app.launch()
    }

    private func reveal(_ app: XCUIApplication, _ element: XCUIElement) -> Bool {
        if element.exists && element.isHittable { return true }
        for _ in 0..<12 {
            app.swipeUp()
            if element.exists && element.isHittable { return true }
        }
        for _ in 0..<12 {
            app.swipeDown()
            if element.exists && element.isHittable { return true }
        }
        return false
    }

    @discardableResult
    private func find(_ app: XCUIApplication, key: String, language: String) -> XCUIElement {
        let label = expected(key, language)
        let predicate = NSPredicate(format: "label == %@", label)
        let button = app.buttons.matching(predicate).firstMatch
        if button.exists && button.isHittable { return button }
        let element = app.descendants(matching: .any).matching(predicate).firstMatch
        XCTAssertTrue(reveal(app, element), "Missing or inaccessible: \(language) / \(key) / \(label)")
        return element
    }

    private func openRoot(_ app: XCUIApplication, key: String, language: String) {
        let element = app.descendants(matching: .any).matching(identifier: "tiflo.home." + key).firstMatch
        XCTAssertTrue(reveal(app, element), "Root missing: \(language) / \(key)")
        XCTAssertEqual(element.label, expected(key, language), "Wrong accessible root label")
        element.tap()
    }

    /// Verify the actual simulator accessibility hierarchy, not just source
    /// strings. Keep the three selectable modes and their labels distinct.
    private func auditReadingMode(_ app: XCUIApplication, language: String) {
        let labels: [String: [String]] = [
            "es": ["Modo de lectura", "Voz", "Visual", "Braille"],
            "en": ["Reading mode", "Voice", "Visual", "Braille"],
            "pt": ["Modo de leitura", "Voz", "Visual", "Braille"],
            "fr": ["Mode de lecture", "Voix", "Affichage", "Braille"],
            "it": ["Modalità di lettura", "Voce", "Visivo", "Braille"],
            "de": ["Lesemodus", "Stimme", "Darstellung", "Braille"]
        ]
        let expected = labels[language]!
        let settings = app.descendants(matching: .any).matching(identifier: "tiflo.reader.settings").firstMatch
        guard reveal(app, settings) else { XCTFail("Reader settings missing: \(language)"); return }
        settings.tap()
        let entry = app.descendants(matching: .any).matching(identifier: "tiflo.reader.presentation.settings").firstMatch
        guard reveal(app, entry) else { XCTFail("Reading mode settings missing: \(language)"); return }
        entry.tap()
        let selectors = app.descendants(matching: .any).matching(identifier: "tiflo.reader.presentation.mode")
        let mode = selectors.firstMatch
        guard reveal(app, mode) else { XCTFail("Reading mode selector missing: \(language)"); return }
        XCTAssertEqual(selectors.count, 1)
        XCTAssertEqual(mode.label, expected[0])
        // XCTest exposes visual descendants even when VoiceOver treats their
        // parent as one element. Count independent, on-screen repetitions,
        // rather than static text inside the identified menu row.
        let sameLabel = NSPredicate(format: "label == %@", expected[0])
        let texts = app.staticTexts.matching(sameLabel).allElementsBoundByIndex
        let controlFrame = mode.frame
        let visualChildren = mode.descendants(matching: .staticText)
            .matching(sameLabel).allElementsBoundByIndex
        let internalFrames = visualChildren.map(\.frame)
        let duplicates = texts.filter { element in
            guard element.exists, element.isHittable else { return false }
            let frame = element.frame
            // Exclude only the actual visual descendants of this one control.
            return !(controlFrame.contains(frame) && internalFrames.contains(frame))
        }
        let navTitles = app.navigationBars.staticTexts.matching(sameLabel)
            .allElementsBoundByIndex.filter { $0.exists && $0.isHittable }
        print("READING_MODE_HIERARCHY \(language): \(texts.map { "\($0.identifier):\($0.frame):hittable=\($0.isHittable)" })")
        print("READING_MODE_SELECTOR \(language): \(mode.debugDescription)")
        XCTAssertTrue(navTitles.isEmpty, "Repeated navigation title: \(language)\n\(app.debugDescription)")
        XCTAssertTrue(duplicates.isEmpty, "Independent duplicate reading mode text: \(language)\n\(app.debugDescription)")
        var observed: Set<String> = []
        let startingValue = mode.value as? String
        let options = Array(expected.dropFirst())
        for _ in options.indices {
            guard let value = mode.value as? String else { XCTFail("Missing reading mode value: \(language)"); return }
            observed.insert(value)
            if value == expected[3] {
                let help = app.descendants(matching: .any).matching(identifier: "tiflo.reader.braille.help").firstMatch
                if reveal(app, help) {
                    help.tap()
                    let close = app.alerts.buttons.matching(NSPredicate(format: "label == %@", self.expected("Cerrar", language))).firstMatch
                    XCTAssertTrue(close.waitForExistence(timeout: 10), "Braille help did not open: \(language)")
                    if close.exists { close.tap() }
                } else { XCTFail("Braille help missing: \(language)") }
                XCTAssertTrue(reveal(app, mode))
            }
            guard let value = mode.value as? String, let index = options.firstIndex(of: value) else {
                XCTFail("Unknown reading mode value")
                return
            }
            let nextValue = options[(index + 1) % options.count]
            mode.tap()
            let option = app.buttons.matching(NSPredicate(format: "label == %@", nextValue)).firstMatch
            guard option.waitForExistence(timeout: 10), option.isHittable else {
                XCTFail("Reading mode option not reachable: \(nextValue)")
                return
            }
            option.tap()
            XCTAssertEqual(mode.value as? String, nextValue)
        }
        XCTAssertEqual(observed, Set(expected.dropFirst()))
        XCTAssertEqual(mode.value as? String, startingValue)
    }

    private func audit(_ language: String, index: Int) {
        let app = XCUIApplication()
        launch(app, index: index)
        for key in roots {
            let item = app.descendants(matching: .any).matching(identifier: "tiflo.home." + key).firstMatch
            XCTAssertTrue(reveal(app, item), "Root missing: \(language) / \(key)")
            XCTAssertEqual(item.label, expected(key, language), "Wrong accessible label for \(key)")
        }
        launch(app, index: index)
        openRoot(app, key: "TifloLector", language: language)
        find(app, key: "Importar", language: language).tap()
        find(app, key: "Desde Archivos", language: language)
        find(app, key: "Carpeta completa desde Archivos", language: language)
        find(app, key: "Bibliotecas en línea", language: language).tap()
        find(app, key: "Proyecto Gutenberg", language: language)
        // Do not open the provider; this test does not send Gutenberg requests.

        launch(app, index: index)
        openRoot(app, key: "TifloLector", language: language)
        auditReadingMode(app, language: language)

        launch(app, index: index)
        openRoot(app, key: "Mi Música", language: language)
        find(app, key: "Organizar mi música", language: language)
        find(app, key: "Plataformas musicales", language: language)
        find(app, key: "Ajustes", language: language)
        find(app, key: "Organizar mi música", language: language).tap()
        find(app, key: "Nubes", language: language).tap()
        find(app, key: "Google Drive", language: language)
        find(app, key: "Dropbox", language: language)
        XCTAssertFalse(app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "OneDrive")).firstMatch.exists)

        launch(app, index: index)
        openRoot(app, key: "Recursos", language: language)
        for key in ["Leer después e historial", "Actualizar recursos", "Idioma de los recursos", "Categoría"] {
            find(app, key: key, language: language)
        }

        launch(app, index: index)
        openRoot(app, key: "Descargar desde un enlace", language: language)
        let instructions = app.descendants(matching: .any).matching(identifier: "tiflo.download.instructions").firstMatch
        XCTAssertTrue(instructions.waitForExistence(timeout: 20), "Missing download instructions")
        XCTAssertFalse(instructions.label.isEmpty)
        let address = app.textFields.firstMatch
        XCTAssertTrue(reveal(app, address), "Download address not reachable")
        // Do not paste, analyze or download anything.

        launch(app, index: index)
        openRoot(app, key: "Multicines Accesibles", language: language)
        for key in ["Buscar obras", "Mi colección personal", "Dónde ver una película", "Favoritos", "Historial de Multicines"] {
            find(app, key: key, language: language)
        }
        // The audit target starts without personal cinema content; these
        // menus must remain reachable even with no saved works.
        find(app, key: "Favoritos", language: language).tap()
        find(app, key: "No hay obras en favoritos.", language: language)
        app.navigationBars.buttons.firstMatch.tap()
        find(app, key: "Historial de Multicines", language: language).tap()
        find(app, key: "No hay obras en el historial.", language: language)
        app.navigationBars.buttons.firstMatch.tap()
        find(app, key: "Plataformas", language: language).tap()
        for key in ["Español", "Inglés", "Francés", "Portugués", "Italiano", "Alemán"] {
            find(app, key: key, language: language)
        }
        find(app, key: "Español", language: language).tap()
        find(app, key: "Universo Audesc", language: language).tap()
        find(app, key: "Español de España", language: language)
        find(app, key: "Español latino", language: language)
        find(app, key: "Información y agradecimientos", language: language)
        XCTAssertTrue(reveal(app, app.staticTexts.matching(identifier: "tiflo.cinema.audesc.info").firstMatch))
        app.navigationBars.buttons.firstMatch.tap()
        find(app, key: "Audiocinemateca", language: language).tap()
        find(app, key: "Entrar en Audiocinemateca", language: language)
        find(app, key: "Crear cuenta gratuita", language: language)
        find(app, key: "Información y agradecimientos", language: language)
        XCTAssertTrue(reveal(app, app.staticTexts.matching(identifier: "tiflo.cinema.audiocinemateca.info").firstMatch))

        launch(app, index: index)
        openRoot(app, key: "Vídeos", language: language)
        find(app, key: "Buscar en YouTube", language: language)
        find(app, key: "Vídeos del canal TifloAcosta", language: language)
        for key in ["Mis suscripciones de YouTube", "Canales seguidos sin cuenta Google",
                    "Novedades de mis canales", "Continuar viendo", "Ver después"] {
            find(app, key: key, language: language)
        }
        find(app, key: "Buscar en YouTube", language: language).tap()
        let searchField = app.textFields.matching(identifier: "tiflo.youtube.search.field").firstMatch
        XCTAssertTrue(searchField.waitForExistence(timeout: 20), app.debugDescription)
        XCTAssertTrue(reveal(app, searchField), "Search field not reachable")
        // SwiftUI exposes the empty field prompt as placeholderValue on some
        // iOS releases, and as label on others. Do not duplicate its spoken name.
        let prompt = expected("Buscar en todo YouTube", language)
        XCTAssertTrue(searchField.label == prompt || searchField.placeholderValue == prompt,
                      "Unexpected search field: label=\(searchField.label), placeholder=\(searchField.placeholderValue ?? "nil")")
        XCTAssertEqual(app.textFields.matching(identifier: "tiflo.youtube.search.field").count, 1)
        find(app, key: "Tipo de resultados", language: language)
        // Do not submit a search or sign into a third-party account.

        launch(app, index: index)
        openRoot(app, key: "Podcast", language: language)
        XCTAssertTrue(app.textFields["tiflo.podcast.directory.query"].isHittable,
                      "Podcast search should be visible on entry: \(language)")
        for key in ["Continuar escuchando", "Episodios descargados",
                    "Actualizar episodios", "Importar suscripciones OPML"] {
            find(app, key: key, language: language)
        }

        launch(app, index: index)
        openRoot(app, key: "Configuración", language: language)
        for key in ["Consultar y configurar atajos", "Revisar elementos pendientes", "Abrir contacto y redes", "Consultar privacidad y accesibilidad", "Comunicar incidencia de accesibilidad"] {
            find(app, key: key, language: language)
        }
        let manage = app.buttons.matching(identifier: "tiflo.settings.backups").firstMatch
        XCTAssertTrue(reveal(app, manage), "Backup entry not reachable")
        XCTAssertEqual(manage.label, expected("Gestionar copias de seguridad", language))
        manage.tap()
        let close = app.buttons.matching(identifier: "tiflo.backup.close").firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 30))
        let local = app.buttons.matching(identifier: "tiflo.backup.create.local").firstMatch
        XCTAssertTrue(reveal(app, local))
        XCTAssertEqual(local.label, expected("Crear copia local", language))
        let cloud = app.buttons.matching(identifier: "tiflo.backup.create.cloud").firstMatch
        XCTAssertTrue(reveal(app, cloud))
        XCTAssertEqual(cloud.label, expected("Crear copia en iCloud", language))
        let preferences = app.switches.matching(identifier: "tiflo.backup.select.preferences").firstMatch
        XCTAssertTrue(reveal(app, preferences))
        XCTAssertEqual(preferences.label, expected("Preferencias y favoritos", language))
        // Audit only: never enable automation or upload test content.
        find(app, key: "Copias automáticas", language: language)
        find(app, key: "Historial de copias", language: language)
        XCTAssertTrue(close.waitForExistence(timeout: 30))
        XCTAssertEqual(close.label, expected("Cerrar", language))
        // Initial iCloud lookup is cancelable and bounded by the UI operation.
        if !close.isEnabled {
            let progress = app.descendants(matching: .any).matching(identifier: "tiflo.backup.progress").firstMatch
            let gone = NSPredicate(format: "exists == false")
            let finished = XCTNSPredicateExpectation(predicate: gone, object: progress)
            XCTAssertEqual(XCTWaiter.wait(for: [finished], timeout: 40), .completed)
        }
        close.tap()
        print("LOCALIZATION_UI_NAVIGATION_PASS \(language)")
    }

    /// Exercises local creation, read-only preview, cancellation, explicit restore
    /// and relaunch in the simulator, without cloud upload or third-party media.
    func testLocalBackupCreationAndRestorePreview() {
        let app = XCUIApplication()
        launch(app, index: 0)
        openRoot(app, key: "Configuración", language: "es")
        let manage = app.buttons.matching(identifier: "tiflo.settings.backups").firstMatch
        XCTAssertTrue(reveal(app, manage))
        manage.tap()
        let close = app.buttons.matching(identifier: "tiflo.backup.close").firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 30))
        let enabled = XCTNSPredicateExpectation(predicate: NSPredicate(format: "enabled == true"), object: close)
        XCTAssertEqual(XCTWaiter.wait(for: [enabled], timeout: 45), .completed)

        // Back up only preferences, not any user-imported media or documents.
        for section in ["reader", "music", "cinema", "podcasts", "radio"] {
            let item = app.switches.matching(identifier: "tiflo.backup.select." + section).firstMatch
            XCTAssertTrue(reveal(app, item), section)
            // SwiftUI exposes the whole labelled row as a Switch. Tap the
            // actual trailing switch rather than the centre of its label.
            if item.value as? String == "1" {
                XCTAssertTrue(item.isEnabled, section)
                item.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
                let first = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", "0"), object: item)
                if XCTWaiter.wait(for: [first], timeout: 5) != .completed {
                    // A partially visible List row may report hittable while its
                    // trailing switch is clipped. Move the row into view and
                    // retry only if it still reports the original state.
                    app.swipeUp()
                    XCTAssertTrue(reveal(app, item), section)
                    if item.value as? String == "1" {
                        XCTAssertTrue(item.isEnabled, section)
                        item.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
                    }
                }
            }
            let off = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", "0"), object: item)
            XCTAssertEqual(XCTWaiter.wait(for: [off], timeout: 10), .completed, section + ": " + item.debugDescription)
            XCTAssertEqual(item.value as? String, "0", section)
        }
        let preferences = app.switches.matching(identifier: "tiflo.backup.select.preferences").firstMatch
        XCTAssertTrue(reveal(app, preferences))
        // The preferences row may be partially visible or its accessibility
        // value may not yet be populated after scrolling. Only toggle a
        // confirmed off state; never blindly toggle a selected section.
        app.swipeUp()
        XCTAssertTrue(reveal(app, preferences))
        let readable = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value IN %@", ["0", "1"]), object: preferences)
        XCTAssertEqual(XCTWaiter.wait(for: [readable], timeout: 15), .completed, preferences.debugDescription)
        if preferences.value as? String == "0" {
            XCTAssertTrue(preferences.isEnabled)
            preferences.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
            let first = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", "1"), object: preferences)
            if XCTWaiter.wait(for: [first], timeout: 5) != .completed {
                app.swipeUp()
                XCTAssertTrue(reveal(app, preferences))
                if preferences.value as? String == "0" {
                    XCTAssertTrue(preferences.isEnabled)
                    preferences.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
                }
            }
        }
        let on = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", "1"), object: preferences)
        XCTAssertEqual(XCTWaiter.wait(for: [on], timeout: 15), .completed, preferences.debugDescription)
        XCTAssertEqual(preferences.value as? String, "1")
        // Recheck all excluded sections before creating any backup.
        for section in ["reader", "music", "cinema", "podcasts", "radio"] {
            let item = app.switches.matching(identifier: "tiflo.backup.select." + section).firstMatch
            XCTAssertTrue(reveal(app, item), section)
            XCTAssertEqual(item.value as? String, "0", section + ": " + item.debugDescription)
        }
        let local = app.buttons.matching(identifier: "tiflo.backup.create.local").firstMatch
        XCTAssertTrue(reveal(app, local))
        XCTAssertTrue(local.isEnabled)
        local.tap()
        let created = app.staticTexts.matching(NSPredicate(format: "label == %@", "Copia local creada correctamente.")).firstMatch
        XCTAssertTrue(created.waitForExistence(timeout: 60))
        let idle = XCTNSPredicateExpectation(predicate: NSPredicate(format: "enabled == true"), object: close)
        XCTAssertEqual(XCTWaiter.wait(for: [idle], timeout: 45), .completed)

        let review = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "tiflo.backup.review.")).firstMatch
        XCTAssertTrue(reveal(app, review))
        XCTAssertTrue(review.isEnabled)
        review.tap()
        let reportStatus = app.staticTexts.matching(NSPredicate(format: "label == %@", "Informe preparado. Todavía no se han modificado los datos.")).firstMatch
        let idleAfterReview = XCTNSPredicateExpectation(predicate: NSPredicate(format: "enabled == true"), object: close)
        XCTAssertEqual(XCTWaiter.wait(for: [idleAfterReview], timeout: 60), .completed)
        guard reveal(app, reportStatus) else {
            let actualStatus = app.staticTexts.matching(identifier: "tiflo.backup.status").firstMatch
            XCTFail("Restore preview did not report success. Status: " + (actualStatus.exists ? actualStatus.label : "not exposed"))
            return
        }
        let explanation = app.staticTexts.matching(NSPredicate(format: "label == %@", "Todavía no se han modificado tus datos. Los elementos existentes se conservarán.")).firstMatch
        XCTAssertTrue(reveal(app, explanation))
        let confirm = app.buttons.matching(identifier: "tiflo.backup.restore.confirm").firstMatch
        XCTAssertTrue(reveal(app, confirm))
        XCTAssertTrue(confirm.isEnabled)
        XCTAssertFalse(app.buttons.matching(identifier: "tiflo.backup.create.local").firstMatch.exists)
        // Cancel the read-only preview. Never press the restore confirmation.
        let cancel = app.buttons.matching(identifier: "tiflo.backup.restore.cancel").firstMatch
        XCTAssertTrue(reveal(app, cancel))
        cancel.tap()
        XCTAssertFalse(confirm.exists)
        XCTAssertTrue(reveal(app, local))
        XCTAssertTrue(close.isEnabled)

        // Reopen the same immutable generation and actually commit the
        // preferences-only restoration. This is a disposable simulator
        // installation; no user files or cloud operations are involved.
        XCTAssertTrue(reveal(app, review))
        review.tap()
        let preparedAgain = XCTNSPredicateExpectation(predicate: NSPredicate(format: "enabled == true"), object: close)
        XCTAssertEqual(XCTWaiter.wait(for: [preparedAgain], timeout: 60), .completed)
        XCTAssertTrue(reveal(app, reportStatus))
        XCTAssertTrue(reveal(app, confirm))
        XCTAssertTrue(confirm.isEnabled)
        confirm.tap()
        let continueRestore = app.buttons.matching(NSPredicate(format: "label == %@", "Continuar")).firstMatch
        XCTAssertTrue(continueRestore.waitForExistence(timeout: 10), "Restore must require explicit confirmation")
        continueRestore.tap()
        let restored = app.staticTexts.matching(NSPredicate(format: "label == %@", "Restauración finalizada. Se han conservado los elementos existentes.")).firstMatch
        let idleAfterRestore = XCTNSPredicateExpectation(predicate: NSPredicate(format: "enabled == true"), object: close)
        XCTAssertEqual(XCTWaiter.wait(for: [idleAfterRestore], timeout: 60), .completed)
        XCTAssertTrue(reveal(app, restored), "Confirmed restore must report success")
        XCTAssertFalse(confirm.exists)
        XCTAssertTrue(reveal(app, local))
        close.tap()

        // Relaunch after commit: an uncleared recovery journal must not
        // leave this installation blocked or unable to reopen backups.
        launch(app, index: 0)
        openRoot(app, key: "Configuración", language: "es")
        XCTAssertTrue(reveal(app, manage))
        manage.tap()
        XCTAssertTrue(close.waitForExistence(timeout: 30))
        let idleAfterRelaunch = XCTNSPredicateExpectation(predicate: NSPredicate(format: "enabled == true"), object: close)
        XCTAssertEqual(XCTWaiter.wait(for: [idleAfterRelaunch], timeout: 45), .completed)
        XCTAssertTrue(reveal(app, local))
        XCTAssertTrue(reveal(app, review))
        XCTAssertTrue(review.isEnabled)
        close.tap()
    }

    // Regression: the home menu must expose successors without reopening
    // the app. XCUI scroll/tap is not a real VoiceOver flick.
    func testHomeNavigationBeyondDownloadLink() {
        let app = XCUIApplication()
        for index in 0..<6 {
            launch(app, index: index)
            let first = app.descendants(matching: .any).matching(identifier: "tiflo.home.Actualidad").firstMatch
            XCTAssertTrue(first.waitForExistence(timeout: 30))
            for key in roots {
                let matches = app.descendants(matching: .any).matching(identifier: "tiflo.home." + key)
                XCTAssertEqual(matches.count, 1, "Unique home element before scrolling: \(index) / \(key)")
            }
            for key in ["Descargar desde un enlace", "Favoritos", "Vídeos", "Podcast", "Configuración",
                        "Podcast", "Vídeos", "Favoritos", "Descargar desde un enlace"] {
                let row = app.descendants(matching: .any).matching(identifier: "tiflo.home." + key).firstMatch
                XCTAssertTrue(reveal(app, row), "Home successor unreachable: \(index) / \(key)")
                XCTAssertTrue(row.isEnabled)
            }
        }
    }

    func testBeta500204EngineAndLibraryNavigation() {
        let app = XCUIApplication()
        launch(app, index: 0)
        openRoot(app, key: "TifloLector", language: "es")
        let settings = app.descendants(matching: .any).matching(identifier: "tiflo.reader.settings").firstMatch
        guard reveal(app, settings) else { XCTFail("Reader settings missing"); return }
        settings.tap()
        let catalog = app.descendants(matching: .any).matching(identifier: "tiflo.reader.neural.catalog").firstMatch
        guard reveal(app, catalog) else { XCTFail("Neural catalog missing"); return }
        catalog.tap()
        let motorIDs = ["kokoro", "phonon-en", "supertonic3", "kitten-pico-es", "moss-nano", "magpie"]
        for id in motorIDs {
            XCTAssertTrue(reveal(app, app.buttons["tiflo.reader.neural.engine." + id]), "Engine button missing: " + id)
        }
        let kitten = app.buttons["tiflo.reader.neural.engine.kitten-pico-es"]
        guard reveal(app, kitten) else { return }
        kitten.tap()
        XCTAssertTrue(app.navigationBars["Kitten Pico ES"].waitForExistence(timeout: 10))
        XCTAssertFalse(app.buttons["tiflo.reader.neural.engine.magpie"].exists)
        XCTAssertFalse(app.staticTexts["NVIDIA MagpieTTS"].exists)
        find(app, key: "Idioma y variante", language: "es")
        app.navigationBars.buttons.firstMatch.tap()
        let magpie = app.buttons["tiflo.reader.neural.engine.magpie"]
        guard reveal(app, magpie) else { XCTFail("Could not return to engines"); return }
        magpie.tap()
        XCTAssertTrue(app.navigationBars["NVIDIA MagpieTTS"].waitForExistence(timeout: 10))
        XCTAssertFalse(app.staticTexts["Kitten Pico ES"].exists)
        XCTAssertFalse(app.buttons["tiflo.reader.neural.engine.kitten-pico-es"].exists)

        launch(app, index: 0)
        openRoot(app, key: "Mi Música", language: "es")
        let search = app.buttons["tiflo.music.library.search"]
        guard reveal(app, search) else { XCTFail("Library search missing"); return }
        XCTAssertEqual(search.label, "Buscar en mi biblioteca")
        XCTAssertFalse(app.searchFields.firstMatch.exists)
        search.tap()
        let dialog = app.alerts["Buscar en mi biblioteca"]
        XCTAssertTrue(dialog.waitForExistence(timeout: 10))
        let query = dialog.textFields.firstMatch
        XCTAssertTrue(query.exists)
        query.tap()
        query.typeText("fixture-500204")
        dialog.buttons["Buscar"].tap()
        let clear = app.buttons["Limpiar búsqueda"]
        XCTAssertTrue(reveal(app, clear))
        clear.tap()
        XCTAssertFalse(clear.exists)
        find(app, key: "Organizar mi música", language: "es").tap()
        XCTAssertFalse(search.exists)
    }

    func testSpanish() { audit("es", index: 0) }
    func testEnglish() { audit("en", index: 1) }
    func testPortuguese() { audit("pt", index: 2) }
    func testFrench() { audit("fr", index: 3) }
    func testItalian() { audit("it", index: 4) }
    func testGerman() { audit("de", index: 5) }
}
