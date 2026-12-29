package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextField
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import org.json.JSONObject
import org.json.JSONTokener

private const val PLAYER_ORIGIN = "https://com.tifloacosta.nativeprototype"

/** Official YouTube IFrame API; YouTube content stays on YouTube's player. */
private fun embeddedHtml(id: String): String = """
<!doctype html>
<html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#player{margin:0;width:100%;height:100%;overflow:hidden;background:#000}</style>
</head><body><div id="player"></div>
<script>
var yt=null,ready=false,ytError=0;
function onYouTubeIframeAPIReady(){
  yt=new YT.Player('player',{
    videoId:'VIDEO_ID_TOKEN', width:'100%',height:'100%',
    playerVars:{controls:1,playsinline:1,rel:0,origin:'ORIGIN_TOKEN'},
    events:{
      onReady:function(){ready=true;},
      onError:function(e){ytError=e.data || -1;}
    }
  });
}
function nativeSnapshot(){
  try {
    if(!ready||!yt) return JSON.stringify({ready:false,error:ytError});
    return JSON.stringify({ready:true,error:ytError,state:yt.getPlayerState(),
      position:yt.getCurrentTime(),duration:yt.getDuration(),muted:typeof yt.isMuted==='function'?yt.isMuted():null});
  }catch(e){return JSON.stringify({ready:false,error:ytError});}
}
</script><script src="https://www.youtube.com/iframe_api"></script>
</body></html>
""".trimIndent().replace("VIDEO_ID_TOKEN", id).replace("ORIGIN_TOKEN", PLAYER_ORIGIN)

private data class YouTubeState(
    val ready: Boolean = false,
    val playing: Boolean = false,
    val seconds: Double = 0.0,
    val length: Double = 0.0,
    val error: Int = 0,
    val muted: Boolean? = null
)

private fun timeText(value: Double): String {
    val sec = value.coerceAtLeast(0.0).toLong()
    return if (sec >= 3600) (sec / 3600).toString() + ":" + (sec / 60 % 60).toString().padStart(2, '0') + ":" + (sec % 60).toString().padStart(2, '0')
    else (sec / 60).toString() + ":" + (sec % 60).toString().padStart(2, '0')
}

@Composable
fun NativeYouTubePlayer(
    item: MediaItem,
    english: Boolean,
    account: NativeYouTubeAccount,
    onAuthorize: () -> Unit,
    onBack: () -> Unit,
    queuePosition: Pair<Int,Int>? = null,
    onPreviousVideo: (() -> Unit)? = null,
    onNextVideo: (() -> Unit)? = null,
    autoStart: Boolean = false
) {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    val videoId = remember(item.originalUrl) { MediaLogic.youTubeVideoId(item.originalUrl) }
    var view by remember(videoId) { mutableStateOf<WebView?>(null) }
    var state by remember(videoId) { mutableStateOf(YouTubeState()) }
    val resumeStore=remember(context){NativeYouTubeResume.get(context)}
    val localLibrary = remember(context) { NativeYouTubeLocalLibrary.get(context) }
    var localSaveError by remember(videoId) { mutableStateOf(false) }
    val resumeAllowed=resumeStore.enabled && !account.authenticated
    val savedPosition=remember(videoId,resumeAllowed){if(resumeAllowed && videoId!=null)resumeStore.get(videoId)?.seconds else null}
    var resumeOffered by remember(videoId,savedPosition){mutableStateOf(savedPosition!=null && !autoStart)}
    var queuePlayed by remember(videoId){mutableStateOf(false)}
    var queueAdvanced by remember(videoId){mutableStateOf(false)}
    var autoStartIssued by remember(videoId){mutableStateOf(false)}
    var observedPlayback by remember(videoId){mutableStateOf(false)}
    var lastWrite by remember(videoId){mutableStateOf(0L)}
    var lastGood by remember(videoId){mutableStateOf<YouTubeState?>(null)}
    var restartGeneration by remember(videoId){mutableStateOf(0L)}
    var restartPending by remember(videoId){mutableStateOf<NativeVideoRestartPolicy.Request?>(null)}
    var restartMessage by remember(videoId){mutableStateOf<Int?>(null)}
    var observedSession by remember(videoId){mutableStateOf(account.sessionGeneration)}
    var observedConsent by remember(videoId){mutableStateOf(resumeStore.consentGeneration)}
    fun canRecordNow()=resumeStore.enabled && !account.authenticated &&
        observedSession==account.sessionGeneration && observedConsent==resumeStore.consentGeneration
    fun reconcileConsent(){
        if(observedSession!=account.sessionGeneration || observedConsent!=resumeStore.consentGeneration){
            observedSession=account.sessionGeneration
            observedConsent=resumeStore.consentGeneration
            observedPlayback=false
            lastGood=null
            lastWrite=0L
        }
    }
    var disposed by remember(videoId){mutableStateOf(false)}
    var seeking by remember(videoId) { mutableStateOf(false) }
    var seekValue by remember(videoId) { mutableFloatStateOf(0f) }
    var gestureIndex by remember(videoId) { mutableIntStateOf(0) }
    var editingComment by remember(videoId) { mutableStateOf(false) }
    var showComments by remember(videoId) { mutableStateOf(false) }
    var commentText by remember(videoId) { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val actions = NativeYouTubePlayerStrings.actions(uiLanguage).mapIndexed { index, label ->
        when {
            index==3 && account.authenticated && account.videoState.rating=="like" -> youtubeRemovalCopy(uiLanguage,0)
            index==4 && account.authenticated && account.videoState.subscribed==true -> youtubeRemovalCopy(uiLanguage,1)
            else -> label
        }
    }
    var yielded by remember(videoId) { mutableStateOf(false) }
    var openingExternal by remember(videoId) { mutableStateOf(false) }
    val videoLease = remember(videoId) {
        NativePlaybackArbiter.Lease(NativePlaybackArbiter.Source.YOUTUBE) {
            yielded = true
            view?.evaluateJavascript("if(window.ready && window.yt){yt.pauseVideo();}", null)
        }
    }

    LaunchedEffect(videoId, account.authenticated) {
        if (videoId != null && account.authenticated) account.loadVideoState(videoId)
    }

    fun savePosition() {
        val valid=lastGood
        if(restartPending==null && canRecordNow() && observedPlayback && videoId!=null && valid!=null)
            resumeStore.remember(videoId,item.title,valid.seconds,valid.length)
    }

    DisposableEffect(videoId) {
        onDispose {
            disposed=true
            savePosition()
            NativePlaybackOwner.arbiter.release(videoLease)
            view?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            view = null
        }
    }

    LaunchedEffect(videoId) {
        while (isActive) {
            val now=android.os.SystemClock.elapsedRealtime()
            if(restartPending?.let { now>=it.deadline }==true){
                restartPending=null
                restartGeneration++
                restartMessage=3
            }
            val sampledRestartGeneration=restartGeneration
            val sampledSession=account.sessionGeneration
            val sampledConsent=resumeStore.consentGeneration
            view?.evaluateJavascript(
                "(typeof nativeSnapshot === 'function' ? nativeSnapshot() : '{}')"
            ) { raw ->
                if(disposed || sampledRestartGeneration != restartGeneration)return@evaluateJavascript
                try {
                    val jsonText = JSONTokener(raw).nextValue() as? String ?: "{}"
                    val json = JSONObject(jsonText)
                    val wasPlaying = state.playing
                    state = YouTubeState(
                        ready = json.optBoolean("ready"),
                        playing = json.optInt("state", -1) == 1,
                        seconds = json.optDouble("position", 0.0),
                        length = json.optDouble("duration", 0.0),
                        error = json.optInt("error", 0),
                        muted = if(json.isNull("muted")) null else json.optBoolean("muted")
                    )
                    reconcileConsent()
                    restartPending?.let { request ->
                        // Suppress progress writes and queue transitions until a
                        // fresh player sample acknowledges the exact seek.
                        if((state.playing || json.optInt("state",-1)==3) && (yielded || openingExternal || !request.wasPlaying)){
                            view?.evaluateJavascript("if(window.ready && window.yt){yt.pauseVideo();}",null)
                        }
                        when(NativeVideoRestartPolicy.outcome(request,sampledRestartGeneration,
                            android.os.SystemClock.elapsedRealtime(),account.sessionGeneration,resumeStore.consentGeneration,
                            state.ready,state.error,json.optInt("state",-99),
                            json.optDouble("position",Double.NaN),json.optDouble("duration",Double.NaN))){
                            NativeVideoRestartPolicy.Outcome.CONFIRMED -> {
                                val cleared=videoId!=null && canRecordNow() &&
                                    resumeStore.remove(videoId)
                                if(cleared)resumeOffered=false
                                restartMessage=if(cleared)2 else 4
                                restartPending=null
                                restartGeneration++
                            }
                            NativeVideoRestartPolicy.Outcome.FAILED -> {
                                restartPending=null
                                restartGeneration++
                                restartMessage=3
                            }
                            else -> Unit
                        }
                        return@evaluateJavascript
                    }
                    if (state.ready && state.error==0 && autoStart && !autoStartIssued && !yielded && !openingExternal) {
                        autoStartIssued=true
                        NativePlaybackOwner.arbiter.claim(videoLease)
                        view?.evaluateJavascript("if(window.ready && window.yt){yt.playVideo();}",null)
                    }
                    if(state.playing && !yielded && !openingExternal)queuePlayed=true
                    if(canRecordNow() && sampledSession==account.sessionGeneration &&
                        sampledConsent==resumeStore.consentGeneration && state.ready && state.error==0 &&
                        NativeVideoResumePolicy.position(state.seconds,state.length)!=null){
                        if(state.playing && !yielded){observedPlayback=true;resumeOffered=false}
                        if(observedPlayback){
                            lastGood=state
                            val now=android.os.SystemClock.elapsedRealtime()
                            if(canRecordNow() && (wasPlaying && !state.playing || state.playing && now-lastWrite>=15000)){
                                savePosition();lastWrite=now
                            }
                        }
                    }
                    val iframeState = json.optInt("state", -1)
                    if (state.playing || iframeState == 3) {
                        // Buffering is part of the current playback request. Keep
                        // ownership so another player can revoke it while loading.
                        if (yielded || openingExternal) {
                            view?.evaluateJavascript("if(window.ready && window.yt){yt.pauseVideo();}", null)
                        } else if (state.playing && !NativePlaybackOwner.arbiter.owns(videoLease)) {
                            NativePlaybackOwner.arbiter.claim(videoLease)
                        }
                    } else if (iframeState == 0 || iframeState == 2 || state.error != 0) {
                        // Do not release on a transient unstarted/cued snapshot.
                        NativePlaybackOwner.arbiter.release(videoLease)
                    }
                    if(state.ready && state.error==0 && json.optInt("state",-1)==0 &&
                        queuePlayed && !queueAdvanced && !yielded && !openingExternal && onNextVideo!=null){
                        queueAdvanced=true
                        savePosition()
                        onNextVideo()
                    }
                } catch (_: Exception) { }
            }
            delay(if (state.playing) 200 else 950)
        }
    }

    val issue: (String) -> Unit = { command ->
        view?.evaluateJavascript(
            "if(window.ready && window.yt){" + command + "}", null
        )
    }

    fun restartFromBeginning() {
        if(videoId==null || !resumeStore.enabled || account.authenticated || resumeStore.get(videoId)==null ||
            !state.ready || state.error!=0 || openingExternal || restartPending!=null || view==null)return
        restartGeneration++
        val now=android.os.SystemClock.elapsedRealtime()
        restartPending=NativeVideoRestartPolicy.Request(restartGeneration,now+NativeVideoRestartPolicy.TIMEOUT_MS,
            account.sessionGeneration,resumeStore.consentGeneration,state.playing)
        autoStartIssued=true
        restartMessage=1
        lastGood=null
        observedPlayback=false
        lastWrite=0L
        seeking=false
        issue("yt.seekTo(0,true);")
        if(!state.playing)issue("yt.pauseVideo();")
    }

    fun playPause() {
        if(!state.ready || state.error != 0 || openingExternal || (restartPending!=null && !state.playing))return
        if (state.playing) issue("yt.pauseVideo();") else {
            yielded = false
            NativePlaybackOwner.arbiter.claim(videoLease)
            issue("yt.playVideo();")
        }
    }
    fun openExternal() {
        val link = videoId?.let { "https://www.youtube.com/watch?v="+it } ?: item.openUrl
        if(link.isBlank() || openingExternal)return
        if(restartPending!=null){
            restartPending=null
            restartGeneration++
            restartMessage=3
        }
        savePosition()
        yielded = true
        openingExternal = true
        scope.launch {
            try {
                // Wait briefly for the pause request to execute before switching apps.
                // Never block navigation when WebView is not ready or unresponsive.
                val player = view
                if(player != null && state.ready){
                    val acknowledged = kotlinx.coroutines.CompletableDeferred<Unit>()
                    player.evaluateJavascript("if(window.ready && window.yt){yt.pauseVideo();}", { acknowledged.complete(Unit) })
                    kotlinx.coroutines.withTimeoutOrNull(700L){acknowledged.await()}
                }
                NativePlaybackOwner.arbiter.release(videoLease)
                if(disposed)return@launch
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
                try {
                    context.startActivity(Intent(intent).setPackage("com.google.android.youtube"))
                } catch (_: android.content.ActivityNotFoundException) {
                    try { context.startActivity(intent) }
                    catch (_: android.content.ActivityNotFoundException) { }
                }
            } finally { openingExternal=false }
        }
    }

    val runAction: (Int) -> Unit = { which ->
        when (which) {
            0 -> playPause()
            1 -> if(restartPending==null)issue("yt.seekTo(Math.max(0,yt.getCurrentTime()-30),true);")
            2 -> if(restartPending==null)issue("yt.seekTo(yt.getCurrentTime()+30,true);")
            3, 4, 5 -> {
                if (!account.authenticated) onAuthorize()
                else if (videoId != null) {
                    when (which) {
                        3 -> if(!account.busy) {
                            val action=if(account.videoState.rating=="like")"unlike" else "like"
                            scope.launch { account.act(action, videoId) }
                        }
                        4 -> if(!account.busy) {
                            val action=if(account.videoState.subscribed==true)"unsubscribe" else "subscribe"
                            scope.launch { account.act(action, videoId) }
                        }
                        5 -> editingComment = true
                    }
                }
            }
            6 -> {
                val link = item.openUrl
                if (link.isNotBlank()) {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, link)
                    }, NativeYouTubeRowStrings.get(uiLanguage, "shareVideo")))
                }
            }
            7 -> openExternal()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(onClick = onBack) {
            Text(NativeYouTubePlayerStrings.get(uiLanguage, "back"))
        }
        // The title itself is the adjustable TalkBack stop, instead of
        // requiring users to locate a second selector below the player.
        // TalkBack maps setProgress to the up/down slider gestures.
        Text(
            item.title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics {
                contentDescription = item.title
                stateDescription = NativeYouTubePlayerStrings.get(uiLanguage, "selected") +
                    actions[gestureIndex]
                progressBarRangeInfo = ProgressBarRangeInfo(
                    gestureIndex.toFloat(), 0f..actions.lastIndex.toFloat(),
                    (actions.size - 2).coerceAtLeast(0)
                )
                setProgress { requested ->
                    gestureIndex = requested.roundToInt().coerceIn(0, actions.lastIndex)
                    true
                }
                onClick(label = NativeYouTubePlayerStrings.get(uiLanguage, "performSelected")) {
                    runAction(gestureIndex)
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction(NativeYouTubePlayerStrings.get(uiLanguage, "previous")) {
                        gestureIndex = (gestureIndex - 1).coerceAtLeast(0)
                        true
                    },
                    CustomAccessibilityAction(NativeYouTubePlayerStrings.get(uiLanguage, "next")) {
                        gestureIndex = (gestureIndex + 1).coerceAtMost(actions.lastIndex)
                        true
                    },
                    CustomAccessibilityAction(NativeYouTubePlayerStrings.get(uiLanguage, "perform")) {
                        runAction(gestureIndex)
                        true
                    }
                )
            }
        )
        queuePosition?.let { (position,total) ->
            Text(youtubeQueueCopy(uiLanguage,0).replace("%1",position.toString()).replace("%2",total.toString()))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(enabled=onPreviousVideo!=null && !openingExternal,onClick={savePosition();onPreviousVideo?.invoke()}, modifier = Modifier.fillMaxWidth()) {
                    Text(youtubeQueueCopy(uiLanguage,1))
                }
                TextButton(enabled=onNextVideo!=null && !openingExternal,onClick={savePosition();onNextVideo?.invoke()}, modifier = Modifier.fillMaxWidth()) {
                    Text(youtubeQueueCopy(uiLanguage,2))
                }
            }
        }
        if (videoId != null) {
            // Show official iframe and branding; TalkBack uses the simpler native controls below.
            AndroidView(
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webChromeClient = WebChromeClient()
                        webViewClient = WebViewClient()
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        loadDataWithBaseURL(
                            PLAYER_ORIGIN + "/",
                            embeddedHtml(videoId),
                            "text/html", "UTF-8", null
                        )
                        view = this
                    }
                },
                modifier = Modifier.fillMaxWidth().height(250.dp)
            )
            if (!state.ready && state.error == 0) {
                Text(NativeYouTubePlayerStrings.get(uiLanguage, "loading"), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (state.error != 0) {
                Text(
                    NativeYouTubePlayerStrings.blockedMessage(uiLanguage, state.error),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            NativeVideoSubtitleControls(mediaKey=videoId,
                positionMs=(state.seconds.coerceAtLeast(0.0)*1000).toLong(),
                playing=state.playing && !yielded,language=uiLanguage)
            val enabled = state.ready && state.error == 0 && !openingExternal && restartPending==null
            if(resumeAllowed && resumeOffered && savedPosition!=null){
                TextButton(enabled=enabled && state.length.isFinite() && state.length>0,onClick={
                    val target=savedPosition.coerceIn(0.0,state.length)
                    if(target>0){issue("yt.seekTo("+target+",true);");resumeOffered=false}
                }){Text(resumeCopy(uiLanguage,5)+" "+timeText(savedPosition))}
            }
            if(resumeAllowed && videoId!=null && resumeStore.get(videoId)!=null){
                TextButton(enabled=enabled, onClick={restartFromBeginning()}, modifier=Modifier.fillMaxWidth()){
                    Text(NativeVideoRestartCopy.get(uiLanguage, 0))
                }
            }
            restartMessage?.let { message ->
                Text(NativeVideoRestartCopy.get(uiLanguage, message),
                    modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            }
            Button(enabled = enabled || (state.playing && restartPending!=null && state.ready && state.error==0 && !openingExternal),
                onClick = { playPause() }, modifier = Modifier.fillMaxWidth()) {
                Text(NativeYouTubePlayerStrings.get(uiLanguage, if (state.playing) "pause" else "play"))
            }
            state.muted?.let { muted ->
                TextButton(enabled = enabled, onClick = {
                    issue(if (muted) "yt.unMute();" else "yt.mute();")
                }) {
                    Text(when(uiLanguage) {
                        "en" -> if(muted) "Unmute video" else "Mute video"
                        "pt" -> if(muted) "Ativar som do vídeo" else "Silenciar vídeo"
                        "fr" -> if(muted) "Réactiver le son de la vidéo" else "Couper le son de la vidéo"
                        "it" -> if(muted) "Riattiva audio del video" else "Disattiva audio del video"
                        "de" -> if(muted) "Videoton einschalten" else "Videoton stummschalten"
                        else -> if(muted) "Activar sonido del vídeo" else "Silenciar vídeo"
                    })
                }
            }
            Button(enabled = enabled, onClick = {
                issue("yt.seekTo(Math.max(0,yt.getCurrentTime()-30),true);")
            }, modifier = Modifier.fillMaxWidth()) { Text(actions[1]) }
            Button(enabled = enabled, onClick = {
                issue("yt.seekTo(yt.getCurrentTime()+30,true);")
            }, modifier = Modifier.fillMaxWidth()) { Text(actions[2]) }
            if (state.length.isFinite() && state.length > 0) {
                val displayedSeconds = if (seeking) seekValue * state.length else state.seconds
                Slider(
                    value = (if (seeking) seekValue else
                        (state.seconds / state.length).toFloat()).coerceIn(0f, 1f),
                    enabled = enabled,
                    onValueChange = { seeking = true; seekValue = it },
                    onValueChangeFinished = {
                        if (enabled && state.length.isFinite() && state.length > 0)
                            issue("yt.seekTo(" + (seekValue.coerceIn(0f,1f) * state.length) + ",true);")
                        seeking = false
                    },
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = NativeYouTubePlayerStrings.get(uiLanguage, "position")
                        stateDescription = timeText(displayedSeconds) + " / " + timeText(state.length)
                    }
                )
            }
            Text(
                timeText(state.seconds) + " / " + timeText(state.length),
                modifier = Modifier.clearAndSetSemantics { }
            )
            // Normal button remains an accessible fallback for users whose
            // TalkBack reading-control settings reserve the up/down gesture.
            Button(onClick = { runAction(gestureIndex) }) {
                Text(NativeYouTubePlayerStrings.get(uiLanguage, "performPrefix") + actions[gestureIndex])
            }
        } else {
            Text(
                NativeYouTubePlayerStrings.get(uiLanguage, "notVideo")
            )
        }
        if (videoId != null) {
            OutlinedButton(onClick = { showComments = true }, modifier = Modifier.fillMaxWidth()) { Text(nativeCommentCopy(uiLanguage, 0)) }
            OutlinedButton(onClick = { localSaveError = !localLibrary.toggle(videoId, item.title) },
                modifier = Modifier.fillMaxWidth()) {
                Text(localVideoCopy(uiLanguage, if (localLibrary.contains(videoId)) 2 else 1))
            }
            if (localSaveError) Text(localVideoCopy(uiLanguage,5), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            OutlinedButton(onClick = { runAction(6) }, modifier = Modifier.fillMaxWidth()) {
                Text(NativeYouTubeRowStrings.get(uiLanguage, "share"))
            }
            Text(videoInteractionCopy(uiLanguage), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            if (!account.authenticated) {
                Text(
                    NativeYouTubePlayerStrings.get(uiLanguage, "signInHelp")
                )
                Button(onClick = onAuthorize) {
                    Text(NativeYouTubePlayerStrings.get(uiLanguage, "signIn"))
                }
            } else {
                Text(NativeYouTubePlayerStrings.get(uiLanguage, "connected"))
                if (account.videoState.rating == "like") {
                    Text(NativeYouTubePlayerStrings.get(uiLanguage, "liked"))
                    OutlinedButton(enabled = !account.busy, onClick = { runAction(3) }) { Text(youtubeRemovalCopy(uiLanguage,0)) }
                } else {
                    OutlinedButton(
                        enabled = !account.busy,
                        onClick = { runAction(3) }
                    ) { Text(NativeYouTubePlayerStrings.get(uiLanguage, "like")) }
                }
                if (account.videoState.subscribed == true) {
                    Text(NativeYouTubePlayerStrings.get(uiLanguage, "alreadySubscribed"))
                    OutlinedButton(enabled = !account.busy, onClick = { runAction(4) }) { Text(youtubeRemovalCopy(uiLanguage,1)) }
                } else {
                    OutlinedButton(
                        enabled = !account.busy,
                        onClick = { runAction(4) }
                    ) { Text(NativeYouTubePlayerStrings.get(uiLanguage, "subscribe")) }
                }
                OutlinedButton(
                    enabled = !account.busy,
                    onClick = { editingComment = true }
                ) { Text(NativeYouTubePlayerStrings.get(uiLanguage, "comment")) }
                TextButton(onClick = account::signOut) {
                    Text(NativeYouTubePlayerStrings.get(uiLanguage, "signOut"))
                }
            }
            if (account.message.isNotEmpty()) Text(account.message)
        }
        if (item.openUrl.isNotBlank()) {
            TextButton(onClick = {
                openExternal()
            }) {
                Text(NativeYouTubePlayerStrings.get(uiLanguage, "alternative"))
            }
        }
        if (item.summary.isNotBlank()) Text(item.summary)
    }

    if (showComments && videoId != null) {
        NativeYouTubeCommentsDialog(videoId, account, uiLanguage) { showComments = false }
    }

    if (editingComment && videoId != null) {
        AlertDialog(
            onDismissRequest = { editingComment = false },
            title = { Text(NativeYouTubeRowStrings.get(uiLanguage, "commentTitle")) },
            text = {
                TextField(
                    value = commentText,
                    onValueChange = { commentText = it },
                    label = { Text(NativeYouTubeRowStrings.get(uiLanguage, "yourComment")) },
                    maxLines = 5
                )
            },
            confirmButton = {
                TextButton(
                    enabled = commentText.isNotBlank() && !account.busy,
                    onClick = {
                        scope.launch {
                            if (account.act("comment", videoId, commentText)) {
                                commentText = ""
                                editingComment = false
                            }
                        }
                    }
                ) { Text(NativeYouTubeRowStrings.get(uiLanguage, "publish")) }
            },
            dismissButton = {
                TextButton(onClick = { editingComment = false }) {
                    Text(NativeYouTubeRowStrings.get(uiLanguage, "cancel"))
                }
            }
        )
    }
}

private fun youtubeQueueCopy(language:String,key:Int):String {
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Vídeo %1 de %2","Video %1 of %2","Vidéo %1 sur %2","Video %1 von %2","Video %1 di %2","Vídeo %1 de %2"),
        listOf("Vídeo anterior","Previous video","Vidéo précédente","Vorheriges Video","Video precedente","Vídeo anterior"),
        listOf("Siguiente vídeo","Next video","Vidéo suivante","Nächstes Video","Video successivo","Vídeo seguinte")
    )[key][i]
}


private fun videoInteractionCopy(language: String): String = when(language) {
    "en" -> "YouTube interaction"
    "fr" -> "Interaction avec YouTube"
    "de" -> "Interaktion mit YouTube"
    "it" -> "Interazione con YouTube"
    "pt" -> "Interação com o YouTube"
    else -> "Interacción con YouTube"
}
