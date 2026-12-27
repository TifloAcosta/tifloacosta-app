package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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

/** Editorial additions (not external news), with the original resource and video destinations. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NativeUpdatesScreen(
    language: String, load: CatalogLoad, loading: Boolean,
    onRefresh: () -> Unit, onOpenVideo: (CatalogItem,String) -> Unit, onBack: () -> Unit
) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val cache=remember(context) { NativeOfflineResources(context.applicationContext) }
    val favorites=remember(context) { NativeContentFavorites(context.applicationContext) }
    fun t(k: String) = NativeUpdatesText.get(language,k)
    fun r(k: String) = NativeEditorialNewsText.get(language,k)
    fun d(k: String) = NativeResourceText.get(language,k)
    fun o(k: String) = OfflineResourceText.get(language,k)
    fun u(k: String) = NativeUiText.get(language,k)
    val entries=remember(load.catalog,language) { NativeUpdatesLogic.latest(load.catalog,language) }
    var selectedResourceId by rememberSaveable { mutableStateOf("") }
    var starred by remember { mutableStateOf(emptyList<Pair<String,String>>()) }
    var notice by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var exportUrl by rememberSaveable { mutableStateOf("") }
    var exportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var menuKey by remember { mutableStateOf("") }
    var refreshed by rememberSaveable { mutableStateOf(false) }
    val busy=job!=null || exportUrl.isNotEmpty()
    val scroll=rememberScrollState()

    fun reloadFavorites() { starred=favorites.list() }
    LaunchedEffect(Unit,selectedResourceId) { reloadFavorites() }

    fun runAction(action: suspend () -> Unit) {
        if (job!=null || exportUrl.isNotEmpty()) return
        notice=u("loading")
        job=scope.launch(start=CoroutineStart.LAZY) {
            try { action() }
            catch(e: CancellationException) { notice=o("cancelled"); throw e }
            catch(_: Exception) { notice=o("error") }
            finally { job=null }
        }
        job?.start()
    }

    val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        val url=exportUrl
        val bytes=exportBytes
        exportUrl=""
        exportBytes=null
        if(uri==null) notice=""
        else if(!NativeOfflineResources.acceptedUrl(url)) notice=o("error")
        else runAction {
            NativeResourceDocumentOps.writeOriginal(context,uri,bytes ?: cache.documentBytes(url))
            notice=d("exported")
        }
    }

    fun saveReader(entry: NativeUpdateEntry) = runAction {
        val exists=NativeResourceDocumentOps.saveReader(context,cache,entry.item)
        notice=d(if(exists) "alreadyReader" else "savedReader")
    }
    fun download(entry: NativeUpdateEntry) = runAction {
        val url=entry.item.readerUrl
        exportBytes=cache.documentBytes(url)
        exportUrl=url
        try { exporter.launch(NativeOfflineResources.shareFilename(url)); notice="" }
        catch(e: Exception) { exportUrl=""; exportBytes=null; throw e }
    }
    fun share(entry: NativeUpdateEntry) {
        if(entry.kind=="resource") runAction {
            NativeResourceShare.share(context,entry.item,language)
            notice=""
        } else {
            if(entry.videoUrl.isBlank()) { notice=o("shareError"); return }
            val send=Intent(Intent.ACTION_SEND).apply {
                type="text/plain"
                putExtra(Intent.EXTRA_TEXT,entry.videoUrl)
                putExtra(Intent.EXTRA_SUBJECT,entry.item.title)
            }
            if(!runCatching { context.startActivity(Intent.createChooser(send,r("share"))) }.isSuccess)
                notice=o("shareError")
        }
    }
    fun youtube(entry: NativeUpdateEntry) {
        if(entry.videoUrl.isBlank()) { notice=o("error"); return }
        val intent=Intent(Intent.ACTION_VIEW,Uri.parse(entry.videoUrl)).setPackage("com.google.android.youtube")
        if(!runCatching { context.startActivity(intent) }.isSuccess && !nativeExternal(context,entry.videoUrl))
            notice=o("error")
    }
    fun favoriteLabel(entry: NativeUpdateEntry)=r(if((entry.kind to entry.item.id) in starred) "removeFavorite" else "addFavorite")
    fun toggleFavorite(entry: NativeUpdateEntry) {
        val active=(entry.kind to entry.item.id) !in starred
        notice=if(favorites.setFavorite(entry.kind,entry.item.id,active))
            NativeFavoritesText.get(language,if(active) "added" else "removed")+": "+entry.item.title
        else NativeFavoritesText.get(language,"error")
        reloadFavorites()
    }
    fun open(entry: NativeUpdateEntry) {
        if(job!=null || exportUrl.isNotEmpty()) return
        notice=""
        if(entry.kind=="resource") selectedResourceId=entry.item.id
        else youtube(entry)
    }

    fun actions(entry: NativeUpdateEntry): List<Pair<String,()->Unit>> = buildList {
        if(entry.kind=="resource") {
            add(d("read") to { open(entry) })
            add(r("saveReader") to { saveReader(entry) })
            add(d("download") to { download(entry) })
        } else {
            add(t("youtube") to { open(entry) })
            add(r("video") to { onOpenVideo(entry.item,entry.videoUrl) })
        }
        add((if(entry.kind=="resource") o("share") else r("share")) to { share(entry) })
        add(favoriteLabel(entry) to { toggleFavorite(entry) })
    }

    if(selectedResourceId.isNotBlank()) {
        key(selectedResourceId) {
            NativeResourcesScreen(language,load.catalog.resources,loading,load.status,load.lastUpdatedMillis,
                onRefresh=onRefresh,onBack={selectedResourceId="";reloadFavorites()},initialResourceId=selectedResourceId)
        }
        return
    }

    fun back() {
        if(job!=null) job?.cancel()
        else if(exportUrl.isEmpty()) onBack()
    }
    BackHandler { back() }

    Scaffold { inner ->
        Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).padding(horizontal=16.dp)) {
            TextButton(onClick={back()}) { Text(u("back")) }
            Text(u("newContent"),style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
            if(notice.isNotEmpty()) Text(notice,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            if(job!=null) TextButton(onClick={job?.cancel()}) { Text(o("cancel")) }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(t("latest"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                if(entries.isEmpty() && !loading) Text(t("empty"))
                entries.forEach { entry ->
                    key(entry.key) {
                        val contextualActions=if(busy) emptyList() else actions(entry).map { (label,action) ->
                            CustomAccessibilityAction(label) {
                                if(job!=null || exportUrl.isNotEmpty()) false else { action(); true }
                            }
                        }
                        Column(Modifier.fillMaxWidth().heightIn(min=48.dp)
                            .combinedClickable(enabled=!busy,role=Role.Button,onClick={open(entry)},onLongClick={menuKey=entry.key})
                            .semantics(mergeDescendants=true) { customActions=contextualActions }
                            .padding(vertical=10.dp)) {
                            Text(entry.item.title,style=MaterialTheme.typography.titleMedium)
                            Text(t(entry.kind),style=MaterialTheme.typography.bodyMedium)
                        }
                        HorizontalDivider()
                    }
                }
                Text(t("update"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                TextButton(enabled=!loading&&!busy,onClick={refreshed=true;onRefresh()}) { Text(t("refresh")) }
                val updateStatus=when {
                    loading -> t("refreshing")
                    load.status.isNotBlank() -> t(if(load.lastUpdatedMillis!=null) "cached" else "failed")
                    refreshed && load.lastUpdatedMillis!=null -> t("updated")
                    else -> ""
                }
                if(updateStatus.isNotEmpty()) Text(updateStatus,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(load.lastUpdatedMillis?.let {
                    d("lastUpdated")+": "+DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT,
                        Locale.forLanguageTag(language)).format(Date(it))
                } ?: d("neverUpdated"))
            }
        }
    }
    entries.firstOrNull { it.key==menuKey }?.let { entry ->
        AlertDialog(onDismissRequest={menuKey=""},title={Text(entry.item.title)},
            text={
                Column(Modifier.heightIn(max=340.dp).verticalScroll(rememberScrollState())) {
                    actions(entry).forEach { (label,action) ->
                        TextButton(enabled=!busy,onClick={menuKey="";action()}) { Text(label) }
                    }
                }
            },
            confirmButton={TextButton(onClick={menuKey=""}) { Text(o("cancel")) }})
    }
}

