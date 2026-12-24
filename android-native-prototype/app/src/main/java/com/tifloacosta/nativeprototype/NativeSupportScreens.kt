package com.tifloacosta.nativeprototype

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val SUPPORT_EMAIL = "tifloacosta@gmail.com"
private const val BOOK_TITLE = "La vida vista desde donde estoy"
private const val PRIVACY_URL = "https://tifloacosta.com/privacidad/"

private fun supportMail(context: Context, subject: String? = null, body: String? = null): Boolean {
    val query = if (subject == null) "" else "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body.orEmpty())
    return runCatching {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + SUPPORT_EMAIL + query)))
    }.isSuccess
}

private fun supportShare(context: Context, value: String, subject: String): Boolean = runCatching {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, value)
        putExtra(Intent.EXTRA_SUBJECT, subject)
    }
    context.startActivity(Intent.createChooser(send, subject))
}.isSuccess

@Composable
private fun SupportHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

@Composable
private fun SupportStatus(status: String) {
    if (status.isNotBlank()) Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/** A single accessible row with a TalkBack sharing action; a tap opens the destination. */
@Composable
private fun SupportLink(title: String, url: String, language: String, onFailure: () -> Unit) {
    val context = LocalContext.current
    OutlinedButton(modifier = Modifier.fillMaxWidth().semantics {
        customActions = listOf(CustomAccessibilityAction(NativeSupportText.get(language, "shareLink")) {
            supportShare(context, url, title).also { if (!it) onFailure() }
        })
    }, onClick = {
        val opened = if (url == "mailto:$SUPPORT_EMAIL") supportMail(context) else nativeExternal(context, url)
        if (!opened) onFailure()
    }) { Text(title) }
}

@Composable
internal fun NativeContactScreen(onBook: () -> Unit) {
    val language = LocalNativeUiLanguage.current
    fun t(key: String) = NativeSupportText.get(language, key)
    var notice by remember { mutableStateOf("") }
    val failed = { notice = NativeSettingsHubStrings.get(language, "openFailed") }
    SupportHeading(t("about"))
    Text(t("aboutText"))
    SupportHeading(NativeSettingsDetailStrings.get(language, "myBook"))
    NativeHomeDestinationRow(BOOK_TITLE, onClick = onBook)
    SupportHeading(NativeSettingsDetailStrings.get(language, "directContact"))
    SupportLink(t("whatsapp"), "https://wa.me/34603516398", language, failed)
    SupportLink(t("email"), "mailto:$SUPPORT_EMAIL", language, failed)
    SupportHeading(t("social"))
    SupportLink("TifloAcosta — X", "https://x.com/TifloAcosta", language, failed)
    SupportLink("TifloAcosta — YouTube", "https://www.youtube.com/@tifloacosta", language, failed)
    SupportLink("Instagram", "https://www.instagram.com/tifloacosta/", language, failed)
    SupportLink("Facebook — TifloAcosta", "https://www.facebook.com/profile.php?id=61586738581998", language, failed)
    SupportLink("Facebook — Tony Acosta", "https://facebook.com/tony.acostaacosta", language, failed)
    SupportHeading(t("website"))
    SupportLink(NativeSettingsHubStrings.get(language, "website"), "https://tifloacosta.com", language, failed)
    Text(t("external"))
    SupportStatus(notice)
}

@Composable
private fun NativeBookScreen(language: String) {
    fun t(key: String) = NativeSupportText.get(language, key)
    var notice by remember { mutableStateOf("") }
    val failed = { notice = NativeSettingsHubStrings.get(language, "openFailed") }
    Image(painterResource(R.drawable.tiflo_book_cover), contentDescription = t("cover"),
        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp))
    SupportHeading(BOOK_TITLE)
    Text(t("bookSubtitle"))
    Text(t("author") + ": Tony Acosta")
    Text("ISBN: 9798185909218")
    SupportHeading(t("aboutBook"))
    // Original editorial copy from the iOS 1.8 edition; not auto-translated.
    Text("Una colección de textos sobre la infancia, la ceguera, la memoria, la amistad, la dignidad, los miedos, la vida sencilla y esas pequeñas cosas que a veces entendemos mejor cuando dejamos de correr.")
    Text("No es un manual ni unas memorias al uso. Es, sencillamente, mi manera de mirar algunas de las cosas que nos pasan a todos.")
    SupportHeading(t("editions"))
    SupportLink(t("print"), "https://www.amazon.es/s?k=9798185909218&i=stripbooks", language, failed)
    SupportLink(t("kindle"), "https://www.amazon.es/s?k=La+vida+vista+desde+donde+estoy+Tony+Acosta&i=digital-text", language, failed)
    Text(t("purchases"))
    SupportStatus(notice)
}

@Composable
internal fun NativePrivacyScreen(onReport: () -> Unit) {
    val language = LocalNativeUiLanguage.current
    fun t(key: String) = NativeSupportText.get(language, key)
    fun old(key: String) = NativeSettingsDetailStrings.get(language, key)
    var notice by remember { mutableStateOf("") }
    SupportHeading(t("privacyAndroid"))
    Text(t("account"))
    Text(old("storage"))
    Text(t("privacyBackup"))
    Text(t("privacyLocal"))
    Text(t("privacyNetwork"))
    Text(t("privacyPush"))
    Text(old("sharing"))
    Text(t("external"))
    SupportLink(old("fullPolicy"), PRIVACY_URL, language) {
        notice = NativeSettingsHubStrings.get(language, "openFailed")
    }
    NativeHomeDestinationRow(t("report"), onClick = onReport)
    SupportStatus(notice)
}

@Composable
internal fun NativeAccessibilityScreen(onReport: () -> Unit) {
    val language = LocalNativeUiLanguage.current
    fun t(key: String) = NativeSupportText.get(language, key)
    for (key in listOf("talkBack", "navigation", "reading", "originalContent")) {
        Text(NativeSettingsAccessibilityStrings.get(language, key))
    }
    Text(t("visual"))
    Text(t("feedback"))
    NativeHomeDestinationRow(t("report"), onClick = onReport)
}

@Composable
internal fun NativeSupportPage(route: String, catalog: Catalog, onBack: () -> Unit) {
    val language = LocalNativeUiLanguage.current
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
        .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onBack) { Text(NativeUiText.get(language, "back")) }
        Text(if (route == "book") NativeSettingsDetailStrings.get(language, "myBook")
            else NativeSupportText.get(language, "report"),
            style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        if (route == "book") NativeBookScreen(language) else NativeAccessibilityReportScreen(language, catalog)
    }
}

private fun diagnostics(context: Context, language: String, catalog: Catalog): String {
    fun t(key: String) = NativeSupportText.get(language, key)
    val version = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val build = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        "${info.versionName.orEmpty()} ($build)"
    }.getOrDefault(NativeSettingsHubStrings.get(language, "unknown"))
    val accessibility = context.getSystemService(AccessibilityManager::class.java)
    // Only allowlisted, non-unique device details. Never inspect enabled service names,
    // paths, URLs, credentials, library content, logs, account or advertising identifiers.
    return listOf(
        "TifloAcosta Android: $version",
        "Android: ${Build.VERSION.RELEASE}",
        t("device") + ": " + Build.MANUFACTURER + " " + Build.MODEL,
        t("touch") + ": " + t(if (accessibility?.isTouchExplorationEnabled == true) "on" else "off"),
        t("fontScale") + ": " + context.resources.configuration.fontScale,
        NativeUiText.get(language, "resources") + ": " + catalog.resources.size,
        NativeUiText.get(language, "videos") + ": " + catalog.videos.size,
        NativeUiText.get(language, "news") + ": " + catalog.news.size
    ).joinToString("\n")
}

@Composable
private fun NativeAccessibilityReportScreen(language: String, catalog: Catalog) {
    val context = LocalContext.current
    fun t(key: String) = NativeSupportText.get(language, key)
    val categories = listOf(NativeUiText.get(language, "accessibility") + " / TalkBack", "TifloLector",
        NativeUiText.get(language, "resources"), NativeUiText.get(language, "news"),
        NativeUiText.get(language, "videos"), "Podcast", NativeSettingsHubStrings.get(language, "notifications"), t("other"))
    // Draft kept only in composition; no preference, file, network or background job.
    var category by remember { mutableStateOf(0) }
    var detail by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf("") }
    var includeDiagnostics by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val diagnosticText = if (includeDiagnostics) diagnostics(context, language, catalog) else null
    val report = NativeSupportReportLogic.format(t("reportSubject"), t("section"), categories[category],
        t("description"), detail, t("steps"), steps, t("diagnostic"), diagnosticText)
    val canSend = detail.isNotBlank()
    ReaderCompactChoice(t("section"), categories, category) { category = it; notice = "" }
    OutlinedTextField(detail, { detail = it.take(3000); notice = "" }, modifier = Modifier.fillMaxWidth(),
        label = { Text(t("description")) }, minLines = 4)
    OutlinedTextField(steps, { steps = it.take(1500); notice = "" }, modifier = Modifier.fillMaxWidth(),
        label = { Text(t("steps")) }, minLines = 3)
    SupportHeading(t("diagnostic"))
    Row(Modifier.fillMaxWidth().toggleable(value = includeDiagnostics, role = Role.Checkbox,
        onValueChange = { includeDiagnostics = it; notice = "" }).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = includeDiagnostics, onCheckedChange = null)
        Text(t("include"))
    }
    Text(t("diagnosticNote"))
    if (diagnosticText != null) SelectionContainer { Text(diagnosticText) }
    Text(t("reviewNote"))
    OutlinedButton(enabled = canSend, modifier = Modifier.fillMaxWidth(),
        onClick = { preview = !preview }) { Text(t(if (preview) "hidePreview" else "preview")) }
    if (preview && canSend) SelectionContainer { Text(report) }
    Button(enabled = canSend, modifier = Modifier.fillMaxWidth(), onClick = {
        notice = if (supportMail(context, t("reportSubject"), report)) "" else t("mailUnavailable")
    }) { Text(t("emailReport")) }
    OutlinedButton(enabled = canSend, modifier = Modifier.fillMaxWidth(), onClick = {
        notice = if (supportShare(context, report, t("reportSubject"))) "" else NativeSettingsHubStrings.get(language, "openFailed")
    }) { Text(t("shareReport")) }
    OutlinedButton(enabled = canSend, modifier = Modifier.fillMaxWidth(), onClick = {
        val success = runCatching {
            val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
            val clip = ClipData.newPlainText(t("reportSubject"), report)
            if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
            clipboard.setPrimaryClip(clip)
        }.isSuccess
        notice = if (success) t("copied") else NativeSettingsHubStrings.get(language, "openFailed")
    }) { Text(t("copyReport")) }
    SupportStatus(notice)
}
