package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

/** External search is deliberately a navigation action, never an automatic network lookup. */
@Composable
internal fun NativeCinemaExternalSearchScreen(language: String, query: String, searchLanguage: String,
    kind: String, arteChecked: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    fun t(key: String) = NativeCinemaText.get(language,key)
    val platforms = NativeCinemaDirectory.externalSearchable(searchLanguage,kind,arteChecked)
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = platforms.firstOrNull { it.id == selectedId }
    var status by remember { mutableStateOf("") }
    fun back() {
        status = ""
        if (selectedId != null) selectedId = null else onBack()
    }
    fun open(url: String) {
        try {
            val uri = Uri.parse(url)
            require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null)
            context.startActivity(Intent(Intent.ACTION_VIEW,uri))
        } catch (_: Exception) { status = NativeMusicText.get(language,"error") }
    }
    BackHandler { back() }
    Scaffold { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                TextButton(onClick={back()}) { Text(NativeUiText.get(language,"back")) }
                Text(selected?.name ?: t("externalSearch"),style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
                Text(t("titleQuery")+": "+query)
                Text(t("externalSearchInfo"))
                if(status.isNotBlank()) Text(status,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            }
            if (selected != null) {
                item {
                    if (selected.account) Text(t("account"))
                    if (selected.territory) Text(t("territory"))
                    NativeCinemaSearchRules.providerUrl(selected,query)?.let { url ->
                        NativeHomeDestinationRow(t("externalTitleSearch")) { open(url) }
                    }
                    val adpProvider = mapOf("tubi" to "Tubi","pluto" to "Pluto","plex-ad" to "Plex")[selected.id]
                    if (adpProvider != null) NativeCinemaSearchRules.adpUrl(query,adpProvider)?.let { url ->
                        NativeHomeDestinationRow("Audio Description Project") { open(url) }
                    }
                    if (selected.id == "ard") NativeHomeDestinationRow(t("externalTitleSearch")+": ARD") { open("https://www.ardmediathek.de/suche") }
                    selected.url?.let { url ->
                        NativeHomeDestinationRow(t("open")) { open(url) }
                    }
                }
            } else {
                NativeCinemaSearchRules.combinedUrl(platforms,query)?.let { url -> item {
                    NativeHomeDestinationRow(t("externalAll")) { open(url) }
                } }
                if (platforms.isEmpty()) item { Text(t("externalEmpty")) }
                items(platforms,key={it.id}) { source ->
                    NativeHomeDestinationRow(source.name) { selectedId=source.id }
                    NativeHomeMenuDivider()
                }
                val all = searchLanguage == "allLanguages"
                if (all || searchLanguage in setOf("english","french","german","italian")) item {
                    Text(t("specialized"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                    if (all || searchLanguage == "english") NativeCinemaSearchRules.adpUrl(query)?.let { url ->
                        NativeHomeDestinationRow("Audio Description Project") { open(url) }
                    }
                    if (all || searchLanguage == "french") {
                        NativeCinemaSearchRules.frenchUrl(query,false)?.let { url ->
                            NativeHomeDestinationRow("Portail de l’audiodescription") { open(url) }
                        }
                        NativeCinemaSearchRules.frenchUrl(query,true)?.let { url ->
                            NativeHomeDestinationRow(t("freeFilms")) { open(url) }
                        }
                    }
                    if (all || searchLanguage == "german") NativeHomeDestinationRow("hörfilm.info") { open("https://hoerfilm.info/mediatheken.html") }
                    if (all || searchLanguage == "italian") NativeHomeDestinationRow("CiecandoScherzando") { open("https://ciecandoscherzando.it/audiodescrizioni/") }
                }
            }
        }
    }
}
