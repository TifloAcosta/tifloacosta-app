package com.tifloacosta.nativeprototype

import android.app.DownloadManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.net.URI
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NativeDownloadsScreen(language: String, initialUrl: String, onBack: () -> Unit) {
    val context=LocalContext.current
    val clipboard=LocalClipboardManager.current
    val scope=rememberCoroutineScope()
    val store=remember(context) { NativeManagedDownloads(context.applicationContext) }
    val transfer=remember { NativeLinkTransfer() }
    fun t(k: String)=NativeManagedDownloadText.get(language,k)
    fun old(k: String,n: Int?=null)=NativeLinkDownloadStrings.get(language,k,n)
    fun u(k: String)=NativeUiText.get(language,k)
    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl.take(4096)) }
    var sounds by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var analysis by remember { mutableStateOf<NativeLinkAnalysis?>(null) }
    var candidates by remember { mutableStateOf<List<NativeDownloadItem>>(emptyList()) }
    var entries by remember { mutableStateOf<List<NativeStoredDownload>>(emptyList()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var cancellable by remember { mutableStateOf(true) }
    var confirmation by remember { mutableStateOf<URI?>(null) }
    var confirmationCount by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<NativeStoredDownload?>(null) }
    var deleting by remember { mutableStateOf<List<NativeStoredDownload>>(emptyList()) }
    val downloadListState=rememberLazyListState()
    val busy=job!=null
    fun size(n: Long)=String.format(Locale.forLanguageTag(language),"%.1f MB",n/(1024.0*1024))
    suspend fun reload() { entries=withContext(Dispatchers.IO) { NativeLinkLogic.sortedDownloads(store.list(),language) } }
    LaunchedEffect(language) { reload() }
    fun failure(e: Exception)=t((e as? DownloadException)?.problem?.name ?: "NETWORK")
    fun action(initial: String, canCancel: Boolean=true, block: suspend () -> Unit) {
        if(job!=null) return
        status=initial
        cancellable=canCancel
        job=scope.launch(start=CoroutineStart.LAZY) {
            try { block() }
            catch(e: CancellationException) { status=t("cancelled"); throw e }
            catch(e: Exception) { status=failure(e) }
            finally { job=null }
        }
        job?.start()
    }
    fun change(value: String) {
        url=value.take(4096)
        analysis=null; candidates=emptyList(); confirmation=null; confirmationCount=0; status=""
    }
    fun analyze(value: String=url) {
        change(value)
        action(old("analyzing")) {
            val a=transfer.analyze(value)
            analysis=a
            status=when {
                a.unverified -> t("unverified")
                a.problem!=null -> t(a.problem.name)
                else -> t("ready")
            }
        }
    }
    fun managed(a: NativeLinkAnalysis, confirm: URI?=null) {
        if(!a.downloadable) return
        confirmation=null
        action(t("transferring")) {
            when(val result=transfer.download(a.target,store,confirm) { total,length ->
                withContext(Dispatchers.Main) {
                    status=t("transferring")+": "+size(total)+(length?.let { " / "+size(it) } ?: "")
                }
            }) {
                is NativeTransferResult.Saved -> { reload(); status=t("saved")+": "+result.entry.file.name; confirmationCount=0 }
                is NativeTransferResult.Confirm -> {
                    if(++confirmationCount>3) throw DownloadException(DownloadProblem.DENIED)
                    confirmation=result.uri; status=t("confirmDrive")
                }
            }
        }
    }
    fun analyzePage(a: NativeLinkAnalysis) {
        action(old("analyzing")) {
            candidates=nativeAnalyzeDownloadPage(a.target.original.toASCIIString())
            status=if(candidates.isEmpty()) old("notFound") else old("files",candidates.size)
        }
    }
    fun systemDownload(a: NativeLinkAnalysis) {
        if(a.target.google || (a.problem!=null && a.problem!=DownloadProblem.TOO_LARGE)) return
        action(t("transferring"),canCancel=false) {
            withContext(Dispatchers.IO) {
                checkPublicNewsDestination(a.target.transfer)
                val request=DownloadManager.Request(Uri.parse(a.target.transfer.toASCIIString()))
                    .setTitle(a.name).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,a.name)
                (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            }
            status=old("queued")
        }
    }
    fun supported(entry: NativeStoredDownload)=entry.file.extension.lowercase(Locale.ROOT) in NativeReaderFormats.supported
    fun import(entry: NativeStoredDownload) {
        if(!supported(entry)) return
        action(t("importing"),canCancel=false) {
            try {
                withContext(Dispatchers.IO) { NativeReaderStore(context.applicationContext).import(store.uri(entry)) }
                status=t("imported")+": "+entry.file.name
            } catch(e: CancellationException) { throw e }
            catch(_: Exception) { status=t("importFailed") }
        }
    }
    fun share(entry: NativeStoredDownload) {
        action(t("sharing")) {
            val uri=withContext(Dispatchers.IO) { store.uri(entry) }
            val mime=MimeTypeMap.getSingleton().getMimeTypeFromExtension(entry.file.extension.lowercase(Locale.ROOT))
                ?: "application/octet-stream"
            val send=Intent(Intent.ACTION_SEND).apply {
                type=mime; putExtra(Intent.EXTRA_STREAM,uri)
                clipData=ClipData.newRawUri(entry.file.name,uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send,t("share")))
            status=""
        }
    }
    fun remove(list: List<NativeStoredDownload>) {
        deleting=emptyList()
        action(t("deleting"),canCancel=false) {
            val failed=withContext(Dispatchers.IO) { list.count { !runCatching { store.remove(it) }.getOrDefault(false) } }
            reload()
            status=t("deleteSucceededCount")+": "+(list.size-failed)+". "+t("deleteFailedCount")+": "+failed
        }
    }
    fun back() {
        when { job!=null -> if(cancellable) job?.cancel() else Unit; sounds -> sounds=false; else -> onBack() }
    }
    BackHandler { back() }
    Scaffold { inner ->
        Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).padding(horizontal=16.dp)) {
            TextButton(onClick={back()}) { Text(if(sounds) t("backDownloads") else u("back")) }
            Text(if(sounds) u("sounds") else u("downloads"),style=MaterialTheme.typography.headlineSmall,
                modifier=Modifier.semantics { heading() })
            if(sounds) { NativeSoundSearchScreen(language=="en") }
            else {
                if(status.isNotBlank()) Text(status,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                if(busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(cancellable) TextButton(onClick={job?.cancel()}) { Text(t("cancel")) }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=downloadListState,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(t("fromLink"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                        Text(t("instructions"))
                        OutlinedTextField(url, { change(it) }, enabled=!busy, modifier=Modifier.fillMaxWidth(),
                            label={ Text(old("url")) }, singleLine=true,
                            keyboardOptions=KeyboardOptions(capitalization=KeyboardCapitalization.None,
                                autoCorrectEnabled=false,keyboardType=KeyboardType.Uri,imeAction=ImeAction.Go),
                            keyboardActions=KeyboardActions(onGo={ if(!busy && url.isNotBlank()) analyze() }))
                        TextButton(enabled=!busy,onClick={
                            clipboard.getText()?.text?.let { change(it) }
                        }) { Text(t("paste")) }
                        Button(enabled=!busy&&url.isNotBlank(),onClick={analyze()},modifier=Modifier.fillMaxWidth()) { Text(old("analyze")) }
                    }
                    analysis?.let { a ->
                        item {
                            Text(t("content")+": "+t(NativeLinkLogic.typeKey(a.target)))
                            if(a.problem==null || a.unverified) {
                                Text(a.name)
                                if(a.mime.isNotBlank()) Text(a.mime)
                                a.length?.let { Text(size(it)) }
                            }
                            if(a.downloadable) Button(enabled=!busy,onClick={managed(a)},modifier=Modifier.fillMaxWidth()) {
                                Text(t("download"))
                            }
                            if(!a.target.google && (a.problem==null || a.problem==DownloadProblem.TOO_LARGE)) TextButton(enabled=!busy,onClick={systemDownload(a)}) { Text(t("systemDownload")) }
                            if(!a.target.google && a.problem in setOf(DownloadProblem.WEB_PAGE,DownloadProblem.NETWORK,DownloadProblem.HTTP)) {
                                Text(t("analyzerPrivacy"))
                                TextButton(enabled=!busy,onClick={analyzePage(a)}) { Text(t("pageAnalyzer")) }
                            }
                            TextButton(enabled=!busy,onClick={nativeExternal(context,a.target.original.toASCIIString())}) { Text(old("open")) }
                        }
                    }
                    items(candidates,key={it.url}) { file ->
                        TextButton(enabled=!busy,onClick={analyze(file.url)}) { Text(file.name) }
                    }
                    item {
                        HorizontalDivider()
                        Text(t("library"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                        if(entries.isEmpty()) Text(t("emptyLibrary"))
                    }
                    items(entries,key={it.id}) { entry ->
                        val actions=if(busy) emptyList() else buildList {
                            if(supported(entry)) add(CustomAccessibilityAction(t("import")) { if(job!=null) false else { import(entry); true } })
                            add(CustomAccessibilityAction(t("share")) { if(job!=null) false else { share(entry); true } })
                            add(CustomAccessibilityAction(t("delete")) { if(job!=null) false else { deleting=listOf(entry); true } })
                        }
                        Column(Modifier.fillMaxWidth().heightIn(min=48.dp)
                            .combinedClickable(enabled=!busy,role=Role.Button,
                                onClickLabel=t(if(supported(entry)) "import" else "actions"),
                                onLongClickLabel=t("actions"),
                                onClick={ if(supported(entry)) import(entry) else menu=entry },onLongClick={menu=entry})
                            .semantics(mergeDescendants=true) { customActions=actions }.padding(vertical=10.dp)) {
                            Text(entry.file.name,style=MaterialTheme.typography.titleMedium)
                            Text(size(entry.file.length()))
                        }
                        HorizontalDivider()
                    }
                    item {
                        if(entries.isNotEmpty()) TextButton(enabled=!busy,onClick={deleting=entries.toList()}) { Text(t("deleteAll")) }
                        Text(t("copyExplanation"))
                        TextButton(enabled=!busy,onClick={
                            if(!runCatching { context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }.isSuccess)
                                status=t("NETWORK")
                        }) { Text(t("systemLibrary")) }
                        TextButton(enabled=!busy,onClick={sounds=true}) { Text(u("sounds")) }
                    }
                }
            }
        }
    }
    confirmation?.let { confirm ->
        AlertDialog(onDismissRequest={confirmation=null},title={Text(t("confirmTitle"))},text={Text(t("confirmDrive"))},
            confirmButton={TextButton(onClick={analysis?.let { managed(it,confirm) }}) { Text(t("continue")) }},
            dismissButton={TextButton(onClick={confirmation=null}) { Text(t("cancel")) }})
    }
    menu?.let { entry ->
        AlertDialog(onDismissRequest={menu=null},title={Text(entry.file.name)},text={
            Column {
                if(supported(entry)) TextButton(onClick={menu=null;import(entry)}) { Text(t("import")) }
                TextButton(onClick={menu=null;share(entry)}) { Text(t("share")) }
                TextButton(onClick={menu=null;deleting=listOf(entry)}) { Text(t("delete")) }
            }
        },confirmButton={TextButton(onClick={menu=null}) { Text(t("cancel")) }})
    }
    if(deleting.isNotEmpty()) AlertDialog(onDismissRequest={deleting=emptyList()},
        title={Text(if(deleting.size==1) t("delete")+" "+deleting.first().file.name else t("deleteAll")+" ("+deleting.size+")")},
        text={Text(t("deleteWarning"))},
        confirmButton={TextButton(onClick={remove(deleting)}) { Text(t("delete")) }},
        dismissButton={TextButton(onClick={deleting=emptyList()}) { Text(t("cancel")) }})
}

