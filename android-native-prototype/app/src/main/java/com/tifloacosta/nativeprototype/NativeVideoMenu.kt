package com.tifloacosta.nativeprototype

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal fun nativeVideoMenuText(language: String, key: Int): String {
    val index = listOf("es", "en", "fr", "de", "it", "pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Explorar vídeos", "Explore videos", "Explorer les vidéos", "Videos entdecken", "Esplora video", "Explorar vídeos"),
        listOf("Mis canales", "My channels", "Mes chaînes", "Meine Kanäle", "I miei canali", "Os meus canais"),
        listOf("Mi actividad", "My activity", "Mon activité", "Meine Aktivität", "La mia attività", "A minha atividade"),
        listOf("Buscar en YouTube", "Search YouTube", "Rechercher sur YouTube", "YouTube durchsuchen", "Cerca su YouTube", "Pesquisar no YouTube"),
        listOf("Vídeos del canal TifloAcosta", "TifloAcosta channel videos", "Vidéos de la chaîne TifloAcosta", "Videos des TifloAcosta-Kanals", "Video del canale TifloAcosta", "Vídeos do canal TifloAcosta"),
        listOf("Cuenta de Google", "Google account", "Compte Google", "Google-Konto", "Account Google", "Conta Google"),
        listOf("Historial de la cuenta de YouTube", "YouTube account history", "Historique du compte YouTube", "Verlauf des YouTube-Kontos", "Cronologia dell’account YouTube", "Histórico da conta YouTube")
    )[key][index]
}

@Composable
private fun VideoMenuHeading(label: String) {
    Text(label, style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() })
}

/** A dedicated, scrollable menu. Its rows invoke the existing video features, without
 * running searches, loading private collections or requiring a Google session on entry. */
@Composable
internal fun NativeVideoMenu(language: String, onPage: (String) -> Unit,
    onHistory: () -> Unit, onSaved: () -> Unit, onResume: () -> Unit,
    onUpdates: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        VideoMenuHeading(nativeVideoMenuText(language, 0))
        NativeHomeDestinationRow(nativeVideoMenuText(language, 3)) { onPage("search") }
        NativeHomeMenuDivider()
        NativeHomeDestinationRow(nativeVideoMenuText(language, 4)) { onPage("editorial") }
        VideoMenuHeading(nativeVideoMenuText(language, 1))
        NativeHomeDestinationRow(NativeYouTubeSearchStrings.get(language, "subscriptions")) { onPage("subscriptions") }
        NativeHomeMenuDivider()
        NativeHomeDestinationRow(localChannelCopy(language, 0)) { onPage("localChannels") }
        NativeHomeMenuDivider()
        NativeHomeDestinationRow(localChannelCopy(language, 3)) { onUpdates(true) }
        NativeHomeMenuDivider()
        NativeHomeDestinationRow(channelUpdatesCopy(language, 0)) { onUpdates(false) }
        VideoMenuHeading(nativeVideoMenuText(language, 2))
        NativeHomeDestinationRow(youtubeAccountCollectionCopy(language, 0)) { onPage("accountCollections") }
        NativeHomeMenuDivider()
        NativeHomeDestinationRow(nativeVideoMenuText(language, 6), onHistory)
        NativeHomeMenuDivider()
        NativeHomeDestinationRow(resumeCopy(language, 0), onResume)
        NativeHomeMenuDivider()
        NativeHomeDestinationRow(localVideoCopy(language, 0), onSaved)
        NativeHomeMenuDivider()
        NativeHomeDestinationRow(nativeVideoMenuText(language, 5)) { onPage("account") }
    }
}
