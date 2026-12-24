package com.tifloacosta.nativeprototype

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.launch

/** Only Android/Compose destinations. No WebView is needed to use these screens. */
object NativeDestinations {
    const val SEARCH = 4
    const val NEW_CONTENT = 5
    const val DOWNLOADS = 6
    const val FAVORITES = 7
    const val PODCAST = 8
    const val CONTACT = 9
    const val PRIVACY = 10
    const val SETTINGS = 11
    const val SOUND_SEARCH = 12
    const val YOUTUBE_SEARCH = 13
}

/** Separate from the reader's bookmarks and folders. Never clear older localStorage. */
class NativeContentFavorites(context: Context) {
    private val prefs = context.getSharedPreferences("native-content-favorites-v1", Context.MODE_PRIVATE)
    private val key = "favorites"
    companion object { private val lock=Any() }

    fun readReferences(): List<Pair<String,String>> = synchronized(lock) {
        NativeFavoritePayload.references(prefs.getString(key,"[]") ?: "[]")
    }
    fun list(): List<Pair<String,String>> = runCatching { readReferences() }.getOrDefault(emptyList())

    // Explicit, idempotent change. Unknown entries and all other valid favorites are retained.
    fun setFavorite(kind: String,id: String,active: Boolean): Boolean = synchronized(lock) {
        if(!NativeFavoritesLogic.valid(kind,id)) return@synchronized false
        try {
            val raw=prefs.getString(key,"[]") ?: "[]"
            val revised=NativeFavoritePayload.set(raw,kind,id,active)
            revised==raw || prefs.edit().putString(key,revised).commit()
        } catch(_: Exception) { false }
    }

    // Preserve the established toggle API for Recursos, Actualidad, Novedades and search.
    fun toggle(kind: String,id: String): Boolean = synchronized(lock) {
        if(!NativeFavoritesLogic.valid(kind,id)) return@synchronized false
        val was=try { (kind to id) in readReferences() } catch(_: Exception) { return@synchronized false }
        if(setFavorite(kind,id,!was)) !was else was
    }
}

internal fun nativeExternal(context: Context, url: String): Boolean {
    if (!MediaLogic.validWebUrl(url)) return false
    return try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        true
    } catch (_: Exception) { false }
}

@Composable
private fun NativeCatalogResult(
    item: CatalogItem,
    kind: String,
    english: Boolean,
    favorites: NativeContentFavorites,
    isFavorite: Boolean,
    onOpenVideo: (CatalogItem) -> Unit,
    onFavoriteChange: () -> Unit
) {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    var details by remember(item.id, kind) { mutableStateOf(false) }
    var notice by remember(item.id,kind) { mutableStateOf("") }
    val favoriteAction=NativeFavoritesText.get(uiLanguage,if(isFavorite) "remove" else "add")
    fun changeFavorite() {
        if(favorites.setFavorite(kind,item.id,!isFavorite)) {
            notice=NativeFavoritesText.get(uiLanguage,if(isFavorite) "removed" else "added")
            onFavoriteChange()
        } else notice=NativeFavoritesText.get(uiLanguage,"error")
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        OutlinedButton(modifier = Modifier.fillMaxWidth().semantics {
            if(isFavorite) stateDescription=NativeFavoritesText.get(uiLanguage,kind)
            customActions=listOf(CustomAccessibilityAction(favoriteAction) { changeFavorite(); true })
        }, onClick = {
            if (kind == "video") onOpenVideo(item) else details = true
        }) {
            Text(item.title)
        }
        if(notice.isNotBlank()) Text(notice,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
    }
    if (details) AlertDialog(
        onDismissRequest = { details = false },
        title = { Text(item.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.summary.ifBlank { NativeSecondaryStrings.get(uiLanguage, "noDescription") })
                if (kind == "resource") NativeResourceShareButton(item, uiLanguage)
                TextButton(onClick = { changeFavorite() }) { Text(favoriteAction) }
            }
        },
        confirmButton = {
            if (item.url.isNotBlank()) TextButton(onClick = {
                nativeExternal(context, item.url)
            }) { Text(NativeSecondaryStrings.get(uiLanguage, "openSource")) }
        },
        dismissButton = { TextButton(onClick = { details = false }) {
            Text(NativeSecondaryStrings.get(uiLanguage, "close"))
        } }
    )
}

@Composable
fun NativeSecondaryScreen(
    destination: Int,
    english: Boolean,
    catalog: Catalog,
    media: List<MediaItem>,
    initialText: String = "",
    onBack: () -> Unit,
    onOpenVideo: (CatalogItem) -> Unit,
    onSearchYouTube: () -> Unit
) {
    val context = LocalContext.current
    val favorites = remember(context) { NativeContentFavorites(context.applicationContext) }
    var favoriteGeneration by remember { mutableIntStateOf(0) }
    var query by rememberSaveable(destination, initialText) {
        mutableStateOf(if (destination == NativeDestinations.SEARCH) initialText else "")
    }
    var status by remember(destination) { mutableStateOf("") }
    var settingsDetails by rememberSaveable(destination) { mutableStateOf("") }
    val settingsRootScroll = rememberScrollState()
    val settingsDetailScroll = rememberScrollState()
    LaunchedEffect(settingsDetails) {
        if (settingsDetails.isNotEmpty()) settingsDetailScroll.scrollTo(0)
    }
    // These screens own their scroll, title and Back action. Do not nest them
    // inside the settings scroll or expose a second Back button.
    if (destination == NativeDestinations.SETTINGS && settingsDetails == "backup") {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            NativeReaderBackupScreen(english, onRestored = {}, onBack = { settingsDetails = "" })
        }
        // TifloLector reloads its library from disk on the next entry.
        return
    }
    if (destination == NativeDestinations.SETTINGS && settingsDetails == "personalNews") {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            NativePersonalNewsScreen(LocalNativeUiLanguage.current) { settingsDetails = "notifications" }
        }
        return
    }
    BackHandler(enabled = destination == NativeDestinations.SETTINGS && settingsDetails.isNotEmpty()) {
        settingsDetails = ""
    }
    val all = catalog.news.map { "news" to it } +
        catalog.resources.map { "resource" to it } +
        catalog.videos.map { "video" to it }
    val uiLanguage = LocalNativeUiLanguage.current
    val favoriteRefs=remember(favoriteGeneration) { favorites.list().toSet() }
    val filtered = when (destination) {
        NativeDestinations.SEARCH -> all.filter { (_, item) ->
            query.trim().length >= 2 && CatalogLogic.matchesQuery(item, query)
        }
        else -> emptyList()
    }
    val heading = when (destination) {
        NativeDestinations.SEARCH -> NativeUiText.get(uiLanguage, "search")
        NativeDestinations.PODCAST -> NativePodcastStrings.get(uiLanguage, "title")
        NativeDestinations.CONTACT -> NativeUiText.get(uiLanguage, "contact")
        NativeDestinations.PRIVACY -> NativeUiText.get(uiLanguage, "privacy")
        NativeDestinations.SETTINGS -> when (settingsDetails) {
            "visual" -> nativeVisualText(uiLanguage, 0)
            "guide" -> NativeUsageGuideStrings.get(uiLanguage, "guide")
            "storage" -> nativeCacheText(uiLanguage, 0)
            "personalization" -> nativeMenuStyleText(uiLanguage, 0)
            "notifications" -> NativeSettingsHubStrings.get(uiLanguage, "notifications")
            "app" -> NativeSettingsHubStrings.get(uiLanguage, "app")
            "" -> NativeUiText.get(uiLanguage, "settings")
            else -> NativeUiText.get(uiLanguage, settingsDetails)
        }
        NativeDestinations.SOUND_SEARCH -> NativeUiText.get(uiLanguage, "sounds")
        else -> NativeUiText.get(uiLanguage, "youtubeSearch")
    }
    Column(modifier = Modifier.fillMaxWidth().then(
        if (destination == NativeDestinations.SETTINGS) Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
        else Modifier
    ).padding(16.dp).then(
        if (destination == NativeDestinations.SETTINGS) Modifier.verticalScroll(
            if (settingsDetails.isEmpty()) settingsRootScroll else settingsDetailScroll
        )
        else Modifier
    ),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextButton(onClick = {
            if (destination == NativeDestinations.SETTINGS && settingsDetails.isNotEmpty()) settingsDetails = ""
            else onBack()
        }) { Text(NativeUiText.get(uiLanguage, "back")) }
        Text(heading, style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        if (destination == NativeDestinations.SEARCH) {
            OutlinedTextField(query, { query = it.take(160) },
                label = { Text(NativeSecondaryStrings.get(uiLanguage, "searchLabel")) },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
            if (filtered.isEmpty()) Text(NativeSecondaryStrings.get(uiLanguage, "empty"))
            else {
                Text("${filtered.size} " + NativeSecondaryStrings.get(uiLanguage, "result"))
                LazyColumn {
                    items(filtered, key = { it.first + ":" + it.second.id }) { (kind, item) ->
                        NativeCatalogResult(item, kind, english, favorites, (kind to item.id) in favoriteRefs, onOpenVideo) {
                            favoriteGeneration++
                        }
                    }
                }
            }
        } else when (destination) {
            NativeDestinations.PODCAST -> NativePodcastScreen(english, media)
            NativeDestinations.CONTACT -> NativeContactScreen()
            NativeDestinations.PRIVACY -> NativePrivacyScreen()
            NativeDestinations.SETTINGS -> NativeSettingsScreen(settingsDetails) { settingsDetails = it }
            NativeDestinations.SOUND_SEARCH -> NativeSoundSearchScreen(english)
            NativeDestinations.YOUTUBE_SEARCH -> {
                Text(NativeSecondaryStrings.get(uiLanguage, "youtubeResults"))
                TextButton(onClick = onSearchYouTube) {
                    Text(NativeSecondaryStrings.get(uiLanguage, "searchVideos"))
                }
            }
        }
        if (status.isNotEmpty()) Text(status)
    }
}

@Composable
private fun NativeContactScreen() {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    val contacts = listOf(
        "WhatsApp" to "https://wa.me/34603516398",
        "Instagram" to "https://www.instagram.com/tifloacosta/",
        "Facebook" to "https://www.facebook.com/profile.php?id=61586738581998"
    )
    var book by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(NativeSettingsDetailStrings.get(uiLanguage, "directContact"),
            style = MaterialTheme.typography.titleMedium)
        contacts.forEach { (label, url) ->
            Button(modifier = Modifier.fillMaxWidth(), onClick = { nativeExternal(context, url) }) {
                Text(label)
            }
        }
        Button(modifier = Modifier.fillMaxWidth(), onClick = {
            val email = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:tifloacosta@gmail.com"))
            runCatching { context.startActivity(email) }
        }) { Text(NativeSettingsDetailStrings.get(uiLanguage, "email")) }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { book = true }) {
            Text(NativeSettingsDetailStrings.get(uiLanguage, "myBook"))
        }
    }
    if (book) AlertDialog(
        onDismissRequest = { book = false },
        title = { Text("La vida vista desde donde estoy") },
        text = { Text(NativeSettingsDetailStrings.get(uiLanguage, "bookDescription")) },
        confirmButton = { TextButton(onClick = {
            nativeExternal(context, "https://www.amazon.es/s?k=9798185909218&i=stripbooks")
        }) { Text(NativeSettingsDetailStrings.get(uiLanguage, "print")) } },
        dismissButton = { TextButton(onClick = { book = false }) { Text(NativeSettingsDetailStrings.get(uiLanguage, "close")) } }
    )
}

@Composable
private fun NativePrivacyScreen() {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(NativeSettingsDetailStrings.get(uiLanguage, "account"))
        Text(NativeSettingsDetailStrings.get(uiLanguage, "storage"))
        Text(NativeSettingsDetailStrings.get(uiLanguage, "notifications"))
        Text(NativeSettingsDetailStrings.get(uiLanguage, "sharing"))
        Button(onClick = { nativeExternal(context, "https://tifloacosta.com/privacidad/") }) {
            Text(NativeSettingsDetailStrings.get(uiLanguage, "fullPolicy"))
        }
    }
}

@Composable
private fun NativeAccessibilityScreen() {
    val uiLanguage = LocalNativeUiLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(NativeSettingsAccessibilityStrings.get(uiLanguage, "talkBack"))
        Text(NativeSettingsAccessibilityStrings.get(uiLanguage, "navigation"))
        Text(NativeSettingsAccessibilityStrings.get(uiLanguage, "largerText"))
        Text(NativeSettingsAccessibilityStrings.get(uiLanguage, "reading"))
        Text(NativeSettingsAccessibilityStrings.get(uiLanguage, "originalContent"))
        Text(NativeSettingsAccessibilityStrings.get(uiLanguage, "feedback"))
    }
}

@Composable
private fun NativeSettingsScreen(details: String, onDetails: (String) -> Unit) {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    val prefs = remember(context) {
        context.getSharedPreferences("native-app-settings-v1", Context.MODE_PRIVATE)
    }
    var language by remember { mutableStateOf(prefs.getString("language", "") ?: "") }
    if (details.isNotEmpty()) {
        when (details) {
            "visual" -> NativeVisualSettingsScreen(uiLanguage, prefs)
            "privacy" -> NativePrivacyScreen()
            "accessibility" -> NativeAccessibilityScreen()
            "guide" -> NativeUsageGuideScreen()
            "storage" -> NativeStorageCacheScreen(uiLanguage)
            "personalization" -> NativeMenuStyleSettings(uiLanguage)
            "notifications" -> NativeSettingsNotifications(uiLanguage) { onDetails("personalNews") }
            "app" -> NativeSettingsAppInfo(uiLanguage)
            "contact" -> NativeContactScreen()
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ReaderCompactChoice(
            NativeUiText.get(uiLanguage, "language"),
            NativeUiText.choices.map { it.second },
            NativeUiText.choices.indexOfFirst {
                it.first == language.ifEmpty { uiLanguage }
            }.coerceAtLeast(0)
        ) { selected ->
            val code = NativeUiText.choices[selected].first
            language = code; prefs.edit().putString("language", code).apply()
        }
        // A single accessible navigation row per independent destination.
        Surface(color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column {
                NativeHomeDestinationRow(nativeVisualText(uiLanguage, 0)) { onDetails("visual") }
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(nativeMenuStyleText(uiLanguage, 0)) { onDetails("personalization") }
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(nativeCacheText(uiLanguage, 0)) { onDetails("storage") }
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(NativeSettingsHubStrings.get(uiLanguage, "backup")) { onDetails("backup") }
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(NativeSettingsHubStrings.get(uiLanguage, "notifications")) { onDetails("notifications") }
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(NativeUiText.get(uiLanguage, "contact")) { onDetails("contact") }
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(NativeUiText.get(uiLanguage, "privacy")) { onDetails("privacy") }
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(NativeUiText.get(uiLanguage, "accessibility")) { onDetails("accessibility") }
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(NativeUsageGuideStrings.get(uiLanguage, "guide")) { onDetails("guide") }
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(NativeSettingsHubStrings.get(uiLanguage, "app")) { onDetails("app") }
            }
        }
    }
}

@Composable
private fun NativeVisualSettingsScreen(uiLanguage: String, prefs: android.content.SharedPreferences) {
    var theme by remember { mutableStateOf(prefs.getString("theme", "system") ?: "system") }
    var visual by remember { mutableStateOf(NativeVisualPreferences.read(prefs)) }
    var status by remember { mutableStateOf("") }
    fun applyVisual(next: NativeVisualPreferences) {
        visual = next
        next.save(prefs)
        status = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Preserve the explicit ordinary light/dark options Android already offers.
        val themes = listOf("system" to NativeUiText.get(uiLanguage, "system"),
            "light" to NativeUiText.get(uiLanguage, "light"),
            "dark" to NativeUiText.get(uiLanguage, "dark"),
            "contrast-light" to NativeUiText.get(uiLanguage, "contrastLight"),
            "contrast-dark" to NativeUiText.get(uiLanguage, "contrastDark"))
        ReaderCompactChoice(
            NativeUiText.get(uiLanguage, "appearance"), themes.map { it.second },
            themes.indexOfFirst { it.first == theme }.coerceAtLeast(0)
        ) { selected ->
            val code = themes[selected].first
            theme = code; prefs.edit().putString("theme", code).apply()
            status = ""
        }
        ReaderCompactChoice(nativeVisualText(uiLanguage, 1),
            (2..5).map { nativeVisualText(uiLanguage, it) }, visual.textSize) {
            applyVisual(visual.copy(textSize = it))
        }
        Text(nativeVisualText(uiLanguage, 12), style = MaterialTheme.typography.bodySmall)
        ReaderCompactChoice(nativeVisualText(uiLanguage, 6),
            (7..9).map { nativeVisualText(uiLanguage, it) }, visual.lineSpacing) {
            applyVisual(visual.copy(lineSpacing = it))
        }
        Row(
            modifier = Modifier.fillMaxWidth().toggleable(
                value = visual.strongText, role = Role.Checkbox,
                onValueChange = { applyVisual(visual.copy(strongText = it)) }
            ).heightIn(min = 48.dp).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(nativeVisualText(uiLanguage, 10), modifier = Modifier.weight(1f))
            Checkbox(checked = visual.strongText, onCheckedChange = null)
        }
        Button(onClick = {
            theme = "system"
            prefs.edit().putString("theme", "system").apply()
            applyVisual(NativeVisualPreferences())
            status = nativeVisualText(uiLanguage, 13)
        }) { Text(nativeVisualText(uiLanguage, 11)) }
        if (status.isNotEmpty()) {
            Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

internal fun nativeMenuStyleText(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Personalización","Personalization","Personnalisation","Personalisierung","Personalizzazione","Personalização"),
        listOf("Estilo de navegación por los menús","Menu navigation style","Style de navigation des menus","Menünavigationsstil","Stile di navigazione dei menu","Estilo de navegação nos menus"),
        listOf("Selector ajustable","Adjustable selector","Sélecteur réglable","Verstellbare Auswahl","Selettore regolabile","Seletor ajustável"),
        listOf("Anterior","Previous","Précédent","Zurück","Precedente","Anterior"),
        listOf("Siguiente","Next","Suivant","Weiter","Successivo","Seguinte"),
        listOf("Menú desplegable","Dropdown menu","Menu déroulant","Ausklappmenü","Menu a discesa","Menu pendente"),
        listOf("El cambio se aplica inmediatamente a los selectores compatibles, sin modificar sus valores.","Changes apply immediately to supported selectors without changing their values.","Le changement s’applique immédiatement aux sélecteurs compatibles sans modifier leurs valeurs.","Die Änderung gilt sofort für unterstützte Auswahlfelder, ohne deren Werte zu ändern.","La modifica si applica subito ai selettori compatibili senza cambiarne i valori.","A alteração aplica-se imediatamente aos seletores compatíveis sem alterar os valores.")
    )[key][index]
}

@Composable
private fun NativeMenuStyleSettings(language:String) {
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("native-app-settings-v1",Context.MODE_PRIVATE)}
    val adjustable=LocalNativeAdjustableMenus.current
    Text(nativeMenuStyleText(language,1),modifier=Modifier.semantics{heading()})
    for(value in listOf(false,true)) {
        Row(Modifier.fillMaxWidth().selectable(selected=adjustable==value,role=Role.RadioButton,onClick={prefs.edit().putBoolean("adjustable-menus",value).apply()}).padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
            androidx.compose.material3.RadioButton(selected=adjustable==value,onClick=null)
            Text(nativeMenuStyleText(language,if(value)2 else 5),modifier=Modifier.padding(start=8.dp))
        }
    }
    Text(nativeMenuStyleText(language,6))
}

private fun nativeCacheText(language: String, key: Int): String {
    val index = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Almacenamiento","Storage","Stockage","Speicher","Archiviazione","Armazenamento"),
        listOf("Caché del catálogo público de Multicines","Public cinema catalogue cache","Cache du catalogue public de cinéma","Cache des öffentlichen Kinokatalogs","Cache del catalogo pubblico cinema","Cache do catálogo público de cinema"),
        listOf("Limpiar caché","Clear cache","Vider le cache","Cache leeren","Svuota cache","Limpar cache"),
        listOf("Se eliminarán índices regenerables y archivos de trabajo abandonados de al menos 24 horas. Se conservan Recursos, archivos personales, descargas y conversiones terminadas.","Regenerable indexes and abandoned work files at least 24 hours old will be removed. Resources, personal files, downloads and completed conversions are kept.","Les index régénérables et fichiers de travail abandonnés depuis au moins 24 heures seront supprimés. Ressources, fichiers personnels, téléchargements et conversions terminées sont conservés.","Erneuerbare Indizes und verwaiste Arbeitsdateien ab 24 Stunden werden entfernt. Ressourcen, persönliche Dateien, Downloads und fertige Konvertierungen bleiben erhalten.","Saranno rimossi indici rigenerabili e file di lavoro abbandonati da almeno 24 ore. Risorse, file personali, download e conversioni finite restano.","Serão removidos índices regeneráveis e ficheiros de trabalho abandonados há pelo menos 24 horas. Recursos, ficheiros pessoais, descargas e conversões concluídas mantêm-se."),
        listOf("Bytes eliminados","Bytes removed","Octets supprimés","Gelöschte Bytes","Byte rimossi","Bytes removidos"),
        listOf("El catálogo está en uso. Inténtalo más tarde.","The catalogue is in use. Try again later.","Le catalogue est utilisé. Réessayez plus tard.","Der Katalog wird verwendet. Versuche es später erneut.","Il catalogo è in uso. Riprova più tardi.","O catálogo está em uso. Tente mais tarde."),
        listOf("No se pudo eliminar toda la caché seleccionada.","Some selected cache files could not be removed.","Impossible de supprimer tout le cache sélectionné.","Ein Teil des ausgewählten Caches konnte nicht gelöscht werden.","Impossibile rimuovere tutta la cache selezionata.","Não foi possível remover toda a cache selecionada."),
        listOf("Actualizar información","Refresh information","Actualiser les informations","Informationen aktualisieren","Aggiorna informazioni","Atualizar informações"),
        listOf("Archivos temporales recuperables","Recoverable temporary files","Fichiers temporaires récupérables","Freigebbare temporäre Dateien","File temporanei recuperabili","Ficheiros temporários recuperáveis"),
        listOf("Espacio recuperable comprobado","Verified reclaimable storage","Espace récupérable vérifié","Geprüfter freigebbarer Speicher","Spazio recuperabile verificato","Espaço recuperável verificado"),
        listOf("Limpieza automática de temporales","Automatic temporary cleanup","Nettoyage automatique des temporaires","Automatische Bereinigung temporärer Dateien","Pulizia automatica dei temporanei","Limpeza automática de temporários"),
        listOf("Al abrir la aplicación, como máximo una vez al día, elimina archivos de trabajo abandonados de al menos siete días. Desactivada inicialmente.","On launch, at most daily, removes abandoned work files at least seven days old. Off by default.","Au lancement, au plus une fois par jour, supprime les fichiers de travail abandonnés depuis sept jours. Désactivé par défaut.","Beim Start, höchstens täglich, werden verwaiste Arbeitsdateien ab sieben Tagen entfernt. Standardmäßig aus.","All’avvio, al massimo una volta al giorno, elimina file di lavoro abbandonati da sette giorni. Disattivata per impostazione predefinita.","Ao abrir, no máximo uma vez por dia, elimina ficheiros de trabalho abandonados há sete dias. Desativada inicialmente."),
        listOf("Operaciones activas omitidas; el total es parcial.","Active operations skipped; total is partial.","Opérations actives ignorées ; total partiel.","Aktive Vorgänge übersprungen; Teilsumme.","Operazioni attive escluse; totale parziale.","Operações ativas omitidas; total parcial."),
        listOf("Índice multimedia de Actualidad","News multimedia index","Index multimédia d’actualité","Multimedia-Nachrichtenindex","Indice multimediale delle notizie","Índice multimédia da atualidade")
    )[key][index]
}

@Composable
private fun NativeStorageCacheScreen(language: String) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<NativeCinemaIndex.CleanupResult?>(null) }
    var temporary by remember { mutableStateOf<NativeTemporaryCache.Result?>(null) }
    var media by remember { mutableStateOf<NativeTemporaryCache.Result?>(null) }
    var automatic by remember { mutableStateOf(NativeTemporaryCache.automatic(context)) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    fun perform(clear: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                result = NativeCinemaIndex.manageCache(context,clear)
                temporary = NativeTemporaryCache.manage(context,clear)
                media = MediaRepository.manageCache(context,clear)
            }
            finally { busy = false }
        }
    }
    LaunchedEffect(Unit) { perform(false) }
    Text(nativeCacheText(language,1))
    result?.let { value ->
        if (value.skipped) Text(nativeCacheText(language,5),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
        else {
            Text(android.text.format.Formatter.formatFileSize(context,value.remaining))

            if(value.failed) Text(nativeCacheText(language,6),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
        }
    }
    temporary?.let { value ->
        Text(nativeCacheText(language,8))
        Text(android.text.format.Formatter.formatFileSize(context,value.remaining))
        result?.let { index -> media?.let { publicMedia ->
            Text(nativeCacheText(language,13))
            Text(android.text.format.Formatter.formatFileSize(context,publicMedia.remaining))
            Text(nativeCacheText(language,9)+": "+android.text.format.Formatter.formatFileSize(context,index.remaining+value.remaining+publicMedia.remaining))
            Text(nativeCacheText(language,4)+": "+(index.removed+value.removed+publicMedia.removed),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            if(index.skipped||value.skipped||publicMedia.skipped)Text(nativeCacheText(language,12))
            if(value.failed||publicMedia.failed)Text(nativeCacheText(language,6))
        } }
    }
    Text(nativeCacheText(language,3))
    androidx.compose.foundation.layout.Row(Modifier.semantics(mergeDescendants=true){}) {
        Text(nativeCacheText(language,10),modifier=Modifier.weight(1f))
        androidx.compose.material3.Switch(checked=automatic,onCheckedChange={automatic=it;NativeTemporaryCache.setAutomatic(context,it)},enabled=!busy,modifier=Modifier.semantics{contentDescription=nativeCacheText(language,10)})
    }
    Text(nativeCacheText(language,11))
    OutlinedButton(onClick={ perform(false) },enabled=!busy) { Text(nativeCacheText(language,7)) }
    Button(onClick={ confirm=true },enabled=!busy) { Text(nativeCacheText(language,2)) }
    if(confirm) AlertDialog(
        onDismissRequest={confirm=false},
        title={Text(nativeCacheText(language,2))},
        text={Text(nativeCacheText(language,3))},
        confirmButton={TextButton(onClick={confirm=false;perform(true)}){Text(nativeCacheText(language,2))}},
        dismissButton={TextButton(onClick={confirm=false}){Text(NativeMusicText.get(language,"cancel"))}}
    )
}
