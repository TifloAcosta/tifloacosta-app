package com.tifloacosta.nativeprototype

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch

@Composable
internal fun NativeShazamDialog(language: String, onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    fun t(key: String) = NativeMusicText.get(language, key)
    var job by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<NativeShazamMatch?>(null) }

    fun close() {
        job?.cancel()
        onClose()
    }

    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (!allowed) {
            result = null
            message = t("shazamPermission")
        } else if (job == null && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            job = scope.launch {
                result = null
                message = t("shazamListening")
                try {
                    result = NativeShazam.identify(context, language) { message = t("shazamMatching") }
                    message = result?.label ?: t("shazamNoMatch")
                } catch (_: TimeoutCancellationException) {
                    message = t("shazamFailed")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    message = t("shazamFailed")
                } finally {
                    job = null
                }
            }
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && job != null) {
                job?.cancel()
                message = null
                result = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            job?.cancel()
        }
    }

    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(t("shazamAction")) },
        text = {
            Column {
                Text(message ?: t("shazamConsent"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                result?.appleMusicUrl?.let { link ->
                    TextButton(onClick = {
                        runCatching { uriHandler.openUri(link) }.onFailure { message = t("shazamOpenFailed") }
                    }) { Text(t("shazamOpenAppleMusic")) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = job == null, onClick = { microphone.launch(Manifest.permission.RECORD_AUDIO) }) {
                Text(t("shazamListen"))
            }
        },
        dismissButton = { TextButton(onClick = ::close) { Text(t(if (job == null) "acoustClose" else "cancel")) } }
    )
}
