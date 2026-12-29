package com.tifloacosta.nativeprototype

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object NativeAppSettingsBackup {
    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("native-app-settings-v1", Context.MODE_PRIVATE)

    fun capture(context: Context): NativeAppSettingsSnapshot {
        val p = prefs(context)
        val visual = NativeVisualPreferences.read(p)
        return NativeAppSettingsSnapshot(
            p.getString("language", "").orEmpty().takeIf { it in NativeAppSettingsSnapshot.languages } ?: "",
            p.getString("theme", "system").orEmpty().takeIf { it in NativeAppSettingsSnapshot.themes } ?: "system",
            visual.textSize, visual.lineSpacing, visual.strongText, p.getBoolean("adjustable-menus", false)
        )
    }

    /** Only the explicitly portable keys, in one editor. Never clear or copy other stores. */
    fun restore(context: Context, snapshot: NativeAppSettingsSnapshot): Boolean =
        prefs(context).edit()
            .putString("language", snapshot.language)
            .putString("theme", snapshot.theme)
            .putInt(NativeVisualPreferences.TEXT_SIZE, snapshot.textSize)
            .putInt(NativeVisualPreferences.LINE_SPACING, snapshot.lineSpacing)
            .putBoolean(NativeVisualPreferences.STRONG_TEXT, snapshot.strongText)
            .putBoolean("enlarged", snapshot.textSize > 0)
            .putBoolean("adjustable-menus", snapshot.adjustableMenus)
            .commit()

    suspend fun read(context: Context, uri: Uri): NativeAppSettingsSnapshot = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open settings backup")
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(1024)
            while (true) {
                ensureActive()
                val count = stream.read(buffer)
                if (count < 0) break
                require(count > 0 && output.size() + count <= NativeAppSettingsSnapshot.MAX_BYTES)
                output.write(buffer, 0, count)
            }
            NativeAppSettingsSnapshot.decode(output.toByteArray())
        }
    }

    suspend fun write(context: Context, uri: Uri, snapshot: NativeAppSettingsSnapshot) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot write settings backup")
        output.use { it.write(snapshot.encode()) }
    }
}

internal fun nativeAppBackupText(language: String, key: Int): String {
    val index = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Copia de la configuración general","General settings backup","Sauvegarde des réglages généraux","Sicherung der allgemeinen Einstellungen","Backup delle impostazioni generali","Cópia das definições gerais"),
        listOf("Guarda el idioma, aspecto, tamaño y espaciado del texto, texto reforzado y estilo de navegación. No incluye libros, archivos, cuentas, contraseñas ni claves.","Save language, appearance, text size and spacing, stronger text and navigation style. Books, files, accounts, passwords and keys are not included.","Enregistre la langue, l’apparence, la taille et l’espacement du texte, le texte renforcé et le style de navigation. Sans livres, fichiers, comptes, mots de passe ni clés.","Sichert Sprache, Darstellung, Textgröße und -abstand, stärkeren Text und Navigationsstil. Bücher, Dateien, Konten, Passwörter und Schlüssel sind nicht enthalten.","Salva lingua, aspetto, dimensione e spaziatura del testo, testo rinforzato e stile di navigazione. Non include libri, file, account, password o chiavi.","Guarda idioma, aparência, tamanho e espaçamento do texto, texto reforçado e estilo de navegação. Não inclui livros, ficheiros, contas, palavras-passe nem chaves."),
        listOf("Crear copia","Create backup","Créer une sauvegarde","Sicherung erstellen","Crea backup","Criar cópia"),
        listOf("Recuperar copia","Restore backup","Restaurer une sauvegarde","Sicherung wiederherstellen","Ripristina backup","Restaurar cópia"),
        listOf("Copia guardada.","Backup saved.","Sauvegarde enregistrée.","Sicherung gespeichert.","Backup salvato.","Cópia guardada."),
        listOf("Configuración general recuperada.","General settings restored.","Réglages généraux restaurés.","Allgemeine Einstellungen wiederhergestellt.","Impostazioni generali ripristinate.","Definições gerais restauradas."),
        listOf("No se pudo completar la copia.","Could not complete the backup.","Impossible de terminer la sauvegarde.","Die Sicherung konnte nicht abgeschlossen werden.","Impossibile completare il backup.","Não foi possível concluir a cópia."),
        listOf("La copia no es válida o no se puede leer. No se han cambiado tus ajustes.","The backup is invalid or unreadable. Your settings have not changed.","La sauvegarde est invalide ou illisible. Vos réglages restent inchangés.","Die Sicherung ist ungültig oder nicht lesbar. Deine Einstellungen wurden nicht geändert.","Il backup non è valido o non è leggibile. Le impostazioni non sono cambiate.","A cópia não é válida ou não pode ser lida. As suas definições não foram alteradas."),
        listOf("Recuperar configuración general","Restore general settings","Restaurer les réglages généraux","Allgemeine Einstellungen wiederherstellen","Ripristina impostazioni generali","Restaurar definições gerais"),
        listOf("Se sustituirán únicamente los ajustes generales indicados. No se modificará la biblioteca, las cuentas ni los archivos. ¿Continuar?","Only the listed general settings will be replaced. The library, accounts and files will not change. Continue?","Seuls les réglages généraux indiqués seront remplacés. La bibliothèque, les comptes et les fichiers resteront inchangés. Continuer ?","Nur die genannten allgemeinen Einstellungen werden ersetzt. Bibliothek, Konten und Dateien bleiben unverändert. Fortfahren?","Verranno sostituite solo le impostazioni generali indicate. La biblioteca, gli account e i file non cambieranno. Continuare?","Serão substituídas apenas as definições gerais indicadas. A biblioteca, as contas e os ficheiros não serão alterados. Continuar?"),
        listOf("Recuperar","Restore","Restaurer","Wiederherstellen","Ripristina","Restaurar"),
        listOf("Cancelar","Cancel","Annuler","Abbrechen","Annulla","Cancelar"),
        listOf("No se pudo confirmar el guardado de los ajustes. Comprueba la configuración.","Could not confirm settings were saved. Check your settings.","Impossible de confirmer l’enregistrement des réglages. Vérifiez vos réglages.","Das Speichern der Einstellungen konnte nicht bestätigt werden. Prüfe deine Einstellungen.","Impossibile confermare il salvataggio delle impostazioni. Controlla le impostazioni.","Não foi possível confirmar a gravação das definições. Verifique as definições.")
    )[key][index]
}

@Composable
internal fun NativeAppSettingsBackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val language = LocalNativeUiLanguage.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<NativeAppSettingsSnapshot?>(null) }
    // Store message keys, not translations, because restoration may change the UI language.
    var status by remember { mutableStateOf<Int?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && !working) {
            working = true; status = null
            scope.launch {
                try {
                    NativeAppSettingsBackup.write(context, uri, NativeAppSettingsBackup.capture(context))
                    status = 4
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = 6 }
                finally { working = false }
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !working) {
            working = true; status = null; pending = null
            scope.launch {
                try { pending = NativeAppSettingsBackup.read(context, uri) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = 7 }
                finally { working = false }
            }
        }
    }
    BackHandler { if (!working) onBack() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack, enabled = !working) { Text(NativeUiText.get(language, "back")) }
        Text(nativeAppBackupText(language, 0), style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        Text(nativeAppBackupText(language, 1))
        Button(onClick = { save.launch(NativeAppSettingsSnapshot.FILE_NAME) },
            enabled = !working, modifier = Modifier.fillMaxWidth()) { Text(nativeAppBackupText(language, 2)) }
        Button(onClick = { open.launch(arrayOf("text/plain", "application/octet-stream")) },
            enabled = !working, modifier = Modifier.fillMaxWidth()) { Text(nativeAppBackupText(language, 3)) }
        if (working) Text(NativeUiText.get(language, "loading"), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        status?.let { Text(nativeAppBackupText(language, it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    }
    pending?.let { snapshot ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(nativeAppBackupText(language, 8)) },
            text = { Text(nativeAppBackupText(language, 9)) },
            confirmButton = { TextButton(onClick = {
                pending = null; working = true; status = null
                scope.launch {
                    try {
                        val success = withContext(Dispatchers.IO) { NativeAppSettingsBackup.restore(context, snapshot) }
                        status = if (success) 5 else 12
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = 12 }
                    finally { working = false }
                }
            }) { Text(nativeAppBackupText(language, 10)) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(nativeAppBackupText(language, 11)) } }
        )
    }
}
