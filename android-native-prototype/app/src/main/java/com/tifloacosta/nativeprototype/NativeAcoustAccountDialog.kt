package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
internal fun NativeAcoustAccountDialog(language: String, settings: NativeMusicRecognitionSettings,
    onDismiss: () -> Unit) {
    val context = LocalContext.current
    fun t(key: String) = NativeMusicText.get(language, key)
    var client by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(settings.consent()) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t("acoustAccount")) },
        text = { Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
            if (!NativeChromaprint.available()) Text(t("acoustMissing"))
            OutlinedTextField(client, { client = it }, label = { Text(t("acoustClient")) },
                singleLine = true, visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(user, { user = it }, label = { Text(t("acoustUser")) },
                singleLine = true, visualTransformation = PasswordVisualTransformation())
            TextButton(onClick = {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://acoustid.org/api-key"))) }
                catch (_: Exception) { error = true }
            }) { Text(t("acoustKeySite")) }
            Row {
                Checkbox(checked = consent, onCheckedChange = { consent = it })
                Text(t("acoustConsent"))
            }
            TextButton(onClick = {
                try { settings.unlink(); onDismiss() } catch (_: Exception) { error = true }
            }) { Text(t("acoustUnlink")) }
            if (error) Text(t("error"))
        } }, confirmButton = {
            TextButton(enabled = (client.isBlank() || NativeMusicRecognitionSettings.validKey(client)) &&
                (user.isBlank() || NativeMusicRecognitionSettings.validKey(user)), onClick = {
                try { settings.save(client, user); settings.setConsent(consent); onDismiss() }
                catch (_: Exception) { error = true }
            }) { Text(t("save")) }
        }, dismissButton = { TextButton(onClick = onDismiss) { Text(t("cancel")) } })
}
