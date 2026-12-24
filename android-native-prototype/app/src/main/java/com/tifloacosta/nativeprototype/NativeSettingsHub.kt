package com.tifloacosta.nativeprototype

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
internal fun NativeSettingsNotifications(language: String, onPersonalNews: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val prefs = remember(context) { context.getSharedPreferences("native-app-settings-v1", Context.MODE_PRIVATE) }
    val manager = remember(context) { NotificationManagerCompat.from(context) }
    val receiver = remember(context) {
        ComponentName(context.packageName, "com.tifloacosta.app.NativePushConsentReceiver")
    }
    val pushAvailable = remember(receiver) {
        runCatching { context.packageManager.getReceiverInfo(receiver, 0) }.isSuccess
    }
    var permitted by remember { mutableStateOf(manager.areNotificationsEnabled()) }
    var notice by remember { mutableStateOf("") }
    fun label(key: String) = NativeSettingsHubStrings.get(language, key)
    DisposableEffect(lifecycle, manager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permitted = manager.areNotificationsEnabled()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    fun openSettings(intent: Intent) {
        notice = if (runCatching { context.startActivity(intent) }.isSuccess) "" else label("openFailed")
    }
    Text(label(if (permitted) "systemAllowed" else "systemBlocked"),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Text(label("permissionNote"))
    if (pushAvailable) {
        Button(modifier = Modifier.fillMaxWidth(), onClick = {
            // Keep the existing explicit OneSignal enable flow; no changes
            // to consent or subscriptions merely by opening this screen.
            val result = runCatching {
                val consent = Intent("com.tifloacosta.app.ENABLE_NOTIFICATIONS").apply {
                    component = receiver
                }
                context.sendBroadcast(consent)
                prefs.edit().putBoolean("push-consent", true).apply()
            }
            notice = label(if (result.isSuccess) "requested" else "requestFailed")
            permitted = manager.areNotificationsEnabled()
        }) { Text(NativeUiText.get(language, "notifications")) }
    } else {
        Text(label("pushUnavailable"))
    }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        })
    }) { Text(label("managePermission")) }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + context.packageName)))
    }) { Text(NativeUiText.get(language, "androidPermissions")) }
    // Private feeds have their own opt-in and scheduler; do not confuse
    // Android's permission with individual subscriptions or push delivery.
    NativeHomeDestinationRow(label("personalNews"), onClick = onPersonalNews)
    Text(label("personalNote"))
    if (notice.isNotBlank()) Text(notice, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun NativeSettingsAppInfo(language: String) {
    val context = LocalContext.current
    val version = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val build = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            info.versionName.orEmpty().takeIf { it.isNotBlank() }?.let { "$it ($build)" }
        }.getOrNull()
    }
    var error by remember { mutableStateOf(false) }
    Text(NativeSettingsHubStrings.get(language, "version") + ": " +
        (version ?: NativeSettingsHubStrings.get(language, "unknown")))
    Button(modifier = Modifier.fillMaxWidth(), onClick = {
        error = !nativeExternal(context, "https://tifloacosta.com")
    }) { Text(NativeSettingsHubStrings.get(language, "website")) }
    if (error) Text(NativeSettingsHubStrings.get(language, "openFailed"),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/** Spanish, English, French, German, Italian and Portuguese. */
internal object NativeSettingsHubStrings {
    private val languages = listOf("es", "en", "fr", "de", "it", "pt")
    private val rows = mapOf(
        "backup" to listOf("Copias de seguridad de TifloLector", "TifloLector backups", "Sauvegardes de TifloLector", "TifloLector-Sicherungen", "Backup di TifloLector", "Cópias de segurança do TifloLector"),
        "notifications" to listOf("Notificaciones y permisos", "Notifications and permissions", "Notifications et autorisations", "Benachrichtigungen und Berechtigungen", "Notifiche e autorizzazioni", "Notificações e permissões"),
        "app" to listOf("Aplicación", "Application", "Application", "App", "Applicazione", "Aplicação"),
        "systemAllowed" to listOf("Permiso general de Android: concedido.", "General Android permission: granted.", "Autorisation générale Android : accordée.", "Allgemeine Android-Berechtigung: erteilt.", "Autorizzazione generale Android: concessa.", "Permissão geral do Android: concedida."),
        "systemBlocked" to listOf("Permiso general de Android: bloqueado.", "General Android permission: blocked.", "Autorisation générale Android : bloquée.", "Allgemeine Android-Berechtigung: blockiert.", "Autorizzazione generale Android: bloccata.", "Permissão geral do Android: bloqueada."),
        "permissionNote" to listOf("El permiso general no confirma la recepción de avisos. Revisa también los canales y las preferencias de cada fuente.", "General permission does not confirm delivery. Check notification channels and individual feed preferences.", "L’autorisation générale ne confirme pas la réception. Vérifie aussi les canaux et les préférences de chaque source.", "Die allgemeine Berechtigung bestätigt keine Zustellung. Prüfe auch die Kanäle und Einstellungen einzelner Quellen.", "L’autorizzazione generale non conferma la ricezione. Controlla anche i canali e le preferenze delle singole fonti.", "A permissão geral não confirma a receção. Verifica também os canais e as preferências de cada fonte."),
        "requested" to listOf("Solicitud enviada. Comprueba el permiso de Android.", "Request sent. Check Android permission.", "Demande envoyée. Vérifie l’autorisation Android.", "Anfrage gesendet. Prüfe die Android-Berechtigung.", "Richiesta inviata. Controlla l’autorizzazione Android.", "Pedido enviado. Verifica a permissão do Android."),
        "requestFailed" to listOf("No se pudo solicitar la activación.", "Could not request activation.", "Impossible de demander l’activation.", "Aktivierung konnte nicht angefordert werden.", "Impossibile richiedere l’attivazione.", "Não foi possível solicitar a ativação."),
        "pushUnavailable" to listOf("Los avisos push no están disponibles en esta compilación.", "Push notifications are unavailable in this build.", "Les notifications push ne sont pas disponibles dans cette version.", "Push-Benachrichtigungen sind in diesem Build nicht verfügbar.", "Le notifiche push non sono disponibili in questa build.", "As notificações push não estão disponíveis nesta compilação."),
        "managePermission" to listOf("Gestionar notificaciones en Android", "Manage notifications in Android", "Gérer les notifications dans Android", "Benachrichtigungen in Android verwalten", "Gestisci notifiche in Android", "Gerir notificações no Android"),
        "personalNews" to listOf("Mis fuentes: avisos personales", "My feeds: personal alerts", "Mes sources : alertes personnelles", "Meine Quellen: persönliche Hinweise", "Le mie fonti: avvisi personali", "As minhas fontes: avisos pessoais"),
        "personalNote" to listOf("En Gestionar fuentes puedes activar o desactivar los avisos de cada fuente y elegir cómo agruparlos.", "In Manage feeds, enable or disable alerts per feed and choose how to group them.", "Dans Gérer les sources, active ou désactive les alertes par source et choisis leur regroupement.", "Unter Quellen verwalten kannst du Hinweise pro Quelle aktivieren oder deaktivieren und gruppieren.", "In Gestisci fonti puoi attivare o disattivare gli avvisi per fonte e raggrupparli.", "Em Gerir fontes, ativa ou desativa os avisos por fonte e escolhe como agrupá-los."),
        "version" to listOf("Versión", "Version", "Version", "Version", "Versione", "Versão"),
        "unknown" to listOf("No disponible", "Unavailable", "Indisponible", "Nicht verfügbar", "Non disponibile", "Indisponível"),
        "website" to listOf("Sitio web de TifloAcosta", "TifloAcosta website", "Site web de TifloAcosta", "TifloAcosta-Website", "Sito web di TifloAcosta", "Site do TifloAcosta"),
        "openFailed" to listOf("No se pudo abrir.", "Could not open.", "Impossible d’ouvrir.", "Konnte nicht geöffnet werden.", "Impossibile aprire.", "Não foi possível abrir.")
    )
    fun get(language: String, key: String): String =
        rows.getValue(key)[languages.indexOf(language).coerceAtLeast(0)]
}
