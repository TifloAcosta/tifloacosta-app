package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun NativePersonalNewsScreen(language: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { NativePersonalNewsStore(context) }
    val scope = rememberCoroutineScope()
    fun label(key: String) = NativePersonalNewsText.get(language, key)
    var sources by remember { mutableStateOf(emptyList<NativeNewsSource>()) }
    var cached by remember { mutableStateOf(emptyMap<String, List<NativeNewsArticle>>()) }
    var address by rememberSaveable { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<NativeNewsSource?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var manage by rememberSaveable { mutableStateOf(false) }
    var sourceFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedArticle by remember { mutableStateOf<NativeNewsArticle?>(null) }
    val articleListRootState = rememberLazyListState()
    val managementListState = rememberLazyListState()
    val articleListState = key(selectedArticle?.id) { rememberLazyListState() }
    var reader by remember { mutableStateOf<Pair<NativeNewsArticle, NativeNewsFullArticle>?>(null) }
    var directoryQuery by rememberSaveable { mutableStateOf("") }
    var directoryOpen by rememberSaveable { mutableStateOf(false) }
    var directoryResults by remember { mutableStateOf<List<NativeNewsDirectorySource>>(emptyList()) }
    var notice by remember { mutableStateOf("") }
    var pendingFeeds by remember { mutableStateOf<List<Pair<NativeNewsSource,NativePersonalFeed>>>(emptyList()) }
    var pendingGroup by remember { mutableStateOf("") }
    var pendingDiscoveryPartial by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var read by remember { mutableStateOf(store.readIds()) }
    var favorites by remember { mutableStateOf(store.favoriteIds()) }
    val alerts=remember{NativePersonalNewsAlerts(context)}
    var alertRevision by remember{mutableIntStateOf(0)}
    var alertTargets by remember{mutableStateOf<List<String>>(emptyList())}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        if(!granted || !alerts.change(alertTargets,true))notice=newsAlertCopy(language,8)
        alertRevision++
        alertTargets=emptyList()
    }
    fun setAlerts(urls:List<String>,enabled:Boolean){
        if(enabled && android.os.Build.VERSION.SDK_INT>=33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            alertTargets=urls
            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }else {
            if(!alerts.change(urls,enabled))notice=newsAlertCopy(language,8)
            alertRevision++
        }
    }


    suspend fun reload() {
        val snapshot = withContext(Dispatchers.IO) {
            val current = store.sources()
            current to current.associate { it.url to store.cached(it) }
        }
        sources = snapshot.first
        cached = snapshot.second
        if(sourceFilter != null && sources.none { it.enabled && it.url == sourceFilter }) sourceFilter = null
    }

    fun runTask(progress: Boolean = true, task: suspend () -> Unit) {
        if (job != null) return
        if (progress) notice = label("loading")
        job = scope.launch {
            try { task() }
            catch (e: CancellationException) { notice = ""; throw e }
            catch (_: Exception) { notice = label("error") }
            finally { job = null }
        }
    }

    suspend fun saveFeed(candidate:Pair<NativeNewsSource,NativePersonalFeed>,group:String) {
        val (source,feed)=candidate
        val added=withContext(Dispatchers.IO){store.add(source.copy(folder=group),feed)}
        notice=if(added) nativeNewsDiscoveryCopy(language,3)+": "+source.title else label("duplicate")
        address="";folder="";editing=null
        reload()
        manage=false
    }

    fun addAddress(entered: String, group: String) {
        if(pendingFeeds.isNotEmpty())return
        runTask(progress=false) {
            notice=nativeNewsDiscoveryCopy(language,0)
            val result = try { discoverNewsSources(entered) }
                catch (e: CancellationException) { throw e }
                catch (e: NativeNewsDiscoveryException) {
                    notice = nativeNewsDiscoveryCopy(language, when (e.reason) {
                        NativeNewsDiscoveryFailure.INVALID_ADDRESS -> 5
                        NativeNewsDiscoveryFailure.NO_COMPATIBLE -> 6
                        NativeNewsDiscoveryFailure.RESTRICTED -> 7
                        NativeNewsDiscoveryFailure.UNREACHABLE -> 8
                        NativeNewsDiscoveryFailure.INCOMPLETE -> 9
                    })
                    return@runTask
                }
                catch (_: Exception) { notice = nativeNewsDiscoveryCopy(language, 2); return@runTask }
            val candidates = result.candidates
            if(candidates.size>1 || result.incomplete){
                pendingGroup=group
                pendingFeeds=candidates
                pendingDiscoveryPartial=result.incomplete
                notice=nativeNewsDiscoveryCopy(language,if (result.incomplete) 10 else 1)
            }else saveFeed(candidates.single(),group)
        }
    }

    val importOpml = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { document ->
        if (document != null) runTask {
            val count = withContext(Dispatchers.IO) { store.importOpml(document) }
            reload()
            notice = label("imported").replace("%s", count.toString())
        }
    }
    val exportOpml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { document ->
        if (document != null) runTask {
            withContext(Dispatchers.IO) { store.exportOpml(document) }
            notice = label("exported")
        }
    }

    LaunchedEffect(Unit) { reload(); alerts.schedule() }

    fun back() {
        when {
            pendingFeeds.isNotEmpty() -> { pendingFeeds=emptyList();pendingDiscoveryPartial=false;notice="" }
            selectedArticle != null -> { selectedArticle = null; notice = ""; job?.cancel() }
            manage -> { manage = false; editing = null }
            else -> onBack()
        }
    }
    BackHandler { back() }
    if(pendingFeeds.isNotEmpty()) {
        AlertDialog(onDismissRequest={pendingFeeds=emptyList();pendingDiscoveryPartial=false;notice=""},
            title={Text(nativeNewsDiscoveryCopy(language,if (pendingDiscoveryPartial) 10 else 1))},
            text={Column(Modifier.heightIn(max=320.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())){
                pendingFeeds.forEach { candidate ->
                    TextButton(onClick={val group=pendingGroup;pendingFeeds=emptyList();pendingDiscoveryPartial=false;runTask(progress=false){saveFeed(candidate,group)}},modifier=Modifier.fillMaxWidth()){
                        Column {Text(candidate.first.title);Text(candidate.first.url)}
                    }
                }
            }},confirmButton={TextButton(onClick={pendingFeeds=emptyList();pendingDiscoveryPartial=false;notice=""}){Text(label("cancel"))}})
    }

    reader?.let { (article, content) ->
        val item = CatalogItem(article.id, article.title, language, "", emptyList(), "",
            article.url, readerUrl = content.base)
        NativeOfflineResourceScreen(item, newsReaderDocument(article.title, language, content.html), language) {
            reader = null
        }
        return
    }

    val enabledSources = sources.filter { it.enabled }
    val active = enabledSources.filter { sourceFilter == null || it.url == sourceFilter }
    val articles = remember(active, cached, query, filter, read, favorites) {
        active.flatMap { source -> cached[source.url].orEmpty().map { source to it } }
            .filter { (_, item) ->
                (filter != "unread" || item.id !in read) &&
                    (filter != "favorite" || item.id in favorites) &&
                    (query.isBlank() || item.title.contains(query.trim(), ignoreCase = true) ||
                        item.body.contains(query.trim(), ignoreCase = true))
            }.sortedByDescending { it.second.published }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        state = when { selectedArticle != null -> articleListState; manage -> managementListState; else -> articleListRootState },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            TextButton(onClick = { back() }) { Text(NativeUiText.get(language, "back")) }
            Text(selectedArticle?.title ?: label("title"), style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() })
            if (notice.isNotBlank()) Text(notice, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (job != null) TextButton(onClick = { job?.cancel() }) { Text(label("cancel")) }
        }
        val article = selectedArticle
        if (article != null) {
            item {
                if (article.body.isNotBlank()) Text(article.body)
                if (article.html.isNotBlank()) TextButton(onClick = {
                    reader = article to NativeNewsFullArticle(article.url.ifBlank { "https://tifloacosta.com/" }, article.html)
                }) { Text(label("formattedFeed")) }
                if (article.url.isNotBlank()) {
                    Button(enabled = job == null, onClick = {
                        runTask {
                            try {
                                val content = withContext(Dispatchers.IO) {
                                    store.savedFullArticle(article) ?: fetchFullNewsArticle(article.url).also {
                                        store.saveFullArticle(article, it)
                                    }
                                }
                                reader = article to content
                                notice = ""
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                notice = label("fullUnavailable")
                            }
                        }
                    }) { Text(label("fullArticle")) }
                    TextButton(onClick = { nativeExternal(context, article.url) }) { Text(label("original")) }
                }
                TextButton(onClick = {
                    store.setRead(article.id, article.id !in read)
                    read = store.readIds()
                }) { Text(label(if (article.id in read) "markUnread" else "markRead")) }
                TextButton(onClick = {
                    store.toggleFavorite(article.id)
                    favorites = store.favoriteIds()
                }) { Text(label(if (article.id in favorites) "removeFavorite" else "addFavorite")) }
            }
        } else if (manage || sources.isEmpty()) {
            item {
                OutlinedButton(onClick = { directoryOpen = !directoryOpen }) {
                    Text(label(if (directoryOpen) "closeDirectory" else "openDirectory"))
                }
                if (directoryOpen) {
                    OutlinedTextField(directoryQuery, { directoryQuery = it.take(160) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        enabled = job == null, label = { Text(label("directoryQuery")) })
                    Button(enabled = directoryQuery.isNotBlank() && job == null, onClick = {
                        val terms = directoryQuery
                        runTask {
                            directoryResults = withContext(Dispatchers.IO) { searchNewsDirectory(context, terms) }
                            notice = if (directoryResults.isEmpty()) label("emptyDirectory") else ""
                        }
                    }) { Text(label("searchDirectory")) }
                    directoryResults.forEach { result ->
                        Text(result.title, modifier = Modifier.semantics { heading() })
                        TextButton(enabled = job == null && sources.none { it.url == result.url }, onClick = {
                            addAddress(result.url, folder.trim())
                        }) { Text(label("addResult") + result.title) }
                    }
                }
                TextButton(enabled = job == null, onClick = {
                    importOpml.launch(arrayOf("text/x-opml", "text/xml", "application/xml", "*/*"))
                }) { Text(label("import")) }
                TextButton(enabled = job == null && sources.isNotEmpty(), onClick = {
                    exportOpml.launch("TifloAcosta-Actualidad.opml")
                }) { Text(label("export")) }
                OutlinedTextField(address, { address = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    enabled = editing == null && job == null, label = { Text(nativeNewsDiscoveryCopy(language,4)) })
                OutlinedTextField(folder, { folder = it.take(80) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    enabled = job == null, label = { Text(label("folder")) })
                Button(enabled = (address.isNotBlank() || editing != null) && job == null, onClick = {
                    val edit = editing
                    val entered = address.trim()
                    val group = folder.trim()
                    if (edit == null) addAddress(entered, group)
                    else runTask {
                        withContext(Dispatchers.IO) { store.update(edit.copy(folder = group)) }
                        notice = label("saved")
                        address = ""; folder = ""; editing = null
                        reload()
                        manage = false
                    }
                }) { Text(label(if (editing == null) "add" else "saveFolder")) }
                if (editing != null) TextButton(onClick = {
                    editing = null; address = ""; folder = ""
                }) { Text(label("cancel")) }
            }
            item {
                val selectedURLs=remember(alertRevision,sources){sources.filter{alerts.enabled(it.url)}.mapTo(hashSetOf()){it.url}}
                val grouped=remember(alertRevision){alerts.grouped()}
                Text(newsAlertCopy(language,0),modifier=Modifier.semantics{heading()})
                Text(newsAlertCopy(language,6))
                TextButton(enabled=job==null && sources.any{it.enabled && it.url !in selectedURLs},onClick={setAlerts(sources.filter{it.enabled}.map{it.url},true)}){Text(newsAlertCopy(language,1))}
                TextButton(enabled=job==null && selectedURLs.isNotEmpty(),onClick={setAlerts(sources.map{it.url},false)}){Text(newsAlertCopy(language,2))}
                ReaderCompactChoice(newsAlertCopy(language,0),listOf(newsAlertCopy(language,4),newsAlertCopy(language,5)),if(grouped)0 else 1){
                    alerts.setGrouped(it==0);alertRevision++
                }

            }
            sources.groupBy { it.folder }.forEach { (group, subset) ->
                if (group.isNotBlank()) item {
                    Text(group, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                }
                items(subset, key = { it.url }) { source ->
                    Column {
                        Text(source.title, modifier = Modifier.semantics { heading() })
                        val selectedAlert=remember(alertRevision,source.url){alerts.enabled(source.url)}
                        Row(
                            modifier=Modifier.fillMaxWidth().toggleable(
                                value=selectedAlert,enabled=job==null && source.enabled,
                                role=Role.Checkbox,onValueChange={setAlerts(listOf(source.url),it)}
                            ).padding(vertical=8.dp),
                            verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                            Checkbox(checked=selectedAlert,onCheckedChange=null,enabled=job==null && source.enabled)
                            Text(newsAlertCopy(language,3)+source.title)
                        }
                        TextButton(enabled = job == null && source.enabled, onClick = {
                            sourceFilter = source.url
                            manage = false
                        }) { Text(label("showSource") + source.title) }
                        TextButton(enabled = job == null, onClick = {
                            editing = source; address = source.url; folder = source.folder
                        }) { Text(label("move") + source.title) }
                        TextButton(enabled = job == null, onClick = {
                            runTask(false) {
                                withContext(Dispatchers.IO) { if(source.enabled)alerts.change(listOf(source.url),false);store.update(source.copy(enabled = !source.enabled));alerts.schedule() }
                                alertRevision++
                                if (sourceFilter == source.url && source.enabled) sourceFilter = null
                                reload()
                            }
                        }) { Text(label(if (source.enabled) "disable" else "enable") + source.title) }
                        TextButton(enabled = job == null, onClick = {
                            runTask(false) {
                                withContext(Dispatchers.IO) { alerts.change(listOf(source.url),false);store.remove(source);alerts.schedule() }
                                alertRevision++
                                if (sourceFilter == source.url) sourceFilter = null
                                if (editing?.url == source.url) { editing = null; address = ""; folder = "" }
                                reload()
                            }
                        }) { Text(label("remove") + source.title) }
                    }
                }
            }
        } else {
            item {
                OutlinedButton(onClick = { manage = true }) { Text(label(if (sources.isEmpty()) "add" else "manage")) }
                if (enabledSources.isNotEmpty()) {
                    ReaderCompactChoice(label("sourceFilter"), listOf(label("allSources")) + enabledSources.map { it.title },
                        (enabledSources.indexOfFirst { it.url == sourceFilter }+1).coerceAtLeast(0),enabled=job==null) {
                        sourceFilter = enabledSources.getOrNull(it-1)?.url
                    }
                }
                Button(enabled = job == null && active.isNotEmpty(), onClick = {
                    runTask {
                        var successful = 0
                        for (source in active) {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            try {
                                val generation=alerts.generation(source.url)
                                val feed = refreshNewsSource(source)
                                withContext(Dispatchers.IO) {
                                    store.cache(source, feed)
                                    alerts.observe(source,feed,generation)
                                }
                                successful++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                // Keep the most recent cached articles for unavailable feeds.
                            }
                        }
                        reload()
                        notice = label(when {
                            successful == 0 -> "error"
                            successful < active.size -> "partial"
                            else -> "refreshed"
                        })
                    }
                }) { Text(label("refresh")) }
                OutlinedTextField(query, { query = it.take(200) }, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text(label("search")) })
                for (choice in listOf("all", "unread", "favorite")) {
                    TextButton(onClick = { filter = choice }, modifier = Modifier.semantics {
                        selected = filter == choice
                    }) { Text(label(choice)) }
                }
                if (articles.isEmpty()) Text(label("empty"))
            }
            items(articles, key = { it.second.id }) { (source, entry) ->
                Column {
                    OutlinedButton(onClick = {
                        store.setRead(entry.id, true)
                        read = store.readIds()
                        selectedArticle = entry
                    }, modifier = Modifier.fillMaxWidth()) { Text(entry.title) }
                    Text(source.title)
                    if (entry.id !in read) Text(label("unread"))
                }
            }
        }
    }
}

internal object NativePersonalNewsText {
    private val languages = listOf("es", "en", "fr", "de", "it", "pt")
    private val rows = mapOf(
        "openDirectory" to listOf("Buscar en el catálogo de fuentes", "Search the feed directory", "Rechercher dans le catalogue", "Quellenkatalog durchsuchen", "Cerca nel catalogo delle fonti", "Pesquisar no catálogo de fontes"),
        "closeDirectory" to listOf("Cerrar búsqueda de fuentes", "Close feed search", "Fermer la recherche de sources", "Quellensuche schließen", "Chiudi ricerca delle fonti", "Fechar pesquisa de fontes"),
        "directoryQuery" to listOf("Nombre o tema de la fuente", "Feed name or topic", "Nom ou sujet de la source", "Name oder Thema der Quelle", "Nome o argomento della fonte", "Nome ou tema da fonte"),
        "searchDirectory" to listOf("Buscar fuentes", "Search feeds", "Rechercher des sources", "Quellen suchen", "Cerca fonti", "Pesquisar fontes"),
        "emptyDirectory" to listOf("No se encontraron fuentes en el catálogo.", "No feeds found in the directory.", "Aucune source trouvée dans le catalogue.", "Keine Quellen im Katalog gefunden.", "Nessuna fonte trovata nel catalogo.", "Nenhuma fonte encontrada no catálogo."),
        "addResult" to listOf("Añadir fuente: ", "Add feed: ", "Ajouter la source : ", "Quelle hinzufügen: ", "Aggiungi fonte: ", "Adicionar fonte: "),
        "formattedFeed" to listOf("Leer con encabezados y enlaces", "Read with headings and links", "Lire avec titres et liens", "Mit Überschriften und Links lesen", "Leggi con intestazioni e link", "Ler com cabeçalhos e ligações"),
        "fullArticle" to listOf("Leer y guardar el artículo completo", "Read and save full article", "Lire et enregistrer l’article complet", "Vollständigen Artikel lesen und speichern", "Leggi e salva l’articolo completo", "Ler e guardar o artigo completo"),
        "fullUnavailable" to listOf("No se pudo preparar el artículo completo. Puedes abrir el original.", "Could not prepare the full article. You can open the original.", "Impossible de préparer l’article complet. Vous pouvez ouvrir l’original.", "Vollständiger Artikel konnte nicht vorbereitet werden. Das Original kann geöffnet werden.", "Impossibile preparare l’articolo completo. Puoi aprire l’originale.", "Não foi possível preparar o artigo completo. Pode abrir o original."),
        "import" to listOf("Importar fuentes OPML", "Import OPML feeds", "Importer des sources OPML", "OPML-Quellen importieren", "Importa fonti OPML", "Importar fontes OPML"),
        "export" to listOf("Exportar fuentes OPML", "Export OPML feeds", "Exporter les sources OPML", "OPML-Quellen exportieren", "Esporta fonti OPML", "Exportar fontes OPML"),
        "imported" to listOf("Fuentes añadidas: %s.", "Feeds added: %s.", "Sources ajoutées : %s.", "Quellen hinzugefügt: %s.", "Fonti aggiunte: %s.", "Fontes adicionadas: %s."),
        "exported" to listOf("Fuentes exportadas.", "Feeds exported.", "Sources exportées.", "Quellen exportiert.", "Fonti esportate.", "Fontes exportadas."),
        "title" to listOf("Mis fuentes", "My feeds", "Mes sources", "Meine Quellen", "Le mie fonti", "As minhas fontes"),
        "address" to listOf("Dirección del canal o del sitio web", "Feed or website address", "Adresse du flux ou du site", "Feed- oder Website-Adresse", "Indirizzo del feed o del sito", "Endereço do feed ou do site"),
        "folder" to listOf("Carpeta opcional", "Optional folder", "Dossier facultatif", "Optionaler Ordner", "Cartella facoltativa", "Pasta opcional"),
        "add" to listOf("Añadir fuente", "Add feed", "Ajouter une source", "Quelle hinzufügen", "Aggiungi fonte", "Adicionar fonte"),
        "saveFolder" to listOf("Guardar carpeta", "Save folder", "Enregistrer le dossier", "Ordner speichern", "Salva cartella", "Guardar pasta"),
        "saved" to listOf("Fuente guardada.", "Feed saved.", "Source enregistrée.", "Quelle gespeichert.", "Fonte salvata.", "Fonte guardada."),
        "duplicate" to listOf("Esta fuente ya está añadida.", "This feed is already added.", "Cette source est déjà ajoutée.", "Diese Quelle ist bereits vorhanden.", "Questa fonte è già stata aggiunta.", "Esta fonte já foi adicionada."),
        "showSource" to listOf("Ver artículos de ", "Show articles from ", "Voir les articles de ", "Artikel anzeigen von ", "Mostra gli articoli di ", "Ver artigos de "),
        "move" to listOf("Mover a carpeta: ", "Move to folder: ", "Déplacer vers un dossier : ", "In Ordner verschieben: ", "Sposta nella cartella: ", "Mover para pasta: "),
        "disable" to listOf("Desactivar: ", "Disable: ", "Désactiver : ", "Deaktivieren: ", "Disattiva: ", "Desativar: "),
        "enable" to listOf("Activar: ", "Enable: ", "Activer : ", "Aktivieren: ", "Attiva: ", "Ativar: "),
        "remove" to listOf("Quitar fuente: ", "Remove feed: ", "Supprimer la source : ", "Quelle entfernen: ", "Rimuovi fonte: ", "Remover fonte: "),
        "manage" to listOf("Gestionar fuentes", "Manage feeds", "Gérer les sources", "Quellen verwalten", "Gestisci fonti", "Gerir fontes"),
        "sourceFilter" to listOf("Seleccionar fuente", "Select feed", "Choisir une source", "Quelle auswählen", "Seleziona fonte", "Selecionar fonte"),
        "allSources" to listOf("Todas las fuentes", "All feeds", "Toutes les sources", "Alle Quellen", "Tutte le fonti", "Todas as fontes"),
        "refresh" to listOf("Actualizar artículos", "Refresh articles", "Actualiser les articles", "Artikel aktualisieren", "Aggiorna articoli", "Atualizar artigos"),
        "refreshed" to listOf("Fuentes actualizadas.", "Feeds refreshed.", "Sources actualisées.", "Quellen aktualisiert.", "Fonti aggiornate.", "Fontes atualizadas."),
        "loading" to listOf("Consultando fuentes…", "Loading feeds…", "Chargement des sources…", "Quellen werden geladen…", "Caricamento delle fonti…", "A consultar as fontes…"),
        "error" to listOf("No se pudo completar la operación.", "Could not complete the operation.", "Impossible de terminer l’opération.", "Vorgang fehlgeschlagen.", "Impossibile completare l’operazione.", "Não foi possível concluir a operação."),
        "partial" to listOf("Algunas fuentes no respondieron. Se conserva su última copia.", "Some feeds did not respond. Their last copies were kept.", "Certaines sources ne répondent pas. Leurs copies sont conservées.", "Einige Quellen antworten nicht. Ihre Kopien bleiben erhalten.", "Alcune fonti non hanno risposto. Le copie sono state conservate.", "Algumas fontes não responderam. As cópias foram mantidas."),
        "cancel" to listOf("Cancelar", "Cancel", "Annuler", "Abbrechen", "Annulla", "Cancelar"),
        "search" to listOf("Buscar artículos", "Search articles", "Rechercher des articles", "Artikel suchen", "Cerca articoli", "Pesquisar artigos"),
        "all" to listOf("Todos", "All", "Tous", "Alle", "Tutti", "Todos"),
        "unread" to listOf("Sin leer", "Unread", "Non lus", "Ungelesen", "Non letti", "Não lidos"),
        "favorite" to listOf("Favoritos", "Favorites", "Favoris", "Favoriten", "Preferiti", "Favoritos"),
        "empty" to listOf("No hay artículos para mostrar.", "No articles to show.", "Aucun article à afficher.", "Keine Artikel vorhanden.", "Nessun articolo da mostrare.", "Nenhum artigo para mostrar."),
        "original" to listOf("Abrir artículo original", "Open original article", "Ouvrir l’article original", "Originalartikel öffnen", "Apri l’articolo originale", "Abrir artigo original"),
        "markUnread" to listOf("Marcar como no leído", "Mark unread", "Marquer comme non lu", "Als ungelesen markieren", "Segna come non letto", "Marcar como não lido"),
        "markRead" to listOf("Marcar como leído", "Mark read", "Marquer comme lu", "Als gelesen markieren", "Segna come letto", "Marcar como lido"),
        "addFavorite" to listOf("Añadir a favoritos", "Add to favorites", "Ajouter aux favoris", "Zu Favoriten hinzufügen", "Aggiungi ai preferiti", "Adicionar aos favoritos"),
        "removeFavorite" to listOf("Quitar de favoritos", "Remove from favorites", "Retirer des favoris", "Aus Favoriten entfernen", "Rimuovi dai preferiti", "Remover dos favoritos")
    )
    fun get(language: String, key: String): String =
        rows.getValue(key)[languages.indexOf(language).coerceAtLeast(0)]
}


private fun nativeNewsDiscoveryCopy(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Buscando fuentes de noticias…","Finding news feeds…","Recherche de flux d’actualité…","Nachrichtenquellen werden gesucht…","Ricerca delle fonti di notizie…","A procurar fontes de notícias…"),
        listOf("Se han encontrado varias fuentes. Elige una.","Several feeds found. Choose one.","Plusieurs flux trouvés. Choisissez-en un.","Mehrere Quellen gefunden. Wähle eine.","Trovate più fonti. Scegline una.","Foram encontradas várias fontes. Escolhe uma."),
        listOf("No se pudo encontrar o consultar una fuente válida.","No valid feed could be found or loaded.","Aucun flux valide trouvé ou accessible.","Keine gültige Quelle gefunden oder erreichbar.","Nessuna fonte valida trovata o accessibile.","Não foi possível encontrar ou consultar uma fonte válida."),
        listOf("Fuente añadida","Feed added","Flux ajouté","Quelle hinzugefügt","Fonte aggiunta","Fonte adicionada"),
        listOf("Dirección de la web o de la fuente","Website or feed address","Adresse du site ou du flux","Web- oder Feed-Adresse","Indirizzo del sito o della fonte","Endereço do site ou da fonte"),
        listOf("Introduce una dirección web o un dominio válido.","Enter a valid website address or domain.","Saisissez une adresse web ou un domaine valide.","Gib eine gültige Webadresse oder Domain ein.","Inserisci un indirizzo web o un dominio valido.","Introduz um endereço web ou domínio válido."),
        listOf("No se ha encontrado ninguna fuente de noticias compatible en esta web. Puedes introducir la dirección directa de un canal.","No compatible news feed was found on this website. You can enter a direct feed address.","Aucun flux d’actualité compatible n’a été trouvé sur ce site. Vous pouvez saisir l’adresse directe d’un flux.","Auf dieser Website wurde keine kompatible Nachrichtenquelle gefunden. Du kannst eine direkte Feed-Adresse eingeben.","Non è stata trovata alcuna fonte di notizie compatibile su questo sito. Puoi inserire l’indirizzo diretto del feed.","Não foi encontrada nenhuma fonte de notícias compatível neste site. Podes introduzir o endereço direto do canal."),
        listOf("El acceso a esta dirección está restringido. Comprueba la dirección o prueba otra fuente.","Access to this address is restricted. Check the address or try another feed.","L’accès à cette adresse est restreint. Vérifiez l’adresse ou essayez un autre flux.","Der Zugriff auf diese Adresse ist eingeschränkt. Prüfe die Adresse oder versuche eine andere Quelle.","L’accesso a questo indirizzo è limitato. Controlla l’indirizzo o prova un’altra fonte.","O acesso a este endereço está restrito. Verifica o endereço ou tenta outra fonte."),
        listOf("No se pudo acceder a la web. Comprueba la conexión o vuelve a intentarlo.","The website could not be reached. Check the connection or try again.","Le site n’est pas accessible. Vérifiez la connexion ou réessayez.","Die Website war nicht erreichbar. Prüfe die Verbindung oder versuche es erneut.","Impossibile raggiungere il sito. Controlla la connessione o riprova.","Não foi possível aceder ao site. Verifica a ligação ou tenta novamente."),
        listOf("No se pudo completar la búsqueda de fuentes. Vuelve a intentarlo o introduce la dirección directa del canal.","Feed discovery could not be completed. Try again or enter a direct feed address.","La recherche de flux n’a pas pu être terminée. Réessayez ou saisissez l’adresse directe du flux.","Die Suche nach Quellen konnte nicht abgeschlossen werden. Versuche es erneut oder gib die direkte Feed-Adresse ein.","La ricerca delle fonti non è stata completata. Riprova o inserisci l’indirizzo diretto del feed.","Não foi possível concluir a pesquisa de fontes. Tenta novamente ou introduz o endereço direto do canal."),
        listOf("Se han encontrado fuentes, pero la búsqueda no ha podido completarse. Elige una de las disponibles.","Feeds were found, but discovery could not be completed. Choose one of the available feeds.","Des flux ont été trouvés, mais la recherche n’a pas pu être terminée. Choisissez un flux disponible.","Quellen wurden gefunden, aber die Suche konnte nicht abgeschlossen werden. Wähle eine verfügbare Quelle.","Sono state trovate fonti, ma la ricerca non è stata completata. Scegline una disponibile.","Foram encontradas fontes, mas não foi possível concluir a pesquisa. Escolhe uma das disponíveis.")
    )[key][index]
}

