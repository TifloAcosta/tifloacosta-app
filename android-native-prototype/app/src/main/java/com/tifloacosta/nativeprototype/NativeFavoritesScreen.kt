package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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

/** Global editorial favorites; unrelated to the reader library or YouTube's account collections. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NativeFavoritesScreen(language: String, load: CatalogLoad, loading: Boolean,
    onRefresh: () -> Unit, onOpenVideo: (CatalogItem,String) -> Unit, onBack: () -> Unit) {
    val context=LocalContext.current
    val store=remember(context) { NativeContentFavorites(context.applicationContext) }
    fun t(k: String)=NativeFavoritesText.get(language,k)
    fun u(k: String)=NativeUiText.get(language,k)
    var refs by remember { mutableStateOf(emptyList<Pair<String,String>>()) }
    var readError by remember { mutableStateOf(false) }
    var refsLoaded by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var selectedKind by rememberSaveable { mutableStateOf("") }
    var selectedId by rememberSaveable { mutableStateOf("") }
    var menuKey by remember { mutableStateOf("") }
    val scroll=rememberLazyListState()
    fun reload() {
        try { refs=store.readReferences(); readError=false }
        catch(_: Exception) { readError=true }
        finally { refsLoaded=true }
    }
    LaunchedEffect(Unit,selectedKind,selectedId) { reload() }
    val selection=remember(load.catalog,refs,language) { NativeFavoritesLogic.resolve(load.catalog,refs,language) }
    val entries=selection.entries
    fun remove(entry: NativeFavoriteEntry) {
        menuKey=""
        if(store.setFavorite(entry.kind,entry.item.id,false)) {
            reload()
            notice=t("removed")+": "+entry.item.title
        } else notice=t("error")
    }
    fun external(entry: NativeFavoriteEntry) {
        val video=NativeFavoritesLogic.videoUrl(entry.item)
        if(video==null) { notice=t("unplayable"); return }
        val uri=Uri.parse(video)
        val official=Intent(Intent.ACTION_VIEW,uri).setPackage("com.google.android.youtube")
        if(!runCatching { context.startActivity(official) }.isSuccess && !nativeExternal(context,video))
            notice=t("error")
    }
    fun open(entry: NativeFavoriteEntry) {
        notice=""
        if(entry.kind=="video") {
            val video=NativeFavoritesLogic.videoUrl(entry.item)
            if(video==null) notice=t("unplayable") else onOpenVideo(entry.item,video)
        } else {
            selectedKind=entry.kind; selectedId=entry.item.id
        }
    }
    fun returnToList() { selectedKind=""; selectedId=""; reload() }

    // Deep-link to the same full reader and article screens used by Recursos and Actualidad.
    // Back restores the favorites list, not the home screen or an unrelated feed.
    val detailItem=remember(load.catalog,language,selectedKind,selectedId) {
        NativeFavoritesLogic.resolve(load.catalog,listOf(selectedKind to selectedId),language).entries
            .firstOrNull()?.item
    }
    if(selectedKind=="resource" && selectedId.isNotBlank()) {
        key(selectedKind,selectedId) {
            NativeResourcesScreen(language,listOfNotNull(detailItem),loading,load.status,load.lastUpdatedMillis,
                onRefresh=onRefresh,onBack={returnToList()},initialResourceId=selectedId)
        }
        return
    }
    if(selectedKind=="news" && selectedId.isNotBlank()) {
        key(selectedKind,selectedId) {
            NativeEditorialNewsScreen(language,listOfNotNull(detailItem),loading,load.status,onRefresh=onRefresh,
                onPersonal={},onMedia={},onVideo=onOpenVideo,onBack={returnToList()},initialNewsId=selectedId)
        }
        return
    }

    BackHandler { onBack() }
    Scaffold { inner ->
        Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).padding(horizontal=16.dp)) {
            TextButton(onClick=onBack) { Text(u("back")) }
            Text(u("favorites"),style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
            if(notice.isNotBlank()) Text(notice,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=scroll,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                item {
                    Text(t("title"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                    if(readError) Text(t("error"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                    else if(refsLoaded && refs.isEmpty()) Text(t("empty"))
                    if(loading) Text(u("loading"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                    else if(!readError && selection.missingCount>0)
                        Text("${selection.missingCount}. "+t("missing"),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                    if(load.status.isNotBlank() && !loading) Text(load.status)
                    if(readError || selection.missingCount>0 || load.status.isNotBlank())
                        TextButton(enabled=!loading,onClick={reload(); onRefresh()}) {
                            Text(t("refresh"))
                        }
                }
                items(entries,key={it.key}) { entry ->
                    val actions=buildList<CustomAccessibilityAction> {
                        add(CustomAccessibilityAction(t("open")) { open(entry); true })
                        if(entry.kind=="video" && NativeFavoritesLogic.videoUrl(entry.item)!=null)
                            add(CustomAccessibilityAction(t("youtube")) { external(entry); true })
                        add(CustomAccessibilityAction(t("remove")) { remove(entry); true })
                    }
                    Column(Modifier.fillMaxWidth().heightIn(min=48.dp)
                        .combinedClickable(role=Role.Button,onClickLabel=t("open"),onLongClickLabel=t("actions"),
                            onClick={open(entry)},onLongClick={menuKey=entry.key})
                        .semantics(mergeDescendants=true) { customActions=actions }.padding(vertical=10.dp)) {
                        Text(entry.item.title,style=MaterialTheme.typography.titleMedium)
                        Text(t(entry.kind),style=MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
    entries.firstOrNull { it.key==menuKey }?.let { entry ->
        AlertDialog(onDismissRequest={menuKey=""},title={Text(entry.item.title)},text={
            Column {
                TextButton(onClick={menuKey="";open(entry)}) { Text(t("open")) }
                if(entry.kind=="video" && NativeFavoritesLogic.videoUrl(entry.item)!=null)
                    TextButton(onClick={menuKey="";external(entry)}) { Text(t("youtube")) }
                TextButton(onClick={remove(entry)}) { Text(t("remove")) }
            }
        },confirmButton={TextButton(onClick={menuKey=""}) {
            Text(NativeMusicText.get(language,"cancel"))
        }})
    }
}

