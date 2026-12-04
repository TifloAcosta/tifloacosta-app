package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun NativeAcoustAccountDialog(language: String, settings: NativeMusicRecognitionSettings,
    onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun t(key: String) = NativeMusicText.get(language, key)
    var client by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(settings.consent()) }
    var linked by remember { mutableStateOf(settings.hasUser()) }
    var manual by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf<NativeAcoustIdAccount.Link?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun open(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { status = "error" }
    }
    fun currentClient() = client.trim().takeIf { it.isNotEmpty() } ?: settings.clientKey()
    fun work(action: suspend () -> Unit) {
        job = scope.launch {
            status = "loading"
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "error" }
            finally { link = null; job = null }
        }
    }

    AlertDialog(onDismissRequest = onDismiss, title = { Text(t("acoustAccount")) },
        text = { Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
            if (!NativeChromaprint.available()) Text(t("acoustMissing"))
            val applicationKey = currentClient()?.takeIf { NativeMusicRecognitionSettings.validKey(it) }
            if (!settings.hasConfiguredClient()) {
                OutlinedTextField(client, { client = it }, label = { Text(t("acoustClient")) },
                    enabled = job == null, singleLine = true,
                    visualTransformation = PasswordVisualTransformation())
            }
            if (linked && status != "acoustLinked") Text(t("acoustLinked"))
            TextButton(enabled = job == null && applicationKey != null, onClick = {
                val key = requireNotNull(applicationKey)
                work {
                    val request = NativeAcoustIdAccount.requestLink(key)
                    link = request
                    status = "acoustWaiting"
                    while (System.currentTimeMillis() < request.expiresAt) {
                        delay(4000)
                        when (NativeAcoustIdAccount.status(key, request.key)) {
                            "pending" -> continue
                            "approved" -> {
                                settings.save(client.trim(), request.key)
                                user = ""
                                linked = true
                                status = "acoustLinked"
                                return@work
                            }
                            else -> break
                        }
                    }
                    status = "acoustLinkFailed"
                }
            }) { Text(t("acoustConnect")) }
            link?.let { request ->
                Text(t("acoustCode") + " " + request.code)
                TextButton(onClick = { open(request.url) }) { Text(t("acoustApprove")) }
            }
            if (job != null) {
                TextButton(onClick = { job?.cancel(); status = null }) { Text(t("cancel")) }
            }
            TextButton(enabled = job == null, onClick = { manual = !manual }) { Text(t("acoustUser")) }
            if (manual) {
                OutlinedTextField(user, { user = it }, label = { Text(t("acoustUser")) },
                    enabled = job == null, singleLine = true,
                    visualTransformation = PasswordVisualTransformation())
                TextButton(onClick = { open("https://acoustid.org/api-key") }) { Text(t("acoustKeySite")) }
                TextButton(enabled = job == null && applicationKey != null &&
                    NativeMusicRecognitionSettings.validKey(user.trim()), onClick = {
                    val key = requireNotNull(applicationKey)
                    val personalKey = user.trim()
                    work {
                        if (NativeAcoustIdAccount.status(key, personalKey) == "approved") {
                            settings.save(client.trim(), personalKey)
                            user = ""
                            linked = true
                            status = "acoustLinked"
                        } else status = "acoustLinkFailed"
                    }
                }) { Text(t("acoustValidate")) }
            }
            Row(Modifier.fillMaxWidth().toggleable(consent, role = Role.Checkbox, onValueChange = { value ->
                try { settings.setConsent(value); consent = value }
                catch (_: Exception) { status = "error" }
            }).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(checked = consent, onCheckedChange = null)
                Text(t("acoustConsent"))
            }
            TextButton(enabled = job == null && linked, onClick = {
                try { settings.unlink(); onDismiss() } catch (_: Exception) { status = "error" }
            }) { Text(t("acoustUnlink")) }
            status?.let { Text(t(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        } }, confirmButton = {
            TextButton(onClick = onDismiss) { Text(t("acoustClose")) }
        })
}
