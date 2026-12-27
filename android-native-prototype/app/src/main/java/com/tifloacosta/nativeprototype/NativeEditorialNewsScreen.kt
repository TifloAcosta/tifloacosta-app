package com.tifloacosta.nativeprototype

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun NativeEditorialNewsScreen(
    language: String, news: List<CatalogItem>, loading: Boolean, loadStatus: String,
    onRefresh: () -> Unit, onPersonal: () -> Unit, onMedia: (Int) -> Unit,
    onVideo: (CatalogItem, String) -> Unit, onBack: () -> Unit, initialNewsId: String = ""
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { NativeEditorialNewsReadingStore(context.applicationContext) }
    val favorites = remember(context) { NativeContentFavorites(context.applicationContext) }
    fun t(key: String) = NativeEditorialNewsText.get(language,key)
    fun u(key: String) = NativeUiText.get(language,key)
    fun n(key: String) = NativeNewsResourcesStrings.get(language,key)
    val error = NativeMusicText.get(language,"error")
    val feedListState = rememberLazyListState()
    val activityListState = rememberLazyListState()
    var page by rememberSaveable { mutableStateOf(if(initialNewsId.isBlank()) "feed" else "article") }
    var returnPage by rememberSaveable { mutableStateOf(if(initialNewsId.isBlank()) "feed" else "external") }
    var activityMode by rememberSaveable { mutableStateOf("later") }
    var selectedId by rememberSaveable { mutableStateOf(initialNewsId) }
    var initialRecorded by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("") }
    var selectedLang by rememberSaveable { mutableStateOf("app") }
    var query by rememberSaveable { mutableStateOf("") }
    var visibleCount by rememberSaveable { mutableIntStateOf(10) }
    var notice by remember { mutableStateOf("") }
    var later by remember { mutableStateOf(emptyList<CatalogItem>()) }
    var history by remember { mutableStateOf(emptyList<CatalogItem>()) }
    var starred by remember { mutableStateOf(emptyList<Pair<String,String>>()) }
    var clearConfirm by remember { mutableStateOf(false) }
    var confirmTranslation by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    fun reloadActivity() {
        later = store.later()
        history = store.history()
        starred = favorites.list()
    }
    fun changeActivity(action: () -> Unit) {
        try { action(); reloadActivity() }
        catch (_: Exception) { notice = error }
    }
    LaunchedEffect(Unit) { changeActivity {} }
    val indexed = remember(news) { news.associateBy { it.id } }
    val scoped = remember(news,selectedLang,language) { NativeEditorialNewsLogic.languageScope(news,selectedLang,language) }
    val categories = remember(scoped) { listOf("","all") + CatalogLogic.newsCategories(scoped) }
    val sources = remember(scoped) { listOf("") + NativeEditorialNewsLogic.sources(scoped) }
    LaunchedEffect(loading,categories,sources) {
        if(!loading) {
            if(category !in categories) category = ""
            if(source !in sources) source = ""
        }
    }
    val categoryLabels = listOf(u("chooseCategory"),u("allCategories")) + categories.drop(2).map {
        NativeNewsResourcesStrings.categoryLabel(language,it)
    }
    val languages = listOf(t("appLanguage"),n("allLanguages"),"Español","English","Português","Français","Italiano","Deutsch")
    val hasFilter = category.isNotEmpty() || source.isNotEmpty() || query.isNotBlank()
    var results by remember { mutableStateOf(emptyList<CatalogItem>()) }
    var matching by remember { mutableStateOf(true) }
    LaunchedEffect(scoped,category,source,query) {
        matching = true
        results = withContext(Dispatchers.Default) {
            NativeEditorialNewsLogic.matching(scoped,category,source,query).distinctBy { it.id }
        }
        matching = false
    }
    val item = indexed[selectedId] ?: (later+history).firstOrNull { it.id == selectedId }
    LaunchedEffect(initialNewsId,item) {
        if(initialNewsId.isNotBlank() && !initialRecorded && item!=null) {
            initialRecorded=true
            changeActivity { store.opened(item) }
        }
    }
    // A reference remains usable when its article has left the current catalogue.
    val body = item?.let(NativeEditorialNewsLogic::body).orEmpty()
    var translation by remember(selectedId,body,language) { mutableStateOf("") }
    var translating by remember(selectedId,body,language) { mutableStateOf(false) }
    var translateRequested by remember(selectedId,body,language) { mutableStateOf(false) }
    LaunchedEffect(translateRequested,selectedId,body,language) {
        if (!translateRequested || item == null) return@LaunchedEffect
        translating = true
        try {
            translation = NativeReaderTranslation.translate(body,item.language,language) { _,_ -> }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { notice = error }
        finally { translating = false; translateRequested = false }
    }
    fun back() {
        if (page == "article") {
            confirmTranslation = false
            translateRequested = false
            if(returnPage=="external") onBack() else { selectedId = ""; page = returnPage }
        } else if (page == "activity") page = "feed" else onBack()
        notice = ""
    }
    BackHandler { back() }
    fun openArticle(entry: CatalogItem) {
        returnPage = page
        changeActivity { store.opened(entry) }
        selectedId = entry.id
        page = "article"
    }
    fun toggleLater(entry: CatalogItem) = changeActivity {
        notice = t(if(store.toggleLater(entry)) "addedLater" else "removedLater")
    }
    fun favoriteLabel(entry: CatalogItem) = t(if (("news" to entry.id) in starred) "removeFavorite" else "addFavorite")
    fun toggleFavorite(entry: CatalogItem) = changeActivity {
        val active = ("news" to entry.id) !in starred
        notice = NativeFavoritesText.get(language,
            if(favorites.setFavorite("news",entry.id,active)) { if(active) "added" else "removed" } else "error")
    }
    fun laterLabel(entry: CatalogItem) = t(if(later.any { it.id == entry.id }) "removeLater" else "addLater")
    fun textFor(entry: CatalogItem): String = listOf(
        entry.title, entry.sourceName, NativeEditorialNewsLogic.publication(entry,language).orEmpty(),
        if(NativeEditorialNewsLogic.isSummaryOnly(entry)) t("summaryOnly") else "",
        NativeEditorialNewsLogic.body(entry),entry.url.takeIf(MediaLogic::validWebUrl).orEmpty()
    ).filter { it.isNotBlank() }.joinToString("\n\n")
    fun share(entry: CatalogItem, full: Boolean) {
        try {
            val value = if(full) textFor(entry) else entry.url
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type="text/plain"
                putExtra(Intent.EXTRA_TEXT,value)
            },t("share")))
        } catch (_: Exception) { notice = error }
    }
    fun original(entry: CatalogItem) { if (!nativeExternal(context,entry.url)) notice = error }
    fun saveReader(entry: CatalogItem) {
        if(saving || NativeEditorialNewsLogic.body(entry).isBlank()) return
        val content = textFor(entry)
        saving = true
        scope.launch {
            try {
                val exists = withContext(Dispatchers.IO) {
                    val reader = NativeReaderStore(context.applicationContext)
                    val title = entry.title.take(180)
                    val duplicate = reader.list().any {
                        it.title == title && runCatching { reader.read(it).trim() == content.trim() }.getOrDefault(false)
                    }
                    if(!duplicate) reader.importBytes(title,"txt",content.toByteArray(Charsets.UTF_8))
                    duplicate
                }
                notice = t(if(exists) "alreadyReader" else "savedReader")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = error }
            finally { saving = false }
        }
    }
    @Composable fun ArticleRow(entry: CatalogItem, historyRow: Boolean = false) {
        val actions = buildList {
            add(CustomAccessibilityAction(t("read")) { openArticle(entry); true })
            if(NativeEditorialNewsLogic.canTranslate(entry,language))
                add(CustomAccessibilityAction(t("translate")) {
                    openArticle(entry); confirmTranslation = true; true
                })
            add(CustomAccessibilityAction(laterLabel(entry)) { toggleLater(entry); true })
            add(CustomAccessibilityAction(favoriteLabel(entry)) { toggleFavorite(entry); true })
            if(MediaLogic.validWebUrl(entry.url)) {
                add(CustomAccessibilityAction(t("original")) { original(entry); true })
                add(CustomAccessibilityAction(t("share")) { share(entry,false); true })
            }
            if(NativeEditorialNewsLogic.body(entry).isNotBlank()) {
                add(CustomAccessibilityAction(t("shareText")) { share(entry,true); true })
                add(CustomAccessibilityAction(t("saveReader")) { saveReader(entry); true })
            }
            if(historyRow) add(CustomAccessibilityAction(t("removeHistory")) {
                changeActivity { store.removeHistory(entry.id) }; true
            })
        }
        Column(Modifier.fillMaxWidth().heightIn(min=48.dp)
            .clickable(role=Role.Button) { openArticle(entry) }
            .semantics(mergeDescendants=true) { customActions=actions }.padding(vertical=10.dp)) {
            Text(entry.title,style=MaterialTheme.typography.titleMedium)
            Text(t("publisher")+": "+entry.sourceName.ifBlank { t("sourceUnknown") },style=MaterialTheme.typography.bodyMedium)
            NativeEditorialNewsLogic.publication(entry,language)?.let {
                Text(t("published")+": "+it,style=MaterialTheme.typography.bodySmall)
            }
        }
        HorizontalDivider()
    }
    Scaffold { inner ->
        Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).padding(horizontal=16.dp)) {
            TextButton(onClick={back()}) { Text(u("back")) }
            Text(when(page) { "activity" -> t("activity"); "article" -> t("article"); else -> u("news") },
                style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
            if(notice.isNotEmpty()) Text(notice,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            key(page,selectedId) {
                val listState = when(page) {
                    "feed" -> feedListState
                    "activity" -> activityListState
                    else -> rememberLazyListState()
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f),state=listState,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    when(page) {
                        "activity" -> {
                            item {
                                ReaderCompactChoice(t("activity"),listOf(t("later"),t("history")),if(activityMode=="later") 0 else 1) {
                                    activityMode=if(it==0) "later" else "history"
                                }
                                if(activityMode=="history" && history.isNotEmpty())
                                    TextButton(onClick={clearConfirm=true}) { Text(t("clearHistory")) }
                            }
                            val entries = if(activityMode=="later") later else history
                            if(entries.isEmpty()) item { Text(t("empty")) }
                            items(entries,key={it.id}) { entry ->
                                val resolved = indexed[entry.id] ?: entry
                                ArticleRow(resolved,activityMode=="history")
                                TextButton(onClick={
                                    if(activityMode=="later") toggleLater(resolved)
                                    else changeActivity { store.removeHistory(entry.id) }
                                }) { Text((if(activityMode=="later") t("removeLater") else t("removeHistory"))+": "+entry.title) }
                            }
                        }
                        "article" -> {
                            val entry = item
                            if(entry == null) item { Text(if(loading) u("loading") else t("archive")) }
                            else {
                                item {
                                    Text(entry.title,style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
                                    Text(t("publisher")+": "+entry.sourceName.ifBlank { t("sourceUnknown") })
                                    NativeEditorialNewsLogic.publication(entry,language)?.let { Text(t("published")+": "+it) }
                                    if(entry.categories.isNotEmpty()) Text(n("category")+": "+entry.categories.joinToString(", ") {
                                        NativeNewsResourcesStrings.categoryLabel(language,it)
                                    })
                                    if(entry.id !in indexed) Text(t("archive"))
                                    else if(NativeEditorialNewsLogic.isSummaryOnly(entry)) Text(t("summaryOnly"))
                                }
                                if(body.isBlank()) item { Text(t("noText")) }
                                else items(body.split(Regex("\\n+")).filter { it.isNotBlank() }) { paragraph -> Text(paragraph) }
                                item {
                                    OutlinedButton(onClick={toggleLater(entry)},modifier=Modifier.fillMaxWidth()) { Text(laterLabel(entry)) }
                                    OutlinedButton(onClick={toggleFavorite(entry)},modifier=Modifier.fillMaxWidth()) { Text(favoriteLabel(entry)) }
                                    if(MediaLogic.validWebUrl(entry.url)) {
                                        OutlinedButton(onClick={original(entry)},modifier=Modifier.fillMaxWidth()) { Text(t("original")) }
                                        OutlinedButton(onClick={share(entry,false)},modifier=Modifier.fillMaxWidth()) { Text(t("share")) }
                                    }
                                    if(body.isNotBlank()) {
                                        OutlinedButton(onClick={share(entry,true)},modifier=Modifier.fillMaxWidth()) { Text(t("shareText")) }
                                        OutlinedButton(onClick={saveReader(entry)},enabled=!saving,modifier=Modifier.fillMaxWidth()) { Text(t("saveReader")) }
                                        if(NativeEditorialNewsLogic.canTranslate(entry,language)) {
                                            Text(t("translationNotice"))
                                            OutlinedButton(onClick={translateRequested=true},enabled=!translating,modifier=Modifier.fillMaxWidth()) { Text(t("translate")) }
                                            if(translating) {
                                                Text(u("loading"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                                                TextButton(onClick={translateRequested=false}) { Text(NativeMusicText.get(language,"cancel")) }
                                            }
                                        }
                                    }
                                }
                                if(translation.isNotBlank()) {
                                    item { Text(t("translation"),style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics { heading() }) }
                                    items(translation.split(Regex("\\n+")).filter { it.isNotBlank() }) { Text(it) }
                                }
                                items(NativeEditorialNewsLogic.linkedVideos(entry)) { url ->
                                    OutlinedButton(onClick={onVideo(entry,url)},modifier=Modifier.fillMaxWidth()) { Text(t("video")+": "+url.substringAfter("v=")) }
                                }
                            }
                        }
                        else -> {
                            item {
                                OutlinedTextField(query,{query=it.take(160); visibleCount=10},label={Text(t("search"))},
                                    singleLine=true,modifier=Modifier.fillMaxWidth())
                                NativeHomeDestinationRow(NativePersonalNewsText.get(language,"title"),onClick=onPersonal)
                                Text(t("readings"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                                NativeHomeDestinationRow(t("activity")) { page="activity" }
                                ReaderCompactChoice(t("format"),listOf(t("chooseFormat"))+listOf("mediaPodcasts","mediaChannels","mediaAll").map(::n),0) {
                                    if(it>0) onMedia(it)
                                }
                                ReaderCompactChoice(n("category"),categoryLabels,categories.indexOf(category).coerceAtLeast(0)) {
                                    category=categories[it]; visibleCount=10
                                }
                                Text(t("filters"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                                ReaderCompactChoice(t("newsLanguage"),languages,NativeEditorialNewsLogic.languageCodes.indexOf(selectedLang).coerceAtLeast(0)) {
                                    selectedLang=NativeEditorialNewsLogic.languageCodes[it]; category=""; source=""; visibleCount=10
                                }
                                ReaderCompactChoice(t("source"),listOf(n("allSources"))+sources.drop(1),sources.indexOf(source).coerceAtLeast(0)) {
                                    source=sources[it]; visibleCount=10
                                }
                                TextButton(onClick=onRefresh,enabled=!loading) { Text(t("refresh")) }
                                if(loading || matching) Text(u("loading"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                                else if(loadStatus.isNotBlank()) Text(loadStatus)
                                if(hasFilter && !matching) {
                                    Text(t("results"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                                    Text(if(results.isEmpty()) u("noResults") else "${results.size} ${n("result")}",
                                        modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                                }
                            }
                            if(hasFilter && !matching) {
                                items(results.take(visibleCount),key={it.id}) { ArticleRow(it) }
                                if(results.size > visibleCount) item {
                                    Button(onClick={visibleCount+=10},modifier=Modifier.fillMaxWidth()) { Text(u("more")) }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
    if(confirmTranslation) AlertDialog(
        onDismissRequest={confirmTranslation=false},title={Text(t("translate"))},
        text={Text(t("translationNotice"))},
        confirmButton={TextButton(onClick={confirmTranslation=false; translateRequested=true}) { Text(t("translate")) }},
        dismissButton={TextButton(onClick={confirmTranslation=false}) { Text(NativeMusicText.get(language,"cancel")) }})
    if(clearConfirm) AlertDialog(onDismissRequest={clearConfirm=false},title={Text(t("clearHistory"))},
        text={Text(t("historyConfirm"))},confirmButton={TextButton(onClick={
            clearConfirm=false; changeActivity { store.clearHistory() }
        }) { Text(t("clearHistory")) }},dismissButton={TextButton(onClick={clearConfirm=false}) {
            Text(NativeMusicText.get(language,"cancel"))
        }})
}

