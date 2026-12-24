package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Uses the same single-title TalkBack action selector as TifloLector.
 * Account actions can be performed from the list, without opening the player.
 * Global editorial favorites are opt-in through the caller; YouTube account and local saves remain separate.
 */
@Composable
fun NativeYouTubeListRow(
    item: CatalogItem,
    english: Boolean,
    account: NativeYouTubeAccount,
    onAuthorize: () -> Unit,
    onPlay: () -> Unit,
    favoriteLabel: String? = null,
    onFavorite: (() -> Boolean)? = null
) {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    val scope = rememberCoroutineScope()
    val videoId = remember(item.id, item.url, item.readerUrl) {
        MediaLogic.youTubeVideoId(item.url)
            ?: MediaLogic.youTubeVideoId(item.readerUrl)
            ?: item.id.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }
    val link = videoId?.let { "https://www.youtube.com/watch?v=$it" }.orEmpty()
    val localLibrary = remember(context) { NativeYouTubeLocalLibrary.get(context) }
    var localSaveError by remember(item.id) { mutableStateOf(false) }
    var favoriteNotice by remember(item.id) { mutableStateOf("") }
    val actions = buildList<Pair<String, String>> {
        add("play" to NativeYouTubeRowStrings.get(uiLanguage, "play"))
        if(favoriteLabel!=null && onFavorite!=null && videoId!=null) add("content-favorite" to favoriteLabel)
        if (videoId != null) {
            if (account.authenticated) {
                add("like" to NativeYouTubeRowStrings.get(uiLanguage, "like"))
                add("subscribe" to NativeYouTubeRowStrings.get(uiLanguage, "subscribe"))
                add("comment" to NativeYouTubeRowStrings.get(uiLanguage, "comment"))
            } else {
                add("sign-in" to NativeYouTubeRowStrings.get(uiLanguage, "signIn"))
            }
            add("local-save" to localVideoCopy(uiLanguage, if(localLibrary.contains(videoId)) 2 else 1))
            add("share" to NativeYouTubeRowStrings.get(uiLanguage, "share"))
            add("youtube" to NativeYouTubeRowStrings.get(uiLanguage, "open"))
        }
    }
    var selectedAction by remember(item.id, account.authenticated) { mutableIntStateOf(0) }
    val selected = selectedAction.coerceIn(0, actions.lastIndex)
    var editingComment by remember(item.id) { mutableStateOf(false) }
    var commentText by remember(item.id) { mutableStateOf("") }

    fun runAction(id: String) {
        when (id) {
            "play" -> onPlay()
            "content-favorite" -> {
                val removing=favoriteLabel==NativeFavoritesText.get(uiLanguage,"remove")
                favoriteNotice=if(onFavorite?.invoke()==true)
                    NativeFavoritesText.get(uiLanguage,if(removing) "removed" else "added")
                else NativeFavoritesText.get(uiLanguage,"error")
            }
            "sign-in" -> onAuthorize()
            "like", "subscribe" -> {
                if (videoId != null && account.authenticated && !account.busy) {
                    scope.launch { account.act(id, videoId) }
                }
            }
            "comment" -> {
                if (videoId != null && account.authenticated) editingComment = true
                else onAuthorize()
            }
            "local-save" -> if(videoId != null) { localSaveError = !localLibrary.toggle(videoId,item.title) }
            "share" -> {
                if (link.isNotEmpty()) {
                    context.startActivity(Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, link)
                        }, NativeYouTubeRowStrings.get(uiLanguage, "shareVideo")
                    ))
                }
            }
            "youtube" -> {
                if (link.isNotEmpty()) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                }
            }
        }
    }

    OutlinedButton(
        onClick = { runAction(actions[selected].first) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics {
            contentDescription = item.title
            stateDescription = NativeYouTubeRowStrings.get(uiLanguage, "selected") +
                actions[selected].second
            if (actions.size > 1) {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    selected.toFloat(), 0f..actions.lastIndex.toFloat(),
                    (actions.size - 2).coerceAtLeast(0)
                )
                setProgress { value ->
                    selectedAction = value.roundToInt().coerceIn(0, actions.lastIndex)
                    true
                }
            }
            customActions = actions.map { (id, label) ->
                CustomAccessibilityAction(label) { runAction(id); true }
            }
        }
    ) { Text(item.title) }

    if(favoriteNotice.isNotBlank()) Text(favoriteNotice,modifier=Modifier.semantics { liveRegion=androidx.compose.ui.semantics.LiveRegionMode.Polite })
    if(localSaveError) Text(localVideoCopy(uiLanguage,5), modifier=Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })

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
