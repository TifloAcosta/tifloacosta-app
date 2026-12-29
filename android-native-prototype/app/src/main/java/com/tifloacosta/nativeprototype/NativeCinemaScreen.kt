package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive

internal data class NativeCinemaSource(val id: String, val name: String, val languages: Set<String>,
    val url: String?, val account: Boolean, val territory: Boolean, val audio: Boolean)

internal object NativeCinemaDirectory {
    val sources = listOf(
        NativeCinemaSource("audesc-es", "Universo Audesc España", setOf("spain"), null, false, false, true),
        NativeCinemaSource("audesc-latino", "Universo Audesc Latino", setOf("latino"), null, false, false, true),
        NativeCinemaSource("audiocinemateca", "Audiocinemateca", setOf("spain", "latino"), "https://audiocinemateca.com/catalogo", true, false, true),
        NativeCinemaSource("mercosur-pt", "Mercosur Audiovisual", setOf("portuguese"), "https://play.mercosuraudiovisual.org/pt-br/recurso/ad-pt-pt-br/", false, true, false),
        NativeCinemaSource("tape-territory", "Tape Territory", setOf("english"), "https://tapeterritory.com/audio-described", false, false, false),
        NativeCinemaSource("movies-for-the-blind", "Movies for the Blind", setOf("english"), "https://moviesfortheblind.com/", false, false, true),
        NativeCinemaSource("cinema-accessibile", "Cinema Accessibile", setOf("italian"), "https://www.cinemaaccessibile.it/it/", false, false, false),
        NativeCinemaSource("rai-play-sound", "RaiPlay Sound", setOf("italian"), "https://www.raiplaysound.it/generi/audiodescrizioni-film-fiction-programmi-c31adf5d-25c7-459a-9081-66a669298a39.html", false, true, true),
        NativeCinemaSource("cineaudioteca", "Cineaudioteca Senza Barriere", setOf("italian"), "https://www.cineaudioteca.it/catalogo_lista.php", true, false, true),
        NativeCinemaSource("tela-brasil", "Tela Brasil", setOf("portuguese"), "https://telabrasil.cultura.gov.br/", true, true, false),
        NativeCinemaSource("rtp-play", "RTP Play", setOf("portuguese"), "https://acessibilidades.rtp.pt/audiodescricao/", false, true, false),
        NativeCinemaSource("nfb", "National Film Board of Canada", setOf("english"), "https://www.nfb.ca/explore-all-films/?accessibility=DV&language=en", false, true, false),
        NativeCinemaSource("pbs", "PBS", setOf("english"), "https://www.pbs.org/show/american-masters/collections/accessible-episodes/", false, true, false),
        NativeCinemaSource("abc", "ABC iview", setOf("english"), "https://iview.abc.net.au/shows/ad", false, true, false),
        NativeCinemaSource("nhb", "Norddeutsche Hörbücherei", setOf("german"), "https://norddeutsche-hoerbuecherei.de/hoerfilme.html", true, true, true),
        NativeCinemaSource("spcine", "Spcine Play", setOf("portuguese"), "https://www.spcineplay.com.br/", true, true, false),
        NativeCinemaSource("tubi", "Tubi (EE. UU.)", setOf("english"), "https://tubitv.com/category/audio_description", false, true, false),
        NativeCinemaSource("bbc-iplayer", "BBC iPlayer", setOf("english"), "https://www.bbc.co.uk/iplayer/categories/audio-described/featured", false, true, false),
        NativeCinemaSource("pluto", "Pluto TV (EE. UU.)", setOf("english"), "https://pluto.tv/us/category/1a9072ea-901f-415c-aca0-c4ce3264389f/", false, true, false),
        NativeCinemaSource("plex-ad", "Plex", setOf("english"), "https://watch.plex.tv/on-demand/category/descriptive-audio", false, true, false),
        NativeCinemaSource("play-suisse-de", "Play Suisse (DE)", setOf("german"), "https://www.playsuisse.ch/de/browse/genre/audio_description?audioDescriptionLanguageFilter=de", false, true, false),
        NativeCinemaSource("ami", "AMI-tv y AMI+", setOf("english"), "https://www.ami.ca/tv", false, true, false),
        NativeCinemaSource("ami-fr", "AMI-télé", setOf("french"), "https://www.amitele.ca/", false, true, false),
        NativeCinemaSource("ard", "ARD Mediathek, audiodescripción", setOf("german"), "https://www.ardmediathek.de/audiodeskription", false, true, false),
        NativeCinemaSource("arte", "ARTE (francés)", setOf("french"), "https://www.arte.tv/fr/videos/programmes-en-audiodescription/", false, true, false),
        NativeCinemaSource("arte-de", "ARTE (alemán)", setOf("german"), "https://www.arte.tv/de/videos/programme-mit-audiodeskription/", false, true, false)
    )
    val languages = listOf("spanish", "english", "french", "portuguese", "italian", "german")
    val nativeSearchIds = setOf("audesc-es", "audesc-latino", "tape-territory", "movies-for-the-blind", "arte")
    val searchLanguages = listOf("allLanguages", "spanish", "spain", "latino", "english", "french", "portuguese", "italian", "german")
    private fun matchesLanguage(source: NativeCinemaSource, language: String) = when (language) {
        "allLanguages" -> true
        "spanish" -> source.languages.any { it == "spain" || it == "latino" }
        else -> language in source.languages
    }
    fun searchable(language: String, kind: String = "allKinds") = sources.filter { source ->
        source.id in nativeSearchIds && matchesLanguage(source,language) &&
            NativeCinemaSearchRules.sourceSupports(source.id,kind)
    }
    fun externalSearchable(language: String, kind: String, arteChecked: Boolean) = sources.filter { source ->
        source.url != null && source.id !in setOf("audesc-es","audesc-latino","audiocinemateca","tape-territory","movies-for-the-blind") &&
            !(source.id == "arte" && arteChecked) && matchesLanguage(source,language) &&
            NativeCinemaSearchRules.sourceSupports(source.id,kind)
    }
    // Official specialized directories used by iOS 1.8; these links do not assert availability.
    val discovery = listOf(
        Triple("english", "Audio Description Project", "https://adp.acb.org/adp-search"),
        Triple("french", "Portail de l’audiodescription", "https://audiodescription.culture.gouv.fr/"),
        Triple("french", "freeFilms", "https://audiodescription.beta.gouv.fr/recherche?is_free=1"),
        Triple("german", "hörfilm.info", "https://hoerfilm.info/mediatheken.html"),
        Triple("italian", "CiecandoScherzando", "https://ciecandoscherzando.it/audiodescrizioni/")
    )
    fun forLanguage(language: String) = sources.filter {
        if (language == "spanish") it.languages.any { l -> l == "spain" || l == "latino" }
        else language in it.languages
    }
}

internal object NativeCinemaText {
    private val languages = listOf("es","en","fr","de","it","pt")
    private val rows = mapOf(
        "driveLimited" to listOf("Google Drive ha limitado temporalmente el acceso. Inténtalo más tarde.","Google Drive has temporarily limited access. Try again later.","Google Drive a temporairement limité l’accès. Réessayez plus tard.","Google Drive hat den Zugriff vorübergehend eingeschränkt. Versuche es später erneut.","Google Drive ha temporaneamente limitato l’accesso. Riprova più tardi.","O Google Drive limitou temporariamente o acesso. Tente novamente mais tarde."),
        "driveConfiguration" to listOf("El catálogo público de Google Drive necesita revisar su configuración.","The public Google Drive catalogue needs its configuration checked.","La configuration du catalogue public Google Drive doit être vérifiée.","Die Konfiguration des öffentlichen Google-Drive-Katalogs muss überprüft werden.","Occorre verificare la configurazione del catalogo pubblico di Google Drive.","É necessário verificar a configuração do catálogo público do Google Drive."),
        "drivePermission" to listOf("Google Drive no permite acceder a esta obra con los permisos publicados.","Google Drive does not allow access to this title with its published permissions.","Google Drive ne permet pas l’accès à cette œuvre avec les autorisations publiées.","Google Drive erlaubt den Zugriff auf diesen Titel mit den veröffentlichten Berechtigungen nicht.","Google Drive non consente l’accesso a quest’opera con le autorizzazioni pubblicate.","O Google Drive não permite o acesso a esta obra com as permissões publicadas."),
        "driveRemoved" to listOf("Esta obra ya no está disponible en el catálogo.","This title is no longer available in the catalogue.","Cette œuvre n’est plus disponible dans le catalogue.","Dieser Titel ist nicht mehr im Katalog verfügbar.","Quest’opera non è più disponibile nel catalogo.","Esta obra já não está disponível no catálogo."),
        "driveUnavailable" to listOf("No se ha podido contactar con Google Drive.","Could not contact Google Drive.","Impossible de contacter Google Drive.","Google Drive konnte nicht erreicht werden.","Impossibile contattare Google Drive.","Não foi possível contactar o Google Drive."),
        "history" to listOf("Historial de Multicines","Cinema history","Historique cinéma","Kinoverlauf","Cronologia cinema","Histórico de cinema"),
        "favorites" to listOf("Favoritos","Favorites","Favoris","Favoriten","Preferiti","Favoritos"),
        "addFavorite" to listOf("Añadir a favoritos","Add to favorites","Ajouter aux favoris","Zu Favoriten hinzufügen","Aggiungi ai preferiti","Adicionar aos favoritos"),
        "removeFavorite" to listOf("Quitar de favoritos","Remove favorite","Retirer des favoris","Favorit entfernen","Rimuovi dai preferiti","Remover dos favoritos"),
        "removeSaved" to listOf("Eliminar del historial","Remove from history","Retirer de l’historique","Aus Verlauf entfernen","Rimuovi dalla cronologia","Remover do histórico"),
        "resume" to listOf("Reanudar","Resume","Reprendre","Fortsetzen","Riprendi","Retomar"),
        "emptySaved" to listOf("No hay obras guardadas","No saved titles","Aucune œuvre enregistrée","Keine gespeicherten Titel","Nessun titolo salvato","Sem títulos guardados"),
        "title" to listOf("Multicines accesibles","Accessible cinema","Cinéma accessible","Barrierefreies Kino","Cinema accessibile","Cinema acessível"),
        "searchWorks" to listOf("Buscar obras","Search titles","Rechercher des œuvres","Werke suchen","Cerca opere","Pesquisar obras"),
        "discovery" to listOf("Dónde ver una película","Where to watch a film","Où voir un film","Wo kann ich einen Film sehen","Dove vedere un film","Onde ver um filme"),
        "allLanguages" to listOf("Todos los idiomas","All languages","Toutes les langues","Alle Sprachen","Tutte le lingue","Todos os idiomas"),
        "adLanguage" to listOf("Idioma de audiodescripción","Audio description language","Langue de l’audiodescription","Sprache der Audiodeskription","Lingua dell’audiodescrizione","Idioma da audiodescrição"),
        "searchScope" to listOf("Consulta los catálogos nativos disponibles. Audiocinemateca requiere acceso independiente; las demás plataformas se exploran en sus webs.","Searches available native catalogues. Audiocinemateca requires separate access; explore other platforms on their websites.","Consulte les catalogues natifs disponibles. Audiocinemateca nécessite un accès séparé ; les autres plateformes sont sur leurs sites.","Durchsucht verfügbare native Kataloge. Audiocinemateca erfordert einen separaten Zugang; weitere Plattformen sind auf ihren Websites verfügbar.","Cerca nei cataloghi nativi disponibili. Audiocinemateca richiede un accesso separato; esplora le altre piattaforme sui loro siti.","Pesquisa os catálogos nativos disponíveis. Audiocinemateca requer acesso separado; explore as outras plataformas nos seus sites."),
        "discoveryInfo" to listOf("Buscadores especializados. Comprueba en cada plataforma la disponibilidad y la audiodescripción de la obra.","Specialized directories. Check availability and audio description on each platform.","Annuaires spécialisés. Vérifiez la disponibilité et l’audiodescription sur chaque plateforme.","Spezialisierte Verzeichnisse. Prüfe Verfügbarkeit und Audiodeskription auf der jeweiligen Plattform.","Elenchi specializzati. Verifica disponibilità e audiodescrizione su ogni piattaforma.","Diretórios especializados. Verifique a disponibilidade e a audiodescrição em cada plataforma."),
        "freeFilms" to listOf("Películas gratuitas","Free films","Films gratuits","Kostenlose Filme","Film gratuiti","Filmes gratuitos"),
        "noDiscovery" to listOf("No hay buscadores especializados para este idioma.","No specialized directories for this language.","Aucun annuaire spécialisé pour cette langue.","Keine spezialisierten Verzeichnisse für diese Sprache.","Nessun elenco specializzato per questa lingua.","Sem diretórios especializados para este idioma."),
        "contentKind" to listOf("Tipo de contenido","Content type","Type de contenu","Inhaltstyp","Tipo di contenuto","Tipo de conteúdo"),
        "kindUnknown" to listOf("Tipo de contenido sin confirmar","Content type unconfirmed","Type de contenu non confirmé","Inhaltstyp nicht bestätigt","Tipo di contenuto non confermato","Tipo de conteúdo não confirmado"),
        "kindPartial" to listOf("Algunos resultados no tienen un tipo confirmado.","Some results have no confirmed type.","Certains résultats n’ont pas de type confirmé.","Bei einigen Ergebnissen ist der Typ nicht bestätigt.","Alcuni risultati non hanno un tipo confermato.","Alguns resultados não têm tipo confirmado."),
        "localUnfiltered" to listOf("Para buscar archivos personales sin metadatos de idioma o tipo, selecciona todos los idiomas y todos los contenidos.","To search personal files without language or type metadata, select all languages and all content.","Pour rechercher les fichiers personnels sans métadonnées de langue ou de type, sélectionnez toutes les langues et tous les contenus.","Wähle alle Sprachen und alle Inhalte, um persönliche Dateien ohne Sprach- oder Typmetadaten zu durchsuchen.","Per cercare file personali senza metadati di lingua o tipo, seleziona tutte le lingue e tutti i contenuti.","Para pesquisar ficheiros pessoais sem metadados de idioma ou tipo, selecione todos os idiomas e todos os conteúdos."),
        "noNativeCatalogues" to listOf("No hay catálogos de búsqueda automática para estos filtros. Consulta las plataformas externas disponibles.","No automatically searchable catalogues for these filters. Check available external platforms.","Aucun catalogue interrogeable automatiquement pour ces filtres. Consultez les plateformes externes disponibles.","Für diese Filter gibt es keine automatisch durchsuchbaren Kataloge. Prüfe verfügbare externe Plattformen.","Nessun catalogo ricercabile automaticamente per questi filtri. Consulta le piattaforme esterne disponibili.","Não há catálogos de pesquisa automática para estes filtros. Consulte as plataformas externas disponíveis."),
        "externalSearch" to listOf("Buscar en plataformas externas","Search external platforms","Rechercher sur les plateformes externes","Externe Plattformen durchsuchen","Cerca nelle piattaforme esterne","Pesquisar em plataformas externas"),
        "externalSearchInfo" to listOf("Estas búsquedas se abren en el navegador; al abrirlas se envía el título al buscador. No son resultados confirmados. Comprueba en la plataforma la audiodescripción, el tipo de contenido y la disponibilidad en tu país.","These searches open in your browser and send the title to the search engine when opened. Results are unconfirmed. Check audio description, content type and availability in your country on the platform.","Ces recherches s’ouvrent dans le navigateur et envoient le titre au moteur de recherche. Les résultats ne sont pas confirmés. Vérifiez l’audiodescription, le type et la disponibilité dans votre pays.","Diese Suchen öffnen den Browser und senden den Titel an die Suchmaschine. Ergebnisse sind unbestätigt. Prüfe Audiodeskription, Inhaltstyp und Verfügbarkeit in deinem Land.","Queste ricerche si aprono nel browser e inviano il titolo al motore di ricerca. I risultati non sono confermati. Verifica audiodescrizione, tipo e disponibilità nel tuo paese.","Estas pesquisas abrem no navegador e enviam o título ao motor de pesquisa. Os resultados não são confirmados. Verifique a audiodescrição, o tipo e a disponibilidade no seu país."),
        "externalAll" to listOf("Buscar en todas las webs de estas plataformas","Search all these platforms’ websites","Rechercher sur tous ces sites","Alle diese Plattform-Websites durchsuchen","Cerca in tutti questi siti","Pesquisar nos sites de todas estas plataformas"),
        "externalTitleSearch" to listOf("Buscar título en la web","Search title on the web","Rechercher le titre sur le web","Titel im Web suchen","Cerca titolo sul web","Pesquisar título na web"),
        "externalEmpty" to listOf("No hay plataformas externas para estos filtros.","No external platforms for these filters.","Aucune plateforme externe pour ces filtres.","Keine externen Plattformen für diese Filter.","Nessuna piattaforma esterna per questi filtri.","Sem plataformas externas para estes filtros."),
        "specialized" to listOf("Buscadores especializados","Specialized directories","Annuaires spécialisés","Spezialisierte Verzeichnisse","Elenchi specializzati","Diretórios especializados"),
        "platforms" to listOf("Plataformas","Platforms","Plateformes","Plattformen","Piattaforme","Plataformas"),
        "spanish" to listOf("Español","Spanish","Espagnol","Spanisch","Spagnolo","Espanhol"),
        "english" to listOf("Inglés","English","Anglais","Englisch","Inglese","Inglês"),
        "french" to listOf("Francés","French","Français","Französisch","Francese","Francês"),
        "german" to listOf("Alemán","German","Allemand","Deutsch","Tedesco","Alemão"),
        "italian" to listOf("Italiano","Italian","Italien","Italienisch","Italiano","Italiano"),
        "portuguese" to listOf("Portugués","Portuguese","Portugais","Portugiesisch","Portoghese","Português"),
        "spain" to listOf("Español de España","Spanish (Spain)","Espagnol d’Espagne","Spanisch (Spanien)","Spagnolo (Spagna)","Espanhol de Espanha"),
        "latino" to listOf("Español latino","Latin American Spanish","Espagnol latino-américain","Lateinamerikanisches Spanisch","Spagnolo latinoamericano","Espanhol latino-americano"),
        "open" to listOf("Abrir plataforma original","Open original platform","Ouvrir la plateforme d’origine","Originalplattform öffnen","Apri piattaforma originale","Abrir plataforma original"),
        "account" to listOf("Puede requerir una cuenta.","An account may be required.","Un compte peut être nécessaire.","Ein Konto kann erforderlich sein.","Potrebbe essere necessario un account.","Pode ser necessária uma conta."),
        "territory" to listOf("Disponibilidad según el país.","Availability depends on country.","Disponibilité selon le pays.","Verfügbarkeit je nach Land.","Disponibilità in base al paese.","Disponibilidade conforme o país."),
        "audio" to listOf("Contenido en audio.","Audio content.","Contenu audio.","Audioinhalte.","Contenuti audio.","Conteúdo áudio."),
        "video" to listOf("Audiodescripción según el título.","Audio description varies by title.","Audiodescription selon le titre.","Audiodeskription je nach Titel.","Audiodescrizione secondo il titolo.","Audiodescrição conforme o título."),
        "pending" to listOf("Catálogo nativo aún no disponible.","Native catalogue not yet available.","Catalogue natif pas encore disponible.","Nativer Katalog noch nicht verfügbar.","Catalogo nativo non ancora disponibile.","Catálogo nativo ainda indisponível."),
        "register" to listOf("Crear cuenta gratuita","Create free account","Créer un compte gratuit","Kostenloses Konto erstellen","Crea account gratuito","Criar conta gratuita"),
        "titleQuery" to listOf("Título de la obra","Title","Titre de l’œuvre","Titel des Werks","Titolo dell’opera","Título da obra"),
        "noWorks" to listOf("No se encontraron obras","No titles found","Aucune œuvre trouvée","Keine Titel gefunden","Nessun titolo trovato","Nenhuma obra encontrada"),
        "indexRootMismatch" to listOf("El catálogo publicado no coincide con la carpeta autorizada. No se puede verificar su acceso.","The published catalogue does not match the authorized folder. Access cannot be verified.","Le catalogue publié ne correspond pas au dossier autorisé. L’accès ne peut pas être vérifié.","Der veröffentlichte Katalog stimmt nicht mit dem autorisierten Ordner überein. Der Zugriff kann nicht verifiziert werden.","Il catalogo pubblicato non corrisponde alla cartella autorizzata. Non è possibile verificare l’accesso.","O catálogo publicado não corresponde à pasta autorizada. Não é possível verificar o acesso."),
        "noConfirmedResults" to listOf("No hay resultados confirmados. Actualiza el catálogo o inténtalo más tarde.","No confirmed results. Refresh the catalogue or try again later.","Aucun résultat confirmé. Actualisez le catalogue ou réessayez plus tard.","Keine bestätigten Ergebnisse. Aktualisiere den Katalog oder versuche es später erneut.","Nessun risultato confermato. Aggiorna il catalogo o riprova più tardi.","Sem resultados confirmados. Atualize o catálogo ou tente novamente mais tarde."),
        "refreshed" to listOf("Catálogo actualizado.","Catalogue refreshed.","Catalogue actualisé.","Katalog aktualisiert.","Catalogo aggiornato.","Catálogo atualizado."),
        "refresh" to listOf("Actualizar catálogo","Refresh catalogue","Actualiser le catalogue","Katalog aktualisieren","Aggiorna catalogo","Atualizar catálogo"),
        "allAudesc" to listOf("Buscar en España y Latino","Search Spain and Latin America","Rechercher en Espagne et Amérique latine","Spanien und Lateinamerika durchsuchen","Cerca in Spagna e America latina","Pesquisar Espanha e América Latina"),
        "partial" to listOf("Búsqueda incompleta: algún catálogo no está disponible.","Incomplete search: a catalogue is unavailable.","Recherche incomplète : un catalogue est indisponible.","Unvollständige Suche: Ein Katalog ist nicht verfügbar.","Ricerca incompleta: un catalogo non è disponibile.","Pesquisa incompleta: um catálogo não está disponível."),
        "resultCount" to listOf("Obras encontradas","Titles found","Œuvres trouvées","Gefundene Titel","Titoli trovati","Obras encontradas"),
        "cancelled" to listOf("Búsqueda cancelada","Search cancelled","Recherche annulée","Suche abgebrochen","Ricerca annullata","Pesquisa cancelada"),
        "browseLiveFolders" to listOf("Explorar carpeta de Google Drive","Browse Google Drive folder","Explorer le dossier Google Drive","Google-Drive-Ordner durchsuchen","Esplora cartella Google Drive","Explorar pasta do Google Drive"),
        "refreshFolder" to listOf("Actualizar esta carpeta","Refresh this folder","Actualiser ce dossier","Diesen Ordner aktualisieren","Aggiorna questa cartella","Atualizar esta pasta"),
        "liveFolderPartial" to listOf("Listado parcial. Algunos elementos o accesos directos no se han incluido. Consulta también el índice.","Partial listing. Some items or shortcuts were not included. Also check the index.","Liste partielle. Certains éléments ou raccourcis sont absents. Consultez aussi l’index.","Unvollständige Liste. Einige Elemente oder Verknüpfungen fehlen. Prüfe auch den Index.","Elenco parziale. Alcuni elementi o collegamenti non sono inclusi. Consulta anche l’indice.","Lista parcial. Alguns elementos ou atalhos não foram incluídos. Consulte também o índice."),
        "browseIndexFolders" to listOf("Explorar carpetas del índice","Browse indexed folders","Explorer les dossiers indexés","Indexierte Ordner durchsuchen","Esplora cartelle indicizzate","Explorar pastas indexadas"),
        "indexedFoldersInfo" to listOf("Carpetas del índice público. Actualiza el catálogo para consultar la versión publicada más reciente.","Public index folders. Refresh the catalogue for the latest published version.","Dossiers de l’index public. Actualisez le catalogue pour consulter la dernière version publiée.","Ordner des öffentlichen Index. Aktualisiere den Katalog für die neueste veröffentlichte Version.","Cartelle dell’indice pubblico. Aggiorna il catalogo per consultare l’ultima versione pubblicata.","Pastas do índice público. Atualize o catálogo para consultar a versão publicada mais recente."),
        "openFolder" to listOf("Abrir carpeta","Open folder","Ouvrir le dossier","Ordner öffnen","Apri cartella","Abrir pasta"),
        "parentFolder" to listOf("Volver a la carpeta anterior","Back to previous folder","Retour au dossier précédent","Zum vorherigen Ordner","Torna alla cartella precedente","Voltar à pasta anterior"),
        "searchCatalogue" to listOf("Buscar en el catálogo","Search catalogue","Rechercher dans le catalogue","Katalog durchsuchen","Cerca nel catalogo","Pesquisar no catálogo"),
        "stale" to listOf("Catálogo guardado; no se ha podido actualizar.","Saved catalogue; refresh failed.","Catalogue enregistré ; actualisation impossible.","Gespeicherter Katalog; Aktualisierung fehlgeschlagen.","Catalogo salvato; aggiornamento non riuscito.","Catálogo guardado; atualização falhou."),
        "more" to listOf("Cargar más","Load more","Afficher plus","Mehr laden","Carica altro","Carregar mais"),
        "unavailablePlayback" to listOf("Reproducción no disponible para esta obra.","Playback unavailable for this title.","Lecture indisponible pour cette œuvre.","Wiedergabe für diesen Titel nicht verfügbar.","Riproduzione non disponibile per questo titolo.","Reprodução indisponível para esta obra."),
        "metadataOnly" to listOf("Consulta de títulos. Reproducción nativa aún no disponible.","Title lookup. Native playback not yet available.","Recherche de titres. Lecture native pas encore disponible.","Titelsuche. Native Wiedergabe noch nicht verfügbar.","Ricerca titoli. Riproduzione nativa non ancora disponibile.","Pesquisa de títulos. Reprodução nativa ainda indisponível."),
        "signInCatalogue" to listOf("Acceder al catálogo","Access catalogue","Accéder au catalogue","Katalog öffnen","Accedi al catalogo","Aceder ao catálogo"),
        "username" to listOf("Usuario","Username","Identifiant","Benutzername","Nome utente","Utilizador"),
        "password" to listOf("Contraseña","Password","Mot de passe","Passwort","Password","Palavra-passe"),
        "denied" to listOf("Audiocinemateca no ha aceptado las credenciales.","Audiocinemateca rejected the credentials.","Audiocinemateca a refusé les identifiants.","Audiocinemateca hat die Zugangsdaten abgelehnt.","Audiocinemateca ha rifiutato le credenziali.","Audiocinemateca rejeitou as credenciais."),
        "signOut" to listOf("Cerrar sesión","Sign out","Se déconnecter","Abmelden","Esci","Terminar sessão"),
        "rememberAccount" to listOf("Recordar cuenta en este dispositivo","Remember account on this device","Mémoriser le compte sur cet appareil","Konto auf diesem Gerät speichern","Ricorda account su questo dispositivo","Guardar conta neste dispositivo"),
        "savedAccount" to listOf("Usar cuenta guardada","Use saved account","Utiliser le compte enregistré","Gespeichertes Konto verwenden","Usa account salvato","Usar conta guardada"),
        "forgetAccount" to listOf("Eliminar cuenta guardada","Remove saved account","Supprimer le compte enregistré","Gespeichertes Konto löschen","Elimina account salvato","Eliminar conta guardada"),
        "allKinds" to listOf("Todos los contenidos","All content","Tous les contenus","Alle Inhalte","Tutti i contenuti","Todos os conteúdos"),
        "peliculas" to listOf("Películas","Films","Films","Filme","Film","Filmes"),
        "series" to listOf("Series","Series","Séries","Serien","Serie","Séries"),
        "documentales" to listOf("Documentales","Documentaries","Documentaires","Dokumentationen","Documentari","Documentários"),
        "cortometrajes" to listOf("Cortometrajes","Short films","Courts métrages","Kurzfilme","Cortometraggi","Curtas-metragens"),
        "genre" to listOf("Género","Genre","Genre","Genre","Genere","Género"),
        "allGenres" to listOf("Todos los géneros","All genres","Tous les genres","Alle Genres","Tutti i generi","Todos os géneros"),
        "season" to listOf("Temporada","Season","Saison","Staffel","Stagione","Temporada"),
        "part" to listOf("Parte","Part","Partie","Teil","Parte","Parte"),
        "playbackLoading" to listOf("Cargando reproducción","Loading playback","Chargement de la lecture","Wiedergabe wird geladen","Caricamento riproduzione","A carregar reprodução"),
        "playbackPosition" to listOf("Posición","Position","Position","Position","Posizione","Posição"),
        "playbackDuration" to listOf("Duración","Duration","Durée","Dauer","Durata","Duração"),
        "playbackPause" to listOf("Pausar reproducción","Pause playback","Mettre en pause","Wiedergabe pausieren","Metti in pausa","Pausar reprodução"),
        "playbackResume" to listOf("Reanudar reproducción","Resume playback","Reprendre la lecture","Wiedergabe fortsetzen","Riprendi riproduzione","Retomar reprodução"),
        "playbackRetry" to listOf("Reintentar reproducción","Retry playback","Réessayer la lecture","Wiedergabe erneut versuchen","Riprova riproduzione","Tentar reproduzir novamente"),
        "playbackStop" to listOf("Detener reproducción","Stop playback","Arrêter la lecture","Wiedergabe stoppen","Ferma riproduzione","Parar reprodução"),
        "rewind" to listOf("Retroceder 30 segundos","Back 30 seconds","Reculer de 30 secondes","30 Sekunden zurück","Indietro di 30 secondi","Recuar 30 segundos"),
        "forward" to listOf("Avanzar 30 segundos","Forward 30 seconds","Avancer de 30 secondes","30 Sekunden vor","Avanti di 30 secondi","Avançar 30 segundos"),
        "externalTitle" to listOf("Abrir obra en plataforma original","Open title on original platform","Ouvrir sur la plateforme originale","Titel auf Originalplattform öffnen","Apri opera sulla piattaforma originale","Abrir obra na plataforma original"),
        "tapeCredit" to listOf("Audiodescripción de Tape Territory","Audio description by Tape Territory","Audiodescription par Tape Territory","Audiodeskription von Tape Territory","Audiodescrizione di Tape Territory","Audiodescrição de Tape Territory"),
        "thanks" to listOf("Agradecimientos","Acknowledgements","Remerciements","Danksagung","Ringraziamenti","Agradecimentos")
    )
    fun get(language: String, key: String) = rows.getValue(key)[languages.indexOf(language).takeIf { it >= 0 } ?: 0]
}

internal fun cinemaPlaybackError(language:String,stream:NativeStreamState):String {
    val key = when(stream.driveFailure) {
        NativeCinemaDrive.Failure.LIMITED -> "driveLimited"
        NativeCinemaDrive.Failure.CONFIGURATION -> "driveConfiguration"
        NativeCinemaDrive.Failure.PERMISSION -> "drivePermission"
        NativeCinemaDrive.Failure.REMOVED -> "driveRemoved"
        NativeCinemaDrive.Failure.UNAVAILABLE -> "driveUnavailable"
        null -> return NativeMusicText.get(language,"error")
    }
    return NativeCinemaText.get(language,key)
}

@Composable
internal fun NativeCinemaVideoSurface(stream: NativeStreamState) {
    if (!stream.cinema || stream.videoWidth <= 0 || stream.videoHeight <= 0) return
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { context ->
            android.view.SurfaceView(context).apply {
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                holder.addCallback(object : android.view.SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                        NativeStreamPlaybackService.attachCinemaSurface(holder.surface)
                    }
                    override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) {
                        NativeStreamPlaybackService.attachCinemaSurface(holder.surface)
                    }
                    override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
                        NativeStreamPlaybackService.detachCinemaSurface(holder.surface)
                    }
                })
            }
        },
        modifier = Modifier.fillMaxWidth().aspectRatio((stream.videoWidth.toFloat()/stream.videoHeight).coerceIn(0.5f,3f))
    )
    NativeVideoSubtitleControls(mediaKey=stream.url,positionMs=stream.position.toLong(),
        playing=stream.playing,language=LocalNativeUiLanguage.current,stream=stream)
}

@Composable
internal fun NativeCinemaScreen(language: String, onBack: () -> Unit) {
    val context = LocalContext.current
    fun t(key: String) = NativeCinemaText.get(language,key)
    var page by rememberSaveable { mutableStateOf("home") }
    var selectedLanguage by rememberSaveable { mutableStateOf("") }
    var selectedSource by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var discoveryLanguage by rememberSaveable { mutableStateOf("allLanguages") }
    var discoveryMenu by remember { mutableStateOf(false) }
    var globalQuery by rememberSaveable { mutableStateOf("") }
    var globalLanguage by rememberSaveable { mutableStateOf("allLanguages") }
    var globalKind by rememberSaveable { mutableStateOf("allKinds") }
    val activeStream by NativeStreamPlaybackService.state.collectAsState()
    val source = NativeCinemaDirectory.sources.firstOrNull { it.id == selectedSource }
    fun back() {
        status = ""
        when (page) {
            "catalogue", "indexedFolders", "liveFolders", "audiocinemateca", "international" -> page = "source"
            "audescSearch" -> page = "audesc"
            "source" -> { selectedSource = ""; page = if (selectedLanguage == "spanish" && source?.id?.startsWith("audesc-") == true) "audesc" else "language" }
            "audesc" -> page = "language"
            "language" -> { selectedLanguage = ""; page = "platforms" }
            "searchAccount" -> page = "globalSearch"
            "platforms", "history", "favorites", "globalSearch", "discovery" -> page = "home"
            else -> onBack()
        }
    }
    fun open(url: String) {
        try {
            val uri = Uri.parse(url)
            require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null)
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) { status = NativeMusicText.get(language,"error") }
    }
    BackHandler { back() }
    if (page == "catalogue" && source != null) {
        NativeCinemaIndexScreen(listOf(source), language) { page = "source" }
        return
    }
    if (page == "liveFolders" && source != null) {
        NativeCinemaLiveFolderScreen(source, language) { page = "source" }
        return
    }
    if (page == "indexedFolders" && source != null) {
        NativeCinemaIndexScreen(listOf(source), language, browseFolders = true) { page = "source" }
        return
    }
    if (page == "international" && source != null) {
        NativeCinemaInternationalScreen(source,language) { page="source" }
        return
    }
    if (page == "audiocinemateca") {
        NativeAudiocinematecaScreen(language) { page = "source" }
        return
    }
    if (page == "globalSearch" || page == "searchAccount") {
        NativeCinemaIndexScreen(NativeCinemaDirectory.searchable("allLanguages"), language,
            globalSearch = true, initialQuery = globalQuery, initialLanguage = globalLanguage, initialKind = globalKind,
            accountSearchOpen = page == "searchAccount", onAccountBack = { page = "globalSearch" },
            onAccountSearch = { query, lang, kind ->
                globalQuery = query; globalLanguage = lang; globalKind = kind; page = "searchAccount"
            }) { page = "home" }
        return
    }
    if (page == "audescSearch") {
        NativeCinemaIndexScreen(NativeCinemaDirectory.sources.filter { it.id.startsWith("audesc-") }, language) { page = "audesc" }
        return
    }
    if(page=="personal" || page=="offlinePersonal"){
        NativeCinemaPersonalScreen(language,offlineOnly=page=="offlinePersonal"){page="home"}
        return
    }
    if(page=="history" || page=="favorites"){
        NativeCinemaSavedScreen(language,page=="favorites"){page="home"}
        return
    }
    Scaffold { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                TextButton(onClick = { back() }) { Text(NativeUiText.get(language,"back")) }
                Text(when(page) {
                    "platforms" -> t("platforms")
                    "discovery" -> t("discovery")
                    "language" -> t(selectedLanguage)
                    "audesc" -> "Universo Audesc"
                    "source" -> source?.name ?: t("title")
                    else -> t("title")
                }, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            }
            when(page) {
                "home" -> {
                    if (activeStream.cinema) item { NativeCinemaVideoSurface(activeStream); NativeStreamTransport() }
                    item { NativeHomeDestinationRow(t("searchWorks")) { globalQuery = ""; globalLanguage = "allLanguages"; globalKind = "allKinds"; page = "globalSearch" }; NativeHomeMenuDivider() }
                    item { NativeHomeDestinationRow(t("favorites")) { page = "favorites" }; NativeHomeMenuDivider() }
                    item { NativeHomeDestinationRow(t("platforms")) { page = "platforms" }; NativeHomeMenuDivider() }
                    item { NativeHomeDestinationRow(nativeCinemaPersonalText(language,0)) { page = "personal" }; NativeHomeMenuDivider() }
                    item { NativeHomeDestinationRow(nativeCinemaPersonalText(language,1)) { page = "offlinePersonal" }; NativeHomeMenuDivider() }
                    item { NativeHomeDestinationRow(t("history")) { page = "history" }; NativeHomeMenuDivider() }
                    item { NativeHomeDestinationRow(t("discovery")) { discoveryLanguage = "allLanguages"; page = "discovery" } }
                }
                "discovery" -> {
                    item {
                        Text(t("discoveryInfo"))
                        OutlinedButton(onClick = { discoveryMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(t("adLanguage") + ": " + t(discoveryLanguage))
                        }
                        if (discoveryMenu) AlertDialog(
                            onDismissRequest = { discoveryMenu = false },
                            title = { Text(t("adLanguage")) },
                            text = {
                                Column(Modifier.heightIn(max = 360.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                                    (listOf("allLanguages") + NativeCinemaDirectory.languages).forEach { lang ->
                                        TextButton(onClick = { discoveryLanguage = lang; discoveryMenu = false },
                                            modifier = Modifier.fillMaxWidth().semantics { selected = discoveryLanguage == lang }) { Text(t(lang)) }
                                    }
                                }
                            },
                            confirmButton = { TextButton(onClick = { discoveryMenu = false }) { Text(NativeMusicText.get(language,"cancel")) } }
                        )
                    }
                    val directories = NativeCinemaDirectory.discovery.filter { discoveryLanguage == "allLanguages" || it.first == discoveryLanguage }
                    if (directories.isEmpty()) item { Text(t("noDiscovery")) }
                    items(directories, key = { it.third }) { directory ->
                        NativeHomeDestinationRow(if (directory.second == "freeFilms") t("freeFilms") else directory.second) { open(directory.third) }
                    }
                }
                "platforms" -> items(NativeCinemaDirectory.languages, key = { it }) { lang ->
                    OutlinedButton(onClick = { selectedLanguage = lang; page = "language" }, modifier = Modifier.fillMaxWidth()) { Text(t(lang)) }
                }
                "language" -> {
                    if (selectedLanguage == "spanish") item {
                        OutlinedButton(onClick = { page = "audesc" }, modifier = Modifier.fillMaxWidth()) { Text("Universo Audesc") }
                    }
                    items(NativeCinemaDirectory.forLanguage(selectedLanguage).filterNot { it.id.startsWith("audesc-") }, key = { it.id }) { row ->
                        OutlinedButton(onClick = { selectedSource = row.id; page = "source" }, modifier = Modifier.fillMaxWidth()) { Text(row.name) }
                    }
                }
                "audesc" -> {
                    item { Button(onClick = { page = "audescSearch" }, modifier = Modifier.fillMaxWidth()) { Text(t("allAudesc")) } }
                    items(NativeCinemaDirectory.sources.filter { it.id.startsWith("audesc-") }, key = { it.id }) { row ->
                        OutlinedButton(onClick = { selectedSource = row.id; page = "source" }, modifier = Modifier.fillMaxWidth()) { Text(t(row.languages.first())) }
                    }
                }
                "source" -> if (source != null) {
                    item {
                        Text(if (source.audio) t("audio") else t("video"))
                        if (source.account) Text(t("account"))
                        if (source.territory) Text(t("territory"))
                        if (source.id.startsWith("audesc-")) {
                            Text(t("thanks") + ": Alfredo Amate")
                            Button(onClick = { page = "catalogue" }, modifier = Modifier.fillMaxWidth()) { Text(t("searchCatalogue")) }
                            OutlinedButton(onClick = { page = "liveFolders" }, modifier = Modifier.fillMaxWidth()) { Text(t("browseLiveFolders")) }
                            OutlinedButton(onClick = { page = "indexedFolders" }, modifier = Modifier.fillMaxWidth()) { Text(t("browseIndexFolders")) }
                        } else {
                            if(source.id in setOf("tape-territory","movies-for-the-blind","arte")) Button(onClick={page="international"},modifier=Modifier.fillMaxWidth()) {Text(t("searchCatalogue"))}
                            source.url?.let { url -> Button(onClick = { open(url) }, modifier = Modifier.fillMaxWidth()) { Text(t("open")) } }
                            if (source.id == "audiocinemateca") {
                                Text(t("thanks") + ": José Manuel Delicado")
                                Button(onClick = { page = "audiocinemateca" }, modifier = Modifier.fillMaxWidth()) { Text(t("signInCatalogue")) }
                                OutlinedButton(onClick = { open("https://audiocinemateca.com/usuario/register") }, modifier = Modifier.fillMaxWidth()) { Text(t("register")) }
                            }
                        }
                    }
                }
            }
            if (page != "home" && activeStream.cinema) item { NativeCinemaVideoSurface(activeStream); NativeStreamTransport() }
            if (status.isNotBlank()) item { Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
    }
}

@Composable
private fun NativeCinemaLiveFolderScreen(source: NativeCinemaSource, language: String, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    fun t(key: String) = NativeCinemaText.get(language,key)
    fun m(key: String) = NativeMusicText.get(language,key)
    var path by remember { mutableStateOf(emptyList<NativeCinemaIndexedFolder>()) }
    var folders by remember { mutableStateOf(emptyList<NativeCinemaIndexedFolder>()) }
    var titles by remember { mutableStateOf(emptyList<NativeCinemaHit>()) }
    var cursor by remember { mutableStateOf<String?>(null) }
    var seenCursors by remember { mutableStateOf(emptySet<String>()) }
    var incomplete by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val stream by NativeStreamPlaybackService.state.collectAsState()
    val savedRevision by NativeCinemaSaved.revision.collectAsState()
    val favorites = remember(savedRevision) { NativeCinemaSaved.entries(context,true).map { it.key }.toSet() }

    fun load(reset: Boolean) {
        if (job != null || (!reset && cursor == null)) return
        val currentPath = path
        val token = if (reset) null else cursor
        if (reset) {
            folders = emptyList(); titles = emptyList(); cursor = null
            seenCursors = emptySet(); incomplete = false; completed = false
        }
        status = m("loading")
        job = scope.launch {
            try {
                val page = NativeCinemaDrive.listPublicFolder(context,source.id,currentPath,token)
                ensureActive()
                val next = page.nextCursor
                if (next != null && next in seenCursors) {
                    cursor = null; incomplete = true
                } else {
                    cursor = next
                    if (next != null) seenCursors = seenCursors + next
                }
                folders = (folders + page.listing.folders).distinctBy { it.id }
                titles = (titles + page.listing.titles).distinctBy { it.id }
                incomplete = incomplete || page.incomplete
                completed = true
                status = ""
            } catch (e: kotlinx.coroutines.CancellationException) {
                status = t("cancelled"); throw e
            } catch (e: NativeCinemaDrive.HttpFailure) {
                status = t(when(e.kind) {
                    NativeCinemaDrive.Failure.LIMITED -> "driveLimited"
                    NativeCinemaDrive.Failure.CONFIGURATION -> "driveConfiguration"
                    NativeCinemaDrive.Failure.PERMISSION -> "drivePermission"
                    NativeCinemaDrive.Failure.REMOVED -> "driveRemoved"
                    NativeCinemaDrive.Failure.UNAVAILABLE -> "driveUnavailable"
                })
            } catch (_: Exception) {
                status = t("driveUnavailable")
            } finally { job = null }
        }
    }

    fun back() {
        if (path.isEmpty()) onBack()
        else if (job == null) { path = path.dropLast(1); load(true) }
    }

    LaunchedEffect(source.id) { load(true) }
    BackHandler { back() }
    Scaffold { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                TextButton(onClick={ back() },enabled=path.isEmpty() || job==null) { Text(NativeUiText.get(language,"back")) }
                Text(source.name,style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
                if (path.isNotEmpty()) {
                    Text(path.joinToString(" / ") { it.name },modifier=Modifier.semantics { heading() })
                    TextButton(onClick={ back() },enabled=job==null) { Text(t("parentFolder")) }
                }
                OutlinedButton(onClick={ load(true) },enabled=job==null,modifier=Modifier.fillMaxWidth()) { Text(t("refreshFolder")) }
                if(job!=null) TextButton(onClick={ job?.cancel() }) { Text(m("cancel")) }
                if(status.isNotBlank()) Text(status,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                if(incomplete) Text(t("liveFolderPartial"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                if(completed && cursor==null && folders.isEmpty() && titles.isEmpty()) Text(t(if(incomplete) "noConfirmedResults" else "noWorks"))
                if(stream.cinema) {
                    NativeCinemaVideoSurface(stream)
                    NativeStreamTransport()
                }
            }
            items(folders,key={"folder:"+it.id}) { folder ->
                val label=t("openFolder")+": "+folder.name
                OutlinedButton(onClick={ path=path+folder; load(true) },enabled=job==null,modifier=Modifier.fillMaxWidth().semantics { contentDescription=label }) { Text(label) }
            }
            items(titles,key={"title:"+it.id}) { hit ->
                Column {
                    Text(hit.name,modifier=Modifier.semantics { heading() })
                    val playLabel=NativePodcastStrings.get(language,"play")+": "+hit.name
                    Button(onClick={
                        try {
                            val config=NativeCinemaDrive.config(context) ?: error("configuration")
                            val root=NativeCinemaDrive.approvedRoot(context,source.id) ?: error("root")
                            NativeStreamPlaybackService.startDriveCinema(context,config,hit,root)
                        } catch (_: Exception) { status=t("driveConfiguration") }
                    },modifier=Modifier.fillMaxWidth().semantics { contentDescription=playLabel }) { Text(playLabel) }
                    val favoriteLabel=t(if(NativeCinemaSaved.driveKey(hit) in favorites) "removeFavorite" else "addFavorite")+": "+hit.name
                    OutlinedButton(onClick={ NativeCinemaSaved.toggle(context,hit) },modifier=Modifier.fillMaxWidth().semantics { contentDescription=favoriteLabel }) { Text(favoriteLabel) }
                }
            }
            if(cursor!=null) item { Button(onClick={ load(false) },enabled=job==null) { Text(t("more")) } }
        }
    }
}

@Composable
private fun NativeCinemaIndexScreen(sources: List<NativeCinemaSource>, language: String, browseFolders: Boolean = false,
    globalSearch: Boolean = false, initialQuery: String = "", initialLanguage: String = "allLanguages",
    initialKind: String = "allKinds", accountSearchOpen: Boolean = false, onAccountBack: () -> Unit = {},
    onAccountSearch: ((String, String, String) -> Unit)? = null, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    fun t(key: String) = NativeCinemaText.get(language,key)
    fun m(key: String) = NativeMusicText.get(language,key)
    var query by rememberSaveable(sources.joinToString { it.id }) { mutableStateOf(initialQuery) }
    var searchLanguage by rememberSaveable { mutableStateOf(initialLanguage) }
    var searchKind by rememberSaveable { mutableStateOf(initialKind) }
    var languageMenu by remember { mutableStateOf(false) }
    var kindMenu by remember { mutableStateOf(false) }
    var externalSearchOpen by rememberSaveable { mutableStateOf(false) }
    var arteChecked by remember { mutableStateOf(false) }
    var kindPartial by remember { mutableStateOf(false) }
    val searchSources = if (globalSearch) NativeCinemaDirectory.searchable(searchLanguage,searchKind) else sources
    var internationalHits by remember { mutableStateOf(emptyList<Pair<NativeCinemaSource, NativeInternationalWork>>()) }
    var personalHits by remember { mutableStateOf(emptyList<NativeCinemaPersonalItem>()) }
    val driveConfig = remember { runCatching { NativeCinemaDrive.config(context) }.getOrNull() }
    val stream by NativeStreamPlaybackService.state.collectAsState()
    val savedRevision by NativeCinemaSaved.revision.collectAsState()
    val favoriteKeys=remember(savedRevision){NativeCinemaSaved.entries(context,true).map{it.key}.toSet()}
    var hits by remember { mutableStateOf(emptyList<NativeCinemaHit>()) }
    var folderPath by remember { mutableStateOf(emptyList<NativeCinemaIndexedFolder>()) }
    val listing = remember(hits, folderPath, browseFolders) {
        if (browseFolders) nativeCinemaFolderListing(hits, folderPath.map { it.id }) else NativeCinemaFolderListing(emptyList(), hits)
    }
    var count by remember { mutableIntStateOf(30) }
    val listState = rememberLazyListState()
    fun backFromFolder() {
        if (accountSearchOpen) onAccountBack()
        else if (externalSearchOpen) externalSearchOpen = false
        else if (browseFolders && folderPath.isNotEmpty()) { folderPath = folderPath.dropLast(1); count = 30 } else onBack()
    }
    var status by remember { mutableStateOf("") }
    var stale by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf(false) }
    var mismatchedSources by remember { mutableStateOf(emptyList<String>()) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun clearResults() {
        hits = emptyList(); internationalHits = emptyList(); personalHits = emptyList()
        status = ""; stale = false; partial = false; mismatchedSources = emptyList()
        arteChecked = false; kindPartial = false; count = 30
    }
    fun search(refresh: Boolean) {
        if (job != null || (!refresh && !browseFolders && query.isBlank())) return
        val phrase = query.trim()
        clearResults()
        status = m("loading")
        job = scope.launch {
            try {
                var successes = 0
                if (globalSearch && searchLanguage == "allLanguages" && searchKind == "allKinds" && phrase.isNotBlank()) {
                    try {
                        personalHits = withContext(Dispatchers.IO) {
                            NativeCinemaPersonal.snapshot(context).items.filter {
                                it.title.contains(phrase, ignoreCase = true) && NativeCinemaPersonal.file(context,it) != null
                            }
                        }
                        successes++
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { partial = true }
                }
                for ((index, source) in searchSources.withIndex()) {
                    status = m("loading") + " " + (index + 1) + " / " + searchSources.size
                    try {
                        if (source.id.startsWith("audesc-")) {
                            val snapshot = NativeCinemaIndex.load(context,source.id,refresh)
                            val found = if (browseFolders) snapshot.hits else withContext(Dispatchers.Default) { NativeCinemaIndex.search(snapshot,phrase) }
                            val filtered = if (!globalSearch || searchKind == "allKinds") found to false else withContext(Dispatchers.Default) {
                                val classified = found.map { it to NativeCinemaSearchRules.driveKind(it.folders) }
                                classified.filter { NativeCinemaSearchRules.permitsKind(searchKind,it.second) }.map { it.first } to
                                    classified.any { it.second == null }
                            }
                            kindPartial = kindPartial || filtered.second
                            hits = hits + filtered.first
                            stale = stale || snapshot.stale
                        } else {
                            val catalogue = NativeCinemaInternational.load(source.id)
                            val found = withContext(Dispatchers.Default) {
                                catalogue.filter { NativeCinemaInternational.matches(it,phrase) &&
                                    NativeCinemaSearchRules.permitsKind(searchKind,it.kind) }
                            }
                            if (globalSearch && searchKind != "allKinds" && found.any { it.kind == null }) kindPartial = true
                            internationalHits = internationalHits + found.map { source to it }
                            if (source.id == "arte") arteChecked = true
                        }
                        successes++
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: NativeCinemaIndexRootMismatch) { partial = true; mismatchedSources = mismatchedSources + source.name }
                    catch (_: Exception) { partial = true }
                }
                status = when {
                    globalSearch && searchSources.isEmpty() && successes == 0 -> t("noNativeCatalogues")
                    successes == 0 -> m("error")
                    browseFolders -> if (partial || stale) "" else if (refresh) t("refreshed") else ""
                    phrase.isBlank() -> if (partial || stale) "" else t("refreshed")
                    hits.isEmpty() && internationalHits.isEmpty() && personalHits.isEmpty() -> t(if(partial || stale) "noConfirmedResults" else "noWorks")
                    else -> t("resultCount") + ": " + (hits.size + internationalHits.size + personalHits.size)
                }

            } catch (e: kotlinx.coroutines.CancellationException) { status = t("cancelled"); throw e }
            catch (_: Exception) { status = m("error") }
            finally { job = null }
        }
    }
    LaunchedEffect(browseFolders) { if (browseFolders) search(false) }
    BackHandler { backFromFolder() }
    if (accountSearchOpen) {
        // Keep this search's results, pagination and scroll in composition.
        NativeAudiocinematecaScreen(language, initialQuery = query, initialCategory = searchKind,
            initialAudioLanguage = searchLanguage, onBack = onAccountBack)
        return
    }
    if (externalSearchOpen) {
        NativeCinemaExternalSearchScreen(language, query, searchLanguage, searchKind, arteChecked) { externalSearchOpen = false }
        return
    }
    Scaffold { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp), state = listState,
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                TextButton(onClick={ backFromFolder() }) { Text(NativeUiText.get(language,"back")) }
                Text(if(globalSearch) t("searchWorks") else sources.singleOrNull()?.name ?: "Universo Audesc",style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
                if(driveConfig==null && searchSources.any { it.id.startsWith("audesc-") }) Text(t("driveConfiguration"))
                if (!browseFolders) OutlinedTextField(query, { if(query != it) { query=it; clearResults() } },
                    label = { Text(t("titleQuery")) }, singleLine = true, enabled = job == null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search(false) }), modifier = Modifier.fillMaxWidth())
                if (globalSearch) {
                    Text(t("searchScope"))
                    OutlinedButton(onClick = { languageMenu = true }, enabled = job == null, modifier = Modifier.fillMaxWidth()) { Text(t("adLanguage") + ": " + t(searchLanguage)) }
                    if (languageMenu) AlertDialog(onDismissRequest = { languageMenu = false }, title = { Text(t("adLanguage")) },
                        text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                            NativeCinemaDirectory.searchLanguages.forEach { lang ->
                                TextButton(onClick = {
                                    searchLanguage = lang; languageMenu = false
                                    clearResults()
                                }, modifier = Modifier.fillMaxWidth().semantics { selected = searchLanguage == lang }) { Text(t(lang)) }
                            }
                        } }, confirmButton = { TextButton(onClick = { languageMenu = false }) { Text(m("cancel")) } })
                    OutlinedButton(onClick = { kindMenu = true }, enabled = job == null, modifier = Modifier.fillMaxWidth()) { Text(t("contentKind") + ": " + t(searchKind)) }
                    if (kindMenu) AlertDialog(onDismissRequest = { kindMenu = false }, title = { Text(t("contentKind")) },
                        text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                            NativeCinemaSearchRules.kinds.forEach { kind ->
                                TextButton(onClick = { searchKind = kind; kindMenu = false; clearResults() },
                                    modifier = Modifier.fillMaxWidth().semantics { selected = searchKind == kind }) { Text(t(kind)) }
                            }
                        } }, confirmButton = { TextButton(onClick = { kindMenu = false }) { Text(m("cancel")) } })
                    if (searchLanguage != "allLanguages" || searchKind != "allKinds") Text(t("localUnfiltered"))
                }
                if(stream.cinema) {
                    NativeCinemaVideoSurface(stream)
                    NativeStreamTransport()
                }
                if (browseFolders) {
                    Text(t("indexedFoldersInfo"))
                    if (folderPath.isNotEmpty()) {
                        Text(folderPath.joinToString(" / ") { it.name }, modifier=Modifier.semantics { heading() })
                        TextButton(onClick={ backFromFolder() }) { Text(t("parentFolder")) }
                    }
                } else {
                    Button(onClick={ search(false) },enabled=job==null && query.isNotBlank(),modifier=Modifier.fillMaxWidth()) { Text(t(if(globalSearch) "searchWorks" else "searchCatalogue")) }
                    if(globalSearch && searchLanguage in setOf("allLanguages","spanish","spain","latino") && query.isNotBlank() && onAccountSearch != null) {
                        OutlinedButton(onClick={ onAccountSearch(query.trim(),searchLanguage,searchKind) },enabled=job==null,modifier=Modifier.fillMaxWidth()) { Text("Audiocinemateca: " + t("signInCatalogue")) }
                    }
                    if (globalSearch && query.isNotBlank()) OutlinedButton(
                        onClick = { externalSearchOpen = true }, enabled = job == null, modifier = Modifier.fillMaxWidth()
                    ) { Text(t("externalSearch")) }
                }
                OutlinedButton(onClick={ search(true) },enabled=job==null && (!globalSearch || query.isNotBlank()),modifier=Modifier.fillMaxWidth().semantics { contentDescription = t("refresh") }) { Text(t("refresh")) }
                if(job!=null) TextButton(onClick={ job?.cancel() }) { Text(m("cancel")) }
                if(status.isNotBlank()) Text(status,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                if(stale) Text(t("stale"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                if(partial) Text(t("partial"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                if(kindPartial) Text(t("kindPartial"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                if(mismatchedSources.isNotEmpty()) Text(mismatchedSources.joinToString(", ") + ": " + t("indexRootMismatch"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            }
            if (browseFolders) items(listing.folders.take(count),key={"folder:" + it.id}) { folder ->
                val folderLabel = t("openFolder") + ": " + folder.name
                OutlinedButton(onClick={ folderPath = folderPath + folder; count = 30 },modifier=Modifier.fillMaxWidth().semantics { contentDescription = folderLabel }) { Text(folderLabel) }
            }
            items(listing.titles.take(count),key={it.source + ":" + it.id}) { hit ->
                Column {
                    Text(hit.name,modifier=Modifier.semantics { heading() })
                    Text(sources.first { it.id == hit.source }.name)
                    if(globalSearch && searchKind != "allKinds" && NativeCinemaSearchRules.driveKind(hit.folders) == null) Text(t("kindUnknown"))
                    Text(hit.folders.joinToString(" / "))
                    val root = NativeCinemaDrive.approvedRoot(context,hit.source)
                    if(driveConfig!=null && root!=null && hit.folderIds.firstOrNull()==root) {
                        val playLabel = NativePodcastStrings.get(language,"play")+": "+hit.name
                        Button(onClick={
                            try { NativeStreamPlaybackService.startDriveCinema(context,driveConfig,hit,root) }
                            catch(_:Exception){status=m("error")}
                        },modifier=Modifier.fillMaxWidth().semantics { contentDescription = playLabel }) { Text(playLabel) }
                    } else Text(t(if(driveConfig==null || root==null) "driveConfiguration" else "indexRootMismatch"))
                    val favoriteLabel = t(if(NativeCinemaSaved.driveKey(hit) in favoriteKeys)"removeFavorite" else "addFavorite")+": "+hit.name
                    OutlinedButton(onClick={NativeCinemaSaved.toggle(context,hit)},modifier=Modifier.fillMaxWidth().semantics { contentDescription = favoriteLabel }) {Text(favoriteLabel)}
                }
            }
            items(internationalHits.take(count), key={"international:" + it.first.id + ":" + it.second.id}) { (provider, work) ->
                Column {
                    Text(work.title, modifier = Modifier.semantics { heading() })
                    Text(provider.name)
                    if(globalSearch && searchKind != "allKinds" && work.kind == null) Text(t("kindUnknown"))
                    if(work.detail.isNotBlank()) Text(work.detail)
                    if(provider.id == "tape-territory") TapeTerritoryCredit(language)
                    work.urls.forEachIndexed { index, url ->
                        val label = if(work.external) t("externalTitle") + ": " + work.title else
                            NativePodcastStrings.get(language,"play") + ": " + work.title + if(work.urls.size > 1) " · " + t("part") + " " + (index+1) else ""
                        Button(onClick = {
                            try {
                                if(work.external) context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                else NativeStreamPlaybackService.startCinemaParts(context, internationalParts(work,language),index)
                            } catch(_:Exception) { status = m("error") }
                        }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                        if (!work.external) {
                            val partTitle = internationalParts(work, language)[index].first
                            val favoriteLabel = t(if (NativeCinemaSaved.key(url) in favoriteKeys) "removeFavorite" else "addFavorite") + ": " + partTitle
                            OutlinedButton(onClick = {
                                try { NativeCinemaSaved.togglePart(context, provider.id, partTitle, url) }
                                catch (_: Exception) { status = m("error") }
                            }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = favoriteLabel }) { Text(favoriteLabel) }
                        }
                    }
                }
            }
            items(personalHits.take(count), key={"personal:" + it.id}) { row ->
                Column {
                    Text(row.title, modifier = Modifier.semantics { heading() })
                    Text(nativeCinemaPersonalText(language,0))
                    Button(onClick = {
                        try { NativeStreamPlaybackService.startPersonalCinema(context,row.id) }
                        catch(_:Exception) { status = m("error") }
                    }, modifier = Modifier.fillMaxWidth()) { Text(t("resume") + ": " + row.title) }
                }
            }
            if(listing.titles.size>count || listing.folders.size>count || internationalHits.size>count || personalHits.size>count) item { Button(onClick={count+=30}) { Text(t("more")) } }
            if(browseFolders && job==null && status!=m("error") && listing.titles.isEmpty() && listing.folders.isEmpty()) item { Text(t(if(stale || partial) "noConfirmedResults" else "noWorks")) }
        }
    }
}

private fun audiocinematecaParts(work: NativeAudiocinematecaWork, language: String): List<Pair<String, String>> =
    work.parts.map { part ->
        val season = part.season?.let { NativeCinemaText.get(language, "season") + " " + it }
        val number = NativeCinemaText.get(language, "part") + " " + part.number
        val label = listOfNotNull(season, number, part.title).filter(String::isNotBlank).joinToString(" · ")
        work.title + " · " + label to part.url
    }

private fun internationalParts(work: NativeInternationalWork, language: String): List<Pair<String, String>> =
    work.urls.mapIndexed { index, url ->
        val title = if (work.urls.size == 1) work.title
        else work.title + " · " + NativeCinemaText.get(language, "part") + " " + (index + 1)
        title to url
    }

private suspend fun findSavedPart(
    key: String,
    works: Sequence<List<Pair<String, String>>>
): Pair<List<Pair<String, String>>, Int>? = withContext(Dispatchers.Default) {
    for (parts in works) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        val index = parts.indexOfFirst { (_, url) -> NativeCinemaSaved.key(url) == key }
        if (index >= 0) return@withContext parts to index
    }
    null
}

@Composable
private fun NativeAudiocinematecaScreen(language: String, resumeKey: String? = null, initialQuery: String = "",
    initialCategory: String = "allKinds", initialAudioLanguage: String = "allLanguages", onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val credentials = remember { NativeVoiceCredentials(context) }
    var saved by remember { mutableStateOf(credentials.hasKey("audiocinemateca-account")) }
    var pendingResume by remember { mutableStateOf(resumeKey) }
    var rememberAccount by remember { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf(initialCategory.takeUnless { it == "allKinds" }.orEmpty()) }
    var audioLanguage by rememberSaveable { mutableStateOf(initialAudioLanguage) }
    var genre by remember { mutableStateOf("") }
    var filterMenu by remember { mutableStateOf("") }
    fun t(key: String) = NativeCinemaText.get(language,key)
    fun m(key: String) = NativeMusicText.get(language,key)
    val stream by NativeStreamPlaybackService.state.collectAsState()
    val favoriteRevision by NativeCinemaSaved.revision.collectAsState()
    val favoriteKeys = remember(favoriteRevision) { NativeCinemaSaved.entries(context, true).map { it.key }.toSet() }
    var sessionAccount by remember { mutableStateOf<Pair<String,String>?>(null) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var works by remember { mutableStateOf<List<NativeAudiocinematecaWork>?>(null) }
    var hits by remember { mutableStateOf(emptyList<NativeAudiocinematecaWork>()) }
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var selected by remember { mutableStateOf<NativeAudiocinematecaWork?>(null) }
    var count by remember { mutableIntStateOf(30) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pendingDownload by remember { mutableStateOf<NativeAudiocinematecaPart?>(null) }
    var downloadProgress by remember { mutableIntStateOf(-1) }
    fun download(part:NativeAudiocinematecaPart,cellular:Boolean){
        if(job!=null)return
        val work=selected ?: return
        val account=sessionAccount ?: return
        downloadProgress=0;status=""
        job=scope.launch{
            try{
                val added=NativeCinemaPersonal.downloadAudiocinemateca(context,work,part,account,cellular){percent->withContext(Dispatchers.Main){downloadProgress=percent}}
                status=nativeCinemaPersonalText(language,if(added)25 else 26)
            }catch(e:kotlinx.coroutines.CancellationException){status=t("cancelled");throw e}
            catch(_:NativeCinemaAccountDenied){status=t("denied")}
            catch(_:Exception){status=m("error")}
            finally{downloadProgress=-1;job=null}
        }
    }
    fun back() { if (downloadProgress>=0) job?.cancel() else if (selected != null) selected = null else onBack() }
    fun login(useSaved: Boolean = false) {
        if(job!=null) return
        val user = username.trim()
        val pass = password
        val persist = rememberAccount
        password = ""; status = m("loading")
        job = scope.launch {
            try {
                val pair = if(useSaved) withContext(Dispatchers.IO) {
                    val value = org.json.JSONObject(credentials.read("audiocinemateca-account") ?: error("account"))
                    value.getString("user") to value.getString("password")
                } else user to pass
                val result = NativeAudiocinemateca.fetch(pair.first,pair.second)
                if(!useSaved && persist) withContext(Dispatchers.IO) {
                    credentials.save("audiocinemateca-account",org.json.JSONObject().put("user",pair.first).put("password",pair.second).toString())
                }
                saved = credentials.hasKey("audiocinemateca-account")
                sessionAccount = pair
                works = result; username = ""; status = ""
                pendingResume?.let { key ->
                    val match = findSavedPart(key, result.asSequence().map { audiocinematecaParts(it, language) })
                    if (match == null) {
                        status = t("unavailablePlayback")
                    } else {
                        NativeStreamPlaybackService.startCinemaParts(context, match.first, match.second, pair)
                    }
                    pendingResume = null
                }
            }
            catch(e:kotlinx.coroutines.CancellationException) { status=t("cancelled"); throw e }
            catch(_:NativeCinemaAccountDenied) { status=t("denied") }
            catch(_:Exception) { status=m("error") }
            finally { job=null }
        }
    }
    LaunchedEffect(resumeKey) {
        if (resumeKey != null && saved) login(true)
    }
    LaunchedEffect(query,works,category,genre,audioLanguage) {
        val data = works ?: return@LaunchedEffect
        count=30
        hits=withContext(Dispatchers.Default) {
            val filtered = data.filter { (category.isBlank() || it.category==category) && (genre.isBlank() || it.genre==genre) &&
                NativeCinemaSearchRules.audioLanguageMatches(audioLanguage,it.language) }
            if(query.isBlank()) { if(category.isNotBlank() || genre.isNotBlank() || audioLanguage != "allLanguages") filtered.sortedBy { it.title.lowercase() } else emptyList() } else NativeAudiocinemateca.search(filtered,query)
        }
    }
    BackHandler { back() }
    Scaffold { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                TextButton(onClick={back()}) { Text(NativeUiText.get(language,"back")) }
                Text(selected?.title ?: "Audiocinemateca",style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
                if(works==null) {
                    if(saved) {
                        Button(onClick={login(true)},enabled=job==null,modifier=Modifier.fillMaxWidth()) {Text(t("savedAccount"))}
                        TextButton(onClick={try { NativeStreamPlaybackService.stopCinema(context); credentials.delete("audiocinemateca-account"); saved=false } catch(_:Exception){status=m("error")}},enabled=job==null) {Text(t("forgetAccount"))}
                    }
                    OutlinedTextField(username,{username=it},label={Text(t("username"))},singleLine=true,enabled=job==null,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(password,{password=it},label={Text(t("password"))},singleLine=true,enabled=job==null,visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=rememberAccount,enabled=job==null,role=androidx.compose.ui.semantics.Role.Checkbox,onValueChange={rememberAccount=it}),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Checkbox(checked=rememberAccount,onCheckedChange=null,enabled=job==null)
                        Text(t("rememberAccount"))
                    }
                    Button(onClick={login()},enabled=job==null && username.isNotBlank() && password.isNotEmpty(),modifier=Modifier.fillMaxWidth()) {Text(t("signInCatalogue"))}
                    if(job!=null) TextButton(onClick={job?.cancel()}) {Text(m("cancel"))}
                } else if(selected==null) {
                    OutlinedTextField(query,{query=it},label={Text(t("titleQuery"))},singleLine=true,modifier=Modifier.fillMaxWidth())
                    val categories = listOf("","peliculas","series","documentales","cortometrajes")
                    val genres = remember(works,category,audioLanguage) { works.orEmpty().filter { (category.isBlank() || it.category==category) && NativeCinemaSearchRules.audioLanguageMatches(audioLanguage,it.language) }.map{it.genre}.filter{it.isNotBlank()}.distinct().sorted() }
                    OutlinedButton(onClick={filterMenu="category"},modifier=Modifier.fillMaxWidth()) {Text(t(category.ifBlank{"allKinds"}))}
                    OutlinedButton(onClick={filterMenu="audioLanguage"},modifier=Modifier.fillMaxWidth()) {Text(t("adLanguage")+": "+t(audioLanguage))}
                    OutlinedButton(onClick={filterMenu="genre"},modifier=Modifier.fillMaxWidth()) {Text(t("genre")+": "+genre.ifBlank{t("allGenres")})}
                    if(filterMenu.isNotBlank()) AlertDialog(onDismissRequest={filterMenu=""},title={Text(when(filterMenu) { "category" -> t("allKinds"); "audioLanguage" -> t("adLanguage"); else -> t("genre") })},text={
                        Column(Modifier.heightIn(max=360.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                            val options = when(filterMenu) {
                                "category" -> categories
                                "audioLanguage" -> listOf("allLanguages","spanish","spain","latino")
                                else -> listOf("")+genres
                            }
                            options.forEach { option ->
                                val current = when(filterMenu) { "category" -> category; "audioLanguage" -> audioLanguage; else -> genre }
                                TextButton(onClick={
                                    when(filterMenu) {
                                        "category" -> { category=option; genre="" }
                                        "audioLanguage" -> { audioLanguage=option; genre="" }
                                        else -> genre=option
                                    }
                                    filterMenu=""
                                },modifier=Modifier.fillMaxWidth().semantics { this.selected = current == option }) {
                                    Text(when(filterMenu) { "category" -> t(option.ifBlank{"allKinds"}); "audioLanguage" -> t(option); else -> option.ifBlank{t("allGenres")} })
                                }
                            }
                        }
                    },confirmButton={TextButton(onClick={filterMenu=""}){Text(m("cancel"))}})
                    TextButton(onClick={
                        try {
                            NativeStreamPlaybackService.stopCinema(context)
                            sessionAccount=null
                            credentials.delete("audiocinemateca-account"); saved=false
                            works=null;hits=emptyList();query="";username="";password="";status="";category="";genre="";audioLanguage="allLanguages"
                        } catch(_:Exception){status=m("error")}
                    }) {Text(t("signOut"))}
                    if(query.isNotBlank() || category.isNotBlank() || genre.isNotBlank() || audioLanguage != "allLanguages") Text(if(hits.isEmpty()) t("noWorks") else t("resultCount")+": "+hits.size,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                } else {
                    val work=selected!!
                    Text(listOf(work.year,work.genre,work.language).filter{it.isNotBlank()}.joinToString(" · "))
                    if(work.synopsis.isNotBlank()) Text(work.synopsis)
                    if(work.parts.isEmpty()) Text(t("noWorks"))
                    if(downloadProgress>=0){Text(nativeCinemaPersonalText(language,21)+": "+downloadProgress+" %");TextButton(onClick={job?.cancel()}){Text(m("cancel"))}}
                }
                if(stream.cinema) {
                    NativeCinemaVideoSurface(stream)
                    NativeStreamTransport()
                }
                if(status.isNotBlank()) Text(status,modifier=Modifier.semantics {liveRegion=LiveRegionMode.Polite})
            }
            if(selected!=null) {
                items(selected!!.parts,key=null) { part ->
                    val label=listOf(part.season?.let { t("season")+" "+it }.orEmpty(),t("part")+" "+part.number,part.title).filter{it.isNotBlank()}.joinToString(" · ")
                    Button(onClick={
                        try {
                            val account=sessionAccount ?: error("account")
                            val work=selected ?: error("work")
                            val parts = audiocinematecaParts(work, language)
                            NativeStreamPlaybackService.startCinemaParts(context,parts,work.parts.indexOf(part),account)
                        }
                        catch(_:Exception){status=m("error")}
                    },modifier=Modifier.fillMaxWidth().semantics { contentDescription = NativePodcastStrings.get(language,"play")+": "+label }) {Text(NativePodcastStrings.get(language,"play")+": "+label)}
                    val partTitle = selected!!.title + " · " + label
                    val favoriteLabel = t(if (NativeCinemaSaved.key(part.url) in favoriteKeys) "removeFavorite" else "addFavorite") + ": " + partTitle
                    OutlinedButton(onClick = {
                        try { NativeCinemaSaved.togglePart(context, "audiocinemateca", partTitle, part.url) }
                        catch (_: Exception) { status = m("error") }
                    }, enabled = job == null && sessionAccount != null,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = favoriteLabel }) { Text(favoriteLabel) }
                    OutlinedButton(onClick={pendingDownload=part},enabled=job==null && sessionAccount!=null,modifier=Modifier.fillMaxWidth()){Text(nativeCinemaPersonalText(language,21)+": "+label)}
                }
            }
            if(works!=null && selected==null) {
                items(hits.take(count),key={it.id}) {work ->
                    OutlinedButton(onClick={selected=work},modifier=Modifier.fillMaxWidth()) {Text(work.title + if(work.year.isNotBlank()) " ("+work.year+")" else "")}
                }
                if(hits.size>count) item {Button(onClick={count+=30}) {Text(t("more"))}}
            }
        }
    }
    pendingDownload?.let{part->
        AlertDialog(onDismissRequest={pendingDownload=null},title={Text(nativeCinemaPersonalText(language,21))},text={Text(nativeCinemaPersonalText(language,22))},
            confirmButton={TextButton(onClick={pendingDownload=null;download(part,false)}){Text(nativeCinemaPersonalText(language,23))}},
            dismissButton={Column{TextButton(onClick={pendingDownload=null;download(part,true)}){Text(nativeCinemaPersonalText(language,24))};TextButton(onClick={pendingDownload=null}){Text(m("cancel"))}}})
    }
}

@Composable
private fun TapeTerritoryCredit(language: String) {
    val context = LocalContext.current
    TextButton(onClick = {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://tapeterritory.com/"))
        try {
            context.startActivity(link)
        } catch (_: android.content.ActivityNotFoundException) {
            // There is no browser available to open the provider's page.
        }
    }) { Text(NativeCinemaText.get(language, "tapeCredit")) }
}

@Composable
private fun NativeCinemaInternationalScreen(source:NativeCinemaSource,language:String,onBack:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val stream by NativeStreamPlaybackService.state.collectAsState()
    val favoriteRevision by NativeCinemaSaved.revision.collectAsState()
    val favoriteKeys = remember(favoriteRevision) { NativeCinemaSaved.entries(context, true).map { it.key }.toSet() }
    fun t(key:String)=NativeCinemaText.get(language,key)
    fun m(key:String)=NativeMusicText.get(language,key)
    var works by remember { mutableStateOf(emptyList<NativeInternationalWork>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var count by remember { mutableIntStateOf(30) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pendingDownload by remember { mutableStateOf<NativeInternationalWork?>(null) }
    var downloadProgress by remember { mutableIntStateOf(-1) }
    fun download(work:NativeInternationalWork,cellular:Boolean){
        if(job!=null)return
        status="";downloadProgress=0
        job=scope.launch{
            try{
                val added=NativeCinemaPersonal.downloadTapeTerritory(context,work,cellular){percent->withContext(Dispatchers.Main){downloadProgress=percent}}
                status=nativeCinemaPersonalText(language,if(added)25 else 26)
            }catch(e:kotlinx.coroutines.CancellationException){status=t("cancelled");throw e}
            catch(_:Exception){status=nativeCinemaPersonalText(language,32)}
            finally{downloadProgress=-1;job=null}
        }
    }
    fun load(){
        if(job!=null)return
        status=m("loading")
        job=scope.launch{
            try{works=NativeCinemaInternational.load(source.id);status=""}
            catch(e:kotlinx.coroutines.CancellationException){status=t("cancelled");throw e}
            catch(_:Exception){status=m("error")}
            finally{job=null}
        }
    }
    LaunchedEffect(source.id){load()}
    val filtered=remember(works,query){works.filter{NativeCinemaInternational.matches(it,query)}}
    fun back() { if(downloadProgress>=0) job?.cancel() else onBack() }
    BackHandler{back()}
    Scaffold{padding->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            item{
                TextButton(onClick={back()}){Text(NativeUiText.get(language,"back"))}
                Text(source.name,style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics{heading()})
                if (source.id == "tape-territory") {
                    TapeTerritoryCredit(language)
                    OutlinedButton(onClick={try{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://tapeterritory.com/audio-described")))}catch(_:Exception){status=m("error")}}){Text(nativeCinemaPersonalText(language,29))}
                }
                OutlinedTextField(query,{query=it;count=30},label={Text(t("titleQuery"))},singleLine=true,modifier=Modifier.fillMaxWidth())
                Button(onClick={load()},enabled=job==null){Text(t("refresh"))}
                if(downloadProgress>=0)Text(nativeCinemaPersonalText(language,30)+": "+downloadProgress+" %")
                if(job!=null)TextButton(onClick={job?.cancel()}){Text(m("cancel"))}
                if(status.isNotBlank())Text(status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                if(job==null&&status.isBlank())Text(if(filtered.isEmpty())t("noWorks")else t("resultCount")+": "+filtered.size)
                if(stream.cinema){NativeCinemaVideoSurface(stream);NativeStreamTransport()}
            }
            items(filtered.take(count),key={it.id}){work->
                Column(Modifier.fillMaxWidth()){
                    Text(work.title,modifier=Modifier.semantics{heading()})
                    if(work.detail.isNotBlank())Text(work.detail)
                    if(source.id=="tape-territory")OutlinedButton(onClick={pendingDownload=work},enabled=job==null){Text(nativeCinemaPersonalText(language,30)+": "+work.title)}
                    work.urls.forEachIndexed{index,url->
                        val actionLabel = if(work.external)t("externalTitle")+": "+work.title else NativePodcastStrings.get(language,"play")+": "+work.title+if(work.urls.size>1)" · "+t("part")+" "+(index+1)else ""
                        Button(onClick={
                            try{
                                if(work.external)context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))
                                else NativeStreamPlaybackService.startCinemaParts(context, internationalParts(work, language), index)
                            }catch(_:Exception){status=m("error")}
                        },modifier=Modifier.fillMaxWidth().semantics { contentDescription = actionLabel }){
                            Text(actionLabel)
                        }
                        if (!work.external) {
                            val partTitle = internationalParts(work, language)[index].first
                            val favoriteLabel = t(if (NativeCinemaSaved.key(url) in favoriteKeys) "removeFavorite" else "addFavorite") + ": " + partTitle
                            OutlinedButton(onClick = {
                                try { NativeCinemaSaved.togglePart(context, source.id, partTitle, url) }
                                catch (_: Exception) { status = m("error") }
                            }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = favoriteLabel }) { Text(favoriteLabel) }
                        }
                    }
                }
            }
            if(filtered.size>count)item{Button(onClick={count+=30}){Text(t("more"))}}
        }
    }
    pendingDownload?.let{work->
        AlertDialog(onDismissRequest={pendingDownload=null},title={Text(nativeCinemaPersonalText(language,30)+": "+work.title)},text={Text(nativeCinemaPersonalText(language,31))},
            confirmButton={TextButton(onClick={pendingDownload=null;download(work,false)}){Text(nativeCinemaPersonalText(language,23))}},
            dismissButton={Column{TextButton(onClick={pendingDownload=null;download(work,true)}){Text(nativeCinemaPersonalText(language,24))};TextButton(onClick={pendingDownload=null}){Text(m("cancel"))}}})
    }

}

@Composable
private fun NativeCinemaSavedScreen(language:String,favorites:Boolean,onBack:()->Unit){
    val context=LocalContext.current
    fun t(key:String)=NativeCinemaText.get(language,key)
    val revision by NativeCinemaSaved.revision.collectAsState()
    val entries=remember(revision,favorites){NativeCinemaSaved.entries(context,favorites)}
    val stream by NativeStreamPlaybackService.state.collectAsState()
    var error by remember{mutableStateOf("")}
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var confirming by remember(favorites) { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var pendingRemoval by remember(favorites) { mutableStateOf<NativeCinemaSavedEntry?>(null) }
    fun personalFavorites() = if (favorites) NativeCinemaPersonal.snapshot(context).items
        .filter { it.favorite && NativeCinemaPersonal.file(context, it) != null } else emptyList()
    var personalEntries by remember(favorites) { mutableStateOf(personalFavorites()) }
    var pendingPersonalRemoval by remember(favorites) { mutableStateOf<NativeCinemaPersonalItem?>(null) }
    val column = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    val clearLabel = listOf("Vaciar historial de Multicines","Clear cinema history","Vider l’historique cinéma","Kinoverlauf löschen","Cancella cronologia cinema","Limpar histórico de cinema")[column]
    pendingRemoval?.let { entry ->
        val removeLabel = t(if(favorites) "removeFavorite" else "removeSaved")
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(removeLabel) },
            text = { Text(entry.title) },
            dismissButton = { TextButton(onClick = { pendingRemoval = null }) { Text(NativeMusicText.get(language,"cancel")) } },
            confirmButton = { TextButton(onClick = {
                pendingRemoval = null
                if (!loading && !clearing) {
                    clearing = true
                    error = ""
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { NativeCinemaSaved.remove(context,favorites,entry.key) }
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { error = NativeMusicText.get(language,"error") }
                        finally { clearing = false }
                    }
                }
            }) { Text(removeLabel) } }
        )
    }
    pendingPersonalRemoval?.let { row ->
        AlertDialog(
            onDismissRequest = { pendingPersonalRemoval = null },
            title = { Text(t("removeFavorite")) },
            text = { Text(row.title) },
            dismissButton = { TextButton(onClick = { pendingPersonalRemoval = null }) { Text(NativeMusicText.get(language,"cancel")) } },
            confirmButton = { TextButton(onClick = {
                pendingPersonalRemoval = null
                if (!loading && !clearing) {
                    clearing = true
                    error = ""
                    scope.launch {
                        try {
                            personalEntries = withContext(Dispatchers.IO) {
                                if (NativeCinemaPersonal.snapshot(context).items.any { it.id == row.id && it.favorite })
                                    NativeCinemaPersonal.favorite(context, row.id)
                                personalFavorites()
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { error = NativeMusicText.get(language,"error") }
                        finally { clearing = false }
                    }
                }
            }) { Text(t("removeFavorite")) } }
        )
    }
    if (confirming && !favorites) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text(clearLabel) },
        text = { Text(entries.size.toString() + " · " + listOf("Se borrarán las posiciones guardadas. Se conservarán los favoritos.",
            "Saved positions will be removed. Favorites will be kept.",
            "Les positions seront effacées. Les favoris seront conservés.",
            "Gespeicherte Positionen werden gelöscht. Favoriten bleiben erhalten.",
            "Le posizioni saranno eliminate. I preferiti saranno conservati.",
            "As posições serão apagadas. Os favoritos serão mantidos.")[column]) },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text(NativeMusicText.get(language,"cancel")) } },
        confirmButton = { TextButton(onClick = {
            confirming = false
            clearing = true
            error = ""
            scope.launch {
                try {
                    val ok = withContext(Dispatchers.IO) { runCatching { NativeCinemaSaved.clearHistory(context) }.getOrDefault(false) }
                    error = if (ok) listOf("Historial vacío","History cleared","Historique effacé","Verlauf gelöscht","Cronologia eliminata","Histórico limpo")[column]
                        else NativeMusicText.get(language,"error")
                } finally { clearing = false }
            }
        }) { Text(clearLabel) } }
    )
    var accountKey by remember { mutableStateOf<String?>(null) }
    accountKey?.let { key ->
        NativeAudiocinematecaScreen(language, resumeKey = key) { accountKey = null }
        return
    }

    fun resumeInternational(entry: NativeCinemaSavedEntry) {
        loading = true
        error = NativeMusicText.get(language, "loading")
        scope.launch {
            try {
                val providers = listOf("movies-for-the-blind", "tape-territory")
                for (provider in if (entry.source in providers) listOf(entry.source) else providers) {
                    val works = try {
                        NativeCinemaInternational.load(provider)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        continue
                    }
                    val parts = works.asSequence().filterNot { it.external }.map { internationalParts(it, language) }
                    val match = findSavedPart(entry.key, parts) ?: continue
                    NativeStreamPlaybackService.startCinemaParts(context, match.first, match.second)
                    error = ""
                    return@launch
                }
                error = t("unavailablePlayback")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                error = NativeMusicText.get(language, "error")
            } finally {
                loading = false
            }
        }
    }

    BackHandler{onBack()}
    Scaffold{padding->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            item{
                TextButton(onClick=onBack){Text(NativeUiText.get(language,"back"))}
                Text(t(if(favorites)"favorites" else "history"),style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics{heading()})
                if(!favorites && entries.isNotEmpty()) TextButton(enabled = !loading && !clearing, onClick = { confirming = true }) { Text(clearLabel) }
                if(entries.isEmpty() && personalEntries.isEmpty())Text(t("emptySaved"))
                if (stream.cinema && stream.url.startsWith("https://tapeterritory.com/")) TapeTerritoryCredit(language)
                if(error.isNotBlank())Text(error,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                if(stream.cinema){NativeCinemaVideoSurface(stream);NativeStreamTransport()}
            }
            if (favorites && personalEntries.isNotEmpty()) item {
                Text(nativeCinemaPersonalText(language,0), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() })
            }
            items(personalEntries, key = { "personal:" + it.id }) { row ->
                Column {
                    Text(row.title, modifier = Modifier.semantics { heading() })
                    Button(enabled = !loading && !clearing, onClick = {
                        try { NativeStreamPlaybackService.startPersonalCinema(context, row.id) }
                        catch (_: Exception) { error = NativeMusicText.get(language,"error") }
                    }, modifier = Modifier.fillMaxWidth()) { Text(t("resume") + ": " + row.title) }
                    OutlinedButton(enabled = !loading && !clearing, onClick = { pendingPersonalRemoval = row },
                        modifier = Modifier.fillMaxWidth()) { Text(t("removeFavorite") + ": " + row.title) }
                }
            }
            items(entries,key={it.key}){entry->
                Column{
                    Text(entry.title,modifier=Modifier.semantics{heading()})
                    Text(if (entry.source == NativeCinemaPersonalHistory.SOURCE) nativeCinemaPersonalText(language,0)
                        else NativeCinemaDirectory.sources.firstOrNull{it.id==entry.source}?.name ?: t("title"))
                    if(entry.duration>0)Text((entry.position.toLong()*100/entry.duration).toString()+" %")
                    val hit=entry.drive
                    if(hit!=null)Button(enabled = !loading && !clearing, onClick={
                        try{
                            val config=NativeCinemaDrive.config(context) ?: error("configuration")
                            val root=NativeCinemaDrive.approvedRoot(context,hit.source) ?: error("root")
                            NativeStreamPlaybackService.startDriveCinema(context,config,hit,root)
                            error=""
                        }catch(_:Exception){error=NativeMusicText.get(language,"error")}
                    },modifier=Modifier.fillMaxWidth().semantics { contentDescription = t("resume")+": "+entry.title }){Text(t("resume")+": "+entry.title)}
                    else Button(
                        enabled = !loading && !clearing,
                        onClick = {
                            if (entry.source == NativeCinemaPersonalHistory.SOURCE) {
                                try {
                                    val owned = NativeCinemaPersonal.snapshot(context).items.map { it.id }
                                    val id = NativeCinemaPersonalHistory.findId(entry.key,owned,NativeCinemaSaved::key)
                                        ?: error("missing personal item")
                                    NativeStreamPlaybackService.startPersonalCinema(context,id)
                                    error = ""
                                } catch (_: Exception) { error = t("unavailablePlayback") }
                            } else if (entry.source == "audiocinemateca") accountKey = entry.key
                            else resumeInternational(entry)
                        },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = t("resume") + ": " + entry.title }
                    ) { Text(t("resume") + ": " + entry.title) }
                    OutlinedButton(enabled = !loading && !clearing, onClick={pendingRemoval=entry},modifier=Modifier.fillMaxWidth().semantics { contentDescription = t(if(favorites)"removeFavorite" else "removeSaved")+": "+entry.title }){Text(t(if(favorites)"removeFavorite" else "removeSaved")+": "+entry.title)}
                }
            }
        }
    }
}
