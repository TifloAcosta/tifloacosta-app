package com.tifloacosta.nativeprototype

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Resource navigation, reading activity and original-document operations. */
@Composable
internal fun NativeResourcesScreen(
    language: String, resources: List<CatalogItem>, loading: Boolean, loadStatus: String,
    lastUpdatedMillis: Long?, onRefresh: () -> Unit, onBack: () -> Unit,
    initialResourceId: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cache = remember(context) { NativeOfflineResources(context.applicationContext) }
    val activity = remember(context) { NativeEditorialNewsReadingStore(context.applicationContext,"resource") }
    val favorites = remember(context) { NativeContentFavorites(context.applicationContext) }
    fun t(k: String) = NativeResourceText.get(language,k)
    fun r(k: String) = NativeEditorialNewsText.get(language,k)
    fun o(k: String) = OfflineResourceText.get(language,k)
    fun u(k: String) = NativeUiText.get(language,k)
    fun n(k: String) = NativeNewsResourcesStrings.get(language,k)

    var page by rememberSaveable { mutableStateOf(if(initialResourceId.isBlank()) "browse" else "detail") }
    var returnPage by rememberSaveable { mutableStateOf(if(initialResourceId.isBlank()) "browse" else "external") }
    var selectedId by rememberSaveable { mutableStateOf(initialResourceId) }
    var initialReadStarted by rememberSaveable { mutableStateOf(false) }
    var selectedLanguage by rememberSaveable { mutableStateOf("app") }
    var category by rememberSaveable { mutableStateOf("") }
    var path by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var folderQuery by rememberSaveable { mutableStateOf("") }
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    var activityMode by rememberSaveable { mutableStateOf("later") }
    var later by remember { mutableStateOf(emptyList<CatalogItem>()) }
    var history by remember { mutableStateOf(emptyList<CatalogItem>()) }
    var starred by remember { mutableStateOf(emptyList<Pair<String,String>>()) }
    var saved by remember { mutableStateOf(emptySet<String>()) }
    var notice by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var reading by remember { mutableStateOf<Pair<CatalogItem,String>?>(null) }
    var removeCopy by remember { mutableStateOf<CatalogItem?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    // Preserve the selected original URL over a configuration change while the system picker is open.
    var exportUrl by rememberSaveable { mutableStateOf("") }
    var exportBytes by remember { mutableStateOf<ByteArray?>(null) }
    val busy = job != null || exportUrl.isNotEmpty()
    val browseState = rememberLazyListState()
    val activityState = rememberLazyListState()
    val folderStates = rememberSaveableStateHolder()
    val indexed = remember(resources) { resources.map(NativeResourceLogic::document).associateBy { it.id } }

    fun updateActivity(action: () -> Unit = {}) {
        try {
            action()
            later = activity.later()
            history = activity.history()
            starred = favorites.list()
        } catch (_: Exception) { notice = o("error") }
    }
    LaunchedEffect(Unit) { updateActivity() }
    LaunchedEffect(resources,later,history) {
        saved = cache.savedUrls((indexed.values + later + history).map { it.readerUrl })
    }

    val scoped = remember(resources,selectedLanguage,language,savedOnly,saved) {
        NativeResourceLogic.scope(resources,selectedLanguage,language,savedOnly,saved)
    }
    val tree = remember(scoped,resources) { CatalogLogic.resourceTree(scoped,resources) }
    val categories = remember(scoped) { CatalogLogic.resourceCategories(scoped) }
    val categoryTree = remember(tree,category) { tree.filter { it.category == category } }
    val searchText = if (path.isEmpty()) query else folderQuery
    val searching = searchText.isNotBlank()
    val hasSelection = category.isNotEmpty() || searching || savedOnly
    val folders = remember(categoryTree,path,searching) {
        if (searching) emptyList() else CatalogLogic.resourceChildren(categoryTree,path)
    }
    val documents = remember(tree,categoryTree,category,path,searchText,savedOnly,language) {
        when {
            searching -> NativeResourceLogic.search(tree,category,path,searchText,language)
            savedOnly && category.isEmpty() -> NativeResourceLogic.sorted(tree,language)
            else -> NativeResourceLogic.visibleDocuments(categoryTree,path,language)
        }
    }
    val selection = remember(categoryTree,path,documents,searching,savedOnly,category) {
        if (searching || (savedOnly && category.isEmpty())) documents
        else NativeResourceLogic.descendants(categoryTree,path)
    }
    fun discardFolderStack() {
        for (depth in 1..path.size) folderStates.removeState(NativeResourceLogic.folderStateKey(category,path.take(depth)))
        path=arrayListOf()
        folderQuery=""
    }
    LaunchedEffect(loading,categories,category,categoryTree,path) {
        if(!loading) {
            if(category.isNotEmpty() && category !in categories) { discardFolderStack(); category="" }
            else if(path.isNotEmpty() && NativeResourceLogic.descendants(categoryTree,path).isEmpty()) {
                discardFolderStack()
            }
        }
    }

    fun operation(action: suspend () -> Unit) {
        if (job != null || exportUrl.isNotEmpty()) return
        notice = u("loading")
        job = scope.launch(start=CoroutineStart.LAZY) {
            try { action() }
            catch (e: CancellationException) { notice=o("cancelled"); throw e }
            catch (_: Exception) { notice=o("error") }
            finally { job=null }
        }
        job?.start()
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        val url = exportUrl
        val prepared = exportBytes
        exportUrl=""
        exportBytes=null
        if(uri == null) notice=""
        else if (!NativeOfflineResources.acceptedUrl(url)) notice=o("error")
        else operation {
            val bytes=prepared ?: cache.documentBytes(url)
            NativeResourceDocumentOps.writeOriginal(context,uri,bytes)
            notice=t("exported")
        }
    }
    fun export(entry: CatalogItem) = operation {
        val bytes = cache.documentBytes(entry.readerUrl)
        exportBytes=bytes
        exportUrl=entry.readerUrl
        try { exporter.launch(NativeOfflineResources.shareFilename(entry.readerUrl)); notice="" }
        catch(e: Exception) { exportUrl=""; exportBytes=null; throw e }
    }
    fun saveReader(entry: CatalogItem) = operation {
        val duplicate=NativeResourceDocumentOps.saveReader(context,cache,entry)
        notice=t(if(duplicate) "alreadyReader" else "savedReader")
    }
    fun saveOffline(entries: List<CatalogItem>) = operation {
        val urls=entries.map { it.readerUrl }.filter(NativeOfflineResources::acceptedUrl).distinct().filterNot { it in saved }
        var successes=0
        var failures=0
        try {
            for ((index,url) in urls.withIndex()) {
                notice="${o("save")}: ${index+1} / ${urls.size}"
                try { cache.save(url); saved=saved+url; successes++ }
                catch(e: CancellationException) { throw e }
                catch(_: Exception) { failures++ }
            }
            notice=o("saved")+": $successes / ${urls.size}"+if(failures>0) ". "+o("error")+": $failures" else ""
        } catch(e: CancellationException) { throw e }
    }
    fun laterLabel(entry: CatalogItem)=r(if(later.any { it.id==entry.id }) "removeLater" else "addLater")
    fun starLabel(entry: CatalogItem)=r(if(("resource" to entry.id) in starred) "removeFavorite" else "addFavorite")
    fun toggleLater(entry: CatalogItem) = updateActivity { activity.toggleLater(entry) }
    fun toggleStar(entry: CatalogItem) = updateActivity { favorites.toggle("resource",entry.id) }
    fun original(entry: CatalogItem) {
        val target=entry.url.takeIf(MediaLogic::validWebUrl) ?: entry.readerUrl
        if(!nativeExternal(context,target)) notice=o("error")
    }
    fun read(entry: CatalogItem, offline: Boolean = false) = operation {
        val html = if(offline) cache.read(entry.readerUrl) ?: error("No offline copy")
            else cache.documentBytes(entry.readerUrl).toString(Charsets.UTF_8)
        reading=entry to html
        updateActivity { activity.opened(entry) }
        if(notice!=o("error")) notice=""
    }
    fun open(entry: CatalogItem, readNow: Boolean = true) {
        if (job!=null || exportUrl.isNotEmpty()) return
        returnPage=page
        selectedId=entry.id
        page="detail"
        notice=""
        if(readNow && NativeOfflineResources.acceptedUrl(entry.readerUrl)) read(entry)
    }
    fun back() {
        when {
            job != null -> job?.cancel()
            reading != null -> {
                reading=null; notice=""
                if(returnPage=="external") onBack() else page=returnPage
            }
            page=="detail" -> {
                notice=""
                if(returnPage=="external") onBack() else page=returnPage
            }
            page=="activity" -> { page="browse"; notice="" }
            path.isNotEmpty() -> {
                folderStates.removeState(NativeResourceLogic.folderStateKey(category,path))
                path=ArrayList(path.dropLast(1)); folderQuery=""; notice=""
            }
            else -> onBack()
        }
    }

    // A deep link into a resource uses exactly the same document, actions and history.
    LaunchedEffect(initialResourceId,indexed,later,history) {
        if(initialResourceId.isNotBlank() && !initialReadStarted) {
            val entry=indexed[initialResourceId] ?: (later+history).firstOrNull { it.id==initialResourceId }
            if(entry!=null) {
                initialReadStarted=true
                if(NativeOfflineResources.acceptedUrl(entry.readerUrl)) read(entry)
            }
        }
    }

    @Composable fun ResourceRow(entry: CatalogItem, historyRow: Boolean=false) {
        val hasDocument=NativeOfflineResources.acceptedUrl(entry.readerUrl)
        val actions=buildList {
            add(CustomAccessibilityAction(t("actions")) { if(busy) false else { open(entry,false); true } })
            add(CustomAccessibilityAction(laterLabel(entry)) { toggleLater(entry); true })
            add(CustomAccessibilityAction(starLabel(entry)) { toggleStar(entry); true })
            if(hasDocument && !busy) {
                add(CustomAccessibilityAction(r("saveReader")) { saveReader(entry); true })
                add(CustomAccessibilityAction(t("download")) { export(entry); true })
                add(CustomAccessibilityAction(o("share")) { operation { NativeResourceShare.share(context,entry,language); notice="" }; true })
                if(entry.readerUrl in saved) add(CustomAccessibilityAction(o("delete")) { removeCopy=entry; true })
                else add(CustomAccessibilityAction(o("save")) { saveOffline(listOf(entry)); true })
            }
            if(historyRow) add(CustomAccessibilityAction(r("removeHistory")) { updateActivity { activity.removeHistory(entry.id) }; true })
        }
        Column(Modifier.fillMaxWidth().heightIn(min=48.dp)
            .clickable(enabled=!busy,role=Role.Button) { open(entry) }
            .semantics(mergeDescendants=true) { customActions=actions }.padding(vertical=10.dp)) {
            Text(entry.title,style=MaterialTheme.typography.titleMedium)
            if(entry.readerUrl in saved) Text(o("saved"),style=MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider()
    }
    BackHandler { back() }
    reading?.let { (entry,html) ->
        Scaffold { inner ->
            Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner)) {
                NativeOfflineResourceScreen(entry,html,language,onActions={ reading=null; page="detail" },onBack={back()})
            }
        }
        return
    }

    val entry = indexed[selectedId] ?: (later+history).firstOrNull { it.id==selectedId }
    Scaffold { inner ->
        Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).padding(horizontal=16.dp)) {
            TextButton(onClick={back()}) { Text(u("back")) }
            Text(when(page) { "activity" -> r("activity"); "detail" -> t("actions"); else -> u("resources") },
                style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
            if(notice.isNotEmpty()) Text(notice,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            if(job!=null) TextButton(onClick={job?.cancel()}) { Text(o("cancel")) }
            val listContent: @Composable () -> Unit = {
              key(page,if(page=="browse") NativeResourceLogic.folderStateKey(category,path) else selectedId) {
                val state=when(page) {
                    "browse" -> if(path.isEmpty()) browseState else rememberLazyListState()
                    "activity" -> activityState
                    else -> rememberLazyListState()
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f),state=state,
                    verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    when(page) {
                        "activity" -> {
                            item {
                                ReaderCompactChoice(r("activity"),listOf(r("later"),r("history")),if(activityMode=="later") 0 else 1) {
                                    activityMode=if(it==0) "later" else "history"
                                }
                                if(activityMode=="history" && history.isNotEmpty())
                                    TextButton(onClick={clearConfirm=true}) { Text(r("clearHistory")) }
                            }
                            val entries=if(activityMode=="later") later else history
                            if(entries.isEmpty()) item { Text(t("empty")) }
                            items(entries,key={it.id}) { ref ->
                                val resolved=indexed[ref.id] ?: ref
                                ResourceRow(resolved,activityMode=="history")
                                TextButton(onClick={
                                    if(activityMode=="later") toggleLater(resolved)
                                    else updateActivity { activity.removeHistory(ref.id) }
                                }) { Text((if(activityMode=="later") r("removeLater") else r("removeHistory"))+": "+ref.title) }
                            }
                        }
                        "detail" -> {
                            item {
                                if(entry==null) Text(if(loading) u("loading") else t("archive"))
                                else {
                                    Text(entry.title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics { heading() })
                                    if(entry.id !in indexed) Text(t("archive"))
                                    if(entry.summary.isNotBlank()) Text(entry.summary)
                                    val document=NativeOfflineResources.acceptedUrl(entry.readerUrl)
                                    if(document) {
                                        Button(onClick={read(entry)},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text(t("read")) }
                                        OutlinedButton(onClick={saveReader(entry)},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text(r("saveReader")) }
                                        OutlinedButton(onClick={export(entry)},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text(t("download")) }
                                        OutlinedButton(onClick={operation { NativeResourceShare.share(context,entry,language); notice="" }},
                                            enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text(o("share")) }
                                        if(entry.readerUrl in saved) {
                                            OutlinedButton(onClick={read(entry,true)},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text(o("read")) }
                                            OutlinedButton(onClick={removeCopy=entry},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text(o("delete")) }
                                        } else OutlinedButton(onClick={saveOffline(listOf(entry))},enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text(o("save")) }
                                    } else Text(t("unavailable"))
                                    OutlinedButton(onClick={toggleLater(entry)},modifier=Modifier.fillMaxWidth()) { Text(laterLabel(entry)) }
                                    OutlinedButton(onClick={toggleStar(entry)},modifier=Modifier.fillMaxWidth()) { Text(starLabel(entry)) }
                                    if(MediaLogic.validWebUrl(entry.url) || document)
                                        TextButton(onClick={original(entry)}) { Text(r("original")) }
                                }
                            }
                        }
                        else -> {
                            if(path.isEmpty()) {
                                item {
                                    OutlinedTextField(value=query,onValueChange={query=it.take(160)},enabled=!busy,
                                        label={Text(t("search"))},modifier=Modifier.fillMaxWidth(),singleLine=true)
                                    Text(r("readings"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                                    NativeHomeDestinationRow(r("activity")) { if(!busy) {page="activity";notice=""} }
                                    Text(t("content"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                                    TextButton(onClick=onRefresh,enabled=!loading&&!busy) { Text(o("refresh")) }
                                    Text(lastUpdatedMillis?.let {
                                        t("lastUpdated")+": "+DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT,
                                            Locale.forLanguageTag(language)).format(Date(it))
                                    } ?: t("neverUpdated"))
                                    if(loading) Text(u("loading"))
                                    if(loadStatus.isNotEmpty()) Text(loadStatus)
                                    TextButton(enabled=!busy,onClick={savedOnly=!savedOnly;category="";path=arrayListOf();query="";folderQuery=""}) {
                                        Text(o(if(savedOnly) "all" else "onlySaved"))
                                    }
                                    Text(t("filters"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                                    ReaderCompactChoice(t("language"),listOf(r("appLanguage"),n("allLanguages"),"Español","English","Português","Français","Italiano","Deutsch"),
                                        NativeEditorialNewsLogic.languageCodes.indexOf(selectedLanguage).coerceAtLeast(0),enabled=!busy) {
                                        selectedLanguage=NativeEditorialNewsLogic.languageCodes[it];category="";path=arrayListOf();folderQuery=""
                                    }
                                    ReaderCompactChoice(n("category"),listOf(u("chooseCategory"))+
                                        categories.map { NativeNewsResourcesStrings.categoryLabel(language,it) },
                                        (categories.indexOf(category)+1).coerceAtLeast(0),enabled=!busy) {
                                        category=categories.getOrNull(it-1).orEmpty();path=arrayListOf();folderQuery=""
                                    }
                                }
                            } else item {
                                Text(path.joinToString(" / "),style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics { heading() })
                                OutlinedTextField(value=folderQuery,onValueChange={folderQuery=it.take(160)},enabled=!busy,
                                    label={Text(t("folderSearch"))},modifier=Modifier.fillMaxWidth(),singleLine=true)
                            }
                            if(hasSelection && !loading) {
                                if(selection.any { NativeOfflineResources.acceptedUrl(it.readerUrl) && it.readerUrl !in saved })
                                    item { TextButton(enabled=!busy,onClick={saveOffline(selection)}) { Text(o("batch")) } }
                                item {
                                    if(searching || path.isEmpty())
                                        Text(if(searching) t("searchResults")
                                            else category.ifBlank { o("onlySaved") },
                                            style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                                    Text("${folders.size+documents.size} "+n("result"),
                                        modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                                }
                                if(documents.isEmpty() && folders.isEmpty()) item { Text(u("noResults")) }
                                items(folders,key={"folder:"+it}) { folder ->
                                    NativeHomeDestinationRow(folder) { if(!busy) {path=ArrayList(path+folder);folderQuery=""} }
                                }
                                items(documents,key={"resource:"+it.id}) { doc -> ResourceRow(doc) }
                            }
                        }
                    }
                }
              }
            }
            if(page=="browse" && path.isNotEmpty()) {
                folderStates.SaveableStateProvider(NativeResourceLogic.folderStateKey(category,path)) { listContent() }
            } else listContent()
        }
    }
    if(clearConfirm) AlertDialog(onDismissRequest={clearConfirm=false},title={Text(r("clearHistory"))},
        text={Text(t("historyConfirm"))},confirmButton={TextButton(onClick={clearConfirm=false;updateActivity { activity.clearHistory() }}) {Text(r("clearHistory"))}},
        dismissButton={TextButton(onClick={clearConfirm=false}) {Text(o("cancel"))}})
    removeCopy?.let { ref ->
        AlertDialog(onDismissRequest={removeCopy=null},title={Text(o("delete"))},text={Text(ref.title)},
            confirmButton={TextButton(onClick={removeCopy=null;operation {cache.remove(ref.readerUrl);saved=saved-ref.readerUrl;notice=o("deleted")}}) {Text(o("delete"))}},
            dismissButton={TextButton(onClick={removeCopy=null}) {Text(o("cancel"))}})
    }
}

