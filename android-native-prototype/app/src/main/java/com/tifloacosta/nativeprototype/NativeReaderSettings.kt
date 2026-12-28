package com.tifloacosta.nativeprototype

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode

internal val LocalNativeAdjustableMenus = androidx.compose.runtime.compositionLocalOf { false }

internal fun nativePauseBookmarkText(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Crear marca automática al pausar","Create automatic pause bookmark","Créer un signet automatique en pause","Automatisches Pausenlesezeichen erstellen","Crea segnalibro automatico in pausa","Criar marcador automático ao pausar"),
        listOf("La posición de lectura se guarda siempre, aunque desactives la marca.","Reading position is always saved, even when the bookmark is disabled.","La position de lecture reste enregistrée même sans signet.","Die Leseposition wird auch ohne Lesezeichen gespeichert.","La posizione di lettura viene sempre salvata, anche senza segnalibro.","A posição de leitura é sempre guardada, mesmo sem marcador."),
        listOf("Pausa","Pause","Pause","Pause","Pausa","Pausa")
    )[key][index]
}

private val SPEEDS = listOf(.75f, .9f, 1f, 1.25f, 1.5f)

@Composable
fun ReaderAdjustableChoice(
    label: String,
    choices: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit
) {
    ReaderCompactChoice(label, choices, selected, onSelected = onSelected)
}

/** Opens a list of named choices and applies one only when it is selected. */
@Composable
fun ReaderCompactChoice(
    label: String,
    choices: List<String>,
    selected: Int,
    english: Boolean = false,
    onSelected: (Int) -> Unit
) {
    ReaderCompactChoice(label, choices, selected, english, enabled = true, onSelected = onSelected)
}

@Composable
fun ReaderCompactChoice(
    label: String,
    choices: List<String>,
    selected: Int,
    english: Boolean = false,
    enabled: Boolean,
    onSelected: (Int) -> Unit
) {
    if (choices.isEmpty()) return
    val current = selected.coerceIn(0, choices.lastIndex)
    val adjustable = LocalNativeAdjustableMenus.current
    if (adjustable) {
        val uiLanguage = LocalNativeUiLanguage.current
        fun adjust(direction:Int):Boolean {
            if (!enabled) return false
            val target=(current+direction).coerceIn(0,choices.lastIndex)
            if(target==current)return false
            onSelected(target)
            return true
        }
        Column(Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription=label
            stateDescription=choices[current]
            if (!enabled) disabled()
            if(enabled && choices.size>1) {
                progressBarRangeInfo=ProgressBarRangeInfo(current.toFloat(),0f..choices.lastIndex.toFloat(),(choices.size-2).coerceAtLeast(0))
                setProgress { requested -> when {
                    requested>current -> adjust(1)
                    requested<current -> adjust(-1)
                    else -> false
                } }
                customActions=listOf(
                    CustomAccessibilityAction(nativeMenuStyleText(uiLanguage,3)){adjust(-1)},
                    CustomAccessibilityAction(nativeMenuStyleText(uiLanguage,4)){adjust(1)}
                )
            }
        }) {
            Text("$label: ${choices[current]}")
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(onClick={adjust(-1)},enabled=enabled && current>0){Text(nativeMenuStyleText(uiLanguage,3))}
                TextButton(onClick={adjust(1)},enabled=enabled && current<choices.lastIndex){Text(nativeMenuStyleText(uiLanguage,4))}
            }
        }
        return
    }
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(enabled) { if (!enabled) expanded = false }
    val paged = choices.size > 12
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            enabled = enabled,
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("$label: ${choices[current]}", modifier = Modifier.weight(1f))
            Text("▾", modifier = Modifier.clearAndSetSemantics { })
        }
        if (!paged) DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            choices.forEachIndexed { index, choice ->
                DropdownMenuItem(
                    text = { Text(choice) },
                    modifier = Modifier.semantics { this.selected = index == current },
                    onClick = {
                        expanded = false
                        if (enabled && index != current) onSelected(index)
                    }
                )
            }
        }
    }
    if (paged && expanded && enabled) {
        ReaderPagedChoiceDialog(label, choices, current, onDismiss={expanded=false}) { index ->
            expanded=false
            if (enabled && index in choices.indices && index != current) onSelected(index)
        }
    }
}

@Composable
private fun ReaderPagedChoiceDialog(label:String,choices:List<String>,selected:Int,onDismiss:()->Unit,onSelected:(Int)->Unit) {
    val language=LocalNativeUiLanguage.current
    val column=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    val previous=listOf("Página anterior","Previous page","Page précédente","Vorherige Seite","Pagina precedente","Página anterior")[column]
    val next=listOf("Página siguiente","Next page","Page suivante","Nächste Seite","Pagina successiva","Página seguinte")[column]
    val close=listOf("Cerrar","Close","Fermer","Schließen","Chiudi","Fechar")[column]
    val count=((choices.size+11)/12).coerceAtLeast(1)
    var page by remember { mutableIntStateOf(selected/12) }
    val current=page.coerceIn(0,count-1)
    val first=(current*12).coerceAtMost(choices.size)
    val last=(first+12).coerceAtMost(choices.size)
    val format=listOf("Página %d de %d","Page %d of %d","Page %d sur %d","Seite %d von %d","Pagina %d di %d","Página %d de %d")[column]
    val scroll=rememberScrollState()
    androidx.compose.runtime.LaunchedEffect(current){scroll.scrollTo(0)}
    androidx.compose.ui.window.Dialog(onDismissRequest=onDismiss) {
        androidx.compose.material3.Surface(shape=MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(label,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics{heading()})
                Text(String.format(format,current+1,count),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton(onClick={page=current-1},enabled=current>0){Text(previous)}
                    TextButton(onClick={page=current+1},enabled=current+1<count){Text(next)}
                }
                Column(Modifier.heightIn(max=300.dp).verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    for(index in first until last){
                        TextButton(onClick={onSelected(index)},modifier=Modifier.fillMaxWidth().semantics{this.selected=index==selected}) {
                            Text(choices[index])
                        }
                    }
                }
                TextButton(onClick=onDismiss,modifier=Modifier.fillMaxWidth()){Text(close)}
            }
        }
    }
}

/**
 * Reading position is intentionally stepped, not a percentage jump.
 * TalkBack often sends large setProgress increments for long documents:
 * each flick must move just one reading unit. Sighted users can tap to
 * move forward, and use the position slider in More actions for long jumps.
 */
@Composable
fun ReaderCompactPosition(
    label: String,
    current: Int,
    count: Int,
    english: Boolean = false,
    onSelected: (Int) -> Unit
) {
    val uiLanguage = LocalNativeUiLanguage.current
    val last = (count - 1).coerceAtLeast(0)
    val index = current.coerceIn(0, last)
    TextButton(
        enabled = count > 0,
        onClick = { if (index < last) onSelected(index + 1) },
        // One focusable reading-position control, never a separate
        // unlabeled progress bar plus repeated explanatory text.
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = label
            stateDescription = "${index + 1} ${NativeReaderAccessibilityStrings.get(uiLanguage, "of")} ${count.coerceAtLeast(1)}"
            onClick(label = NativeReaderAccessibilityStrings.get(uiLanguage, "nextUnit")) {
                if (index < last) onSelected(index + 1)
                true
            }
            if (count > 1) {
                customActions = listOf(
                    CustomAccessibilityAction(
                        NativeReaderAccessibilityStrings.get(uiLanguage, "previous")
                    ) {
                        if (index > 0) onSelected(index - 1)
                        true
                    },
                    CustomAccessibilityAction(
                        NativeReaderAccessibilityStrings.get(uiLanguage, "next")
                    ) {
                        if (index < last) onSelected(index + 1)
                        true
                    }
                )
            }
            if (count > 1) {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    index.toFloat(), 0f..last.toFloat()
                )
                setProgress { requested ->
                    val next = NativeReaderGestureSteps.next(index, requested, last)
                    if (next != index) onSelected(next)
                    next != index
                }
            }
        }
    ) { Text("${label}: ${index + 1} / ${count.coerceAtLeast(1)}") }
}

/**
 * Single TalkBack stop for non-linear positions (word / percentage).
 * The requested absolute accessibility progress is interpreted as a direction:
 * each flick triggers exactly one user-defined navigation step.
 */
@Composable
fun ReaderCompactOffsetPosition(
    label: String,
    valueLabel: String,
    current: Int,
    maximum: Int,
    english: Boolean = false,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    val uiLanguage = LocalNativeUiLanguage.current
    TextButton(
        enabled = maximum > 0,
        onClick = onNext,
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = label
            stateDescription = valueLabel
            onClick(label = NativeReaderAccessibilityStrings.get(uiLanguage, "nextPosition")) {
                onNext()
                true
            }
            customActions = listOf(
                CustomAccessibilityAction(NativeReaderAccessibilityStrings.get(uiLanguage, "previousPosition")) {
                    onPrevious()
                    true
                },
                CustomAccessibilityAction(NativeReaderAccessibilityStrings.get(uiLanguage, "nextPosition")) {
                    onNext()
                    true
                }
            )
            progressBarRangeInfo = ProgressBarRangeInfo(
                current.coerceIn(0, maximum).toFloat(), 0f..maximum.coerceAtLeast(1).toFloat()
            )
            setProgress { requested ->
                when {
                    requested > current.toFloat() -> { onNext(); true }
                    requested < current.toFloat() -> { onPrevious(); true }
                    else -> false
                }
            }
        }
    ) { Text("$label: $valueLabel") }
}

internal fun nativeReaderExtraText(language: String, key: Int): String {
    val i = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Acciones del documento","Document actions","Actions du document","Dokumentaktionen","Azioni del documento","Ações do documento"),
        listOf("Seleccionar todos los visibles","Select all visible","Sélectionner tous les éléments visibles","Alle sichtbaren auswählen","Seleziona tutti i visibili","Selecionar todos os visíveis"),
        listOf("Deseleccionar todos","Deselect all","Tout désélectionner","Alle abwählen","Deseleziona tutto","Desselecionar todos"),
        listOf("Creación rápida de marcas","Quick bookmarks","Signets rapides","Schnelle Lesezeichen","Segnalibri rapidi","Marcadores rápidos"),
        listOf("En la pantalla de lectura, el título ofrece la acción Añadir marca. Utiliza el menú de acciones o selecciónala con el gesto ajustable y activa el título. También está disponible en Más acciones. La posición se guarda aunque no crees una marca.","On the reading screen, the title offers Add bookmark. Use the actions menu or select it with the adjustable gesture and activate the title. It is also available in More actions. Your position is saved even without a bookmark.","Sur l’écran de lecture, le titre propose Ajouter un signet. Utilisez le menu d’actions ou le geste de réglage, puis activez le titre. L’action figure aussi dans Autres actions. La position reste enregistrée sans signet.","Im Lesebildschirm bietet der Titel Lesezeichen hinzufügen. Nutze das Aktionsmenü oder die Einstellgeste und aktiviere den Titel. Die Aktion steht auch unter Weitere Aktionen. Die Position wird auch ohne Lesezeichen gespeichert.","Nella schermata di lettura, il titolo offre Aggiungi segnalibro. Usa il menu delle azioni oppure il gesto regolabile e attiva il titolo. È disponibile anche in Altre azioni. La posizione viene salvata anche senza segnalibro.","No ecrã de leitura, o título oferece Adicionar marcador. Usa o menu de ações ou o gesto ajustável e ativa o título. Também está disponível em Mais ações. A posição é guardada mesmo sem marcador."),
        listOf("OCR y reconocimiento","OCR and recognition","OCR et reconnaissance","OCR und Erkennung","OCR e riconoscimento","OCR e reconhecimento"),
        listOf("Importa un PDF o imagen para reconocer su texto. Desde las acciones del documento puedes iniciar o continuar el reconocimiento por páginas o de imágenes incrustadas cuando el formato lo permita. El original se conserva. El reconocimiento local puede no capturar texto manuscrito o diseños complejos.","Import a PDF or image to recognize text. From document actions, start or continue page or embedded-image recognition when supported. The original is retained. Local recognition may miss handwriting or complex layouts.","Importez un PDF ou une image pour reconnaître le texte. Les actions du document permettent de lancer ou reprendre la reconnaissance par page ou des images intégrées si le format le permet. L’original est conservé. La reconnaissance locale peut manquer l’écriture manuscrite ou des mises en page complexes.","Importiere eine PDF-Datei oder ein Bild zur Texterkennung. In den Dokumentaktionen lässt sich die seitenweise Erkennung oder die Erkennung eingebetteter Bilder starten oder fortsetzen, sofern unterstützt. Das Original bleibt erhalten. Handschrift und komplexe Layouts können unerkannt bleiben.","Importa un PDF o un’immagine per riconoscere il testo. Dalle azioni del documento puoi avviare o continuare il riconoscimento per pagina o delle immagini incorporate se supportato. L’originale viene conservato. Il riconoscimento locale può non rilevare la scrittura a mano o layout complessi.","Importa um PDF ou imagem para reconhecer texto. Nas ações do documento inicia ou continua o reconhecimento por página ou de imagens incorporadas quando suportado. O original é mantido. O reconhecimento local pode não reconhecer escrita manual ou esquemas complexos."),
        listOf("Las páginas y los encabezados solo aparecen en obras que contienen referencias reconocidas. Si la unidad elegida no está disponible, se usa Párrafo sin cambiar el ajuste guardado.","Pages and headings appear only in works with recognized references. If the chosen unit is unavailable, Paragraph is used without changing the saved setting.","Les pages et titres ne sont proposés que si des références sont reconnues. Si l’unité choisie est indisponible, le paragraphe est utilisé sans modifier le réglage.","Seiten und Überschriften erscheinen nur bei erkannten Referenzen. Ist die gewählte Einheit nicht verfügbar, wird Absatz genutzt, ohne die Einstellung zu ändern.","Pagine e intestazioni compaiono solo se sono riconosciuti riferimenti. Se l’unità non è disponibile, si usa Paragrafo senza modificare l’impostazione.","As páginas e os cabeçalhos só aparecem quando existem referências reconhecidas. Se a unidade não estiver disponível, usa-se Parágrafo sem alterar a definição."),
        listOf("Antes de la primera referencia","Before the first reference","Avant la première référence","Vor der ersten Referenz","Prima del primo riferimento","Antes da primeira referência")
    )[key][i]
}

@Composable
internal fun NativeReaderActionMenu(title: String, actions: List<String>, language: String,
    onDismiss: () -> Unit, onAction: (Int) -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                actions.forEachIndexed { index, label ->
                    TextButton(onClick = { onDismiss(); onAction(index) }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(NativeReaderBookDialogStrings.get(language, "cancel")) } }
    )
}

/** Menu-style books still open directly; all other operations share the long-press menu and TalkBack actions. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NativeReaderBookMenuRow(title: String, visibleLabel: String, accessibleLabel: String,
    actions: List<String>, language: String, onAction: (Int) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val menuLabel = nativeReaderExtraText(language, 0)
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .combinedClickable(role = Role.Button, onClickLabel = actions.first(),
            onClick = { onAction(0) }, onLongClickLabel = menuLabel, onLongClick = { menu = true })
        .clearAndSetSemantics {
            role = Role.Button
            contentDescription = accessibleLabel
            onClick(label = actions.first()) { onAction(0); true }
            onLongClick(label = menuLabel) { menu = true; true }
            customActions = actions.mapIndexed { index, label -> CustomAccessibilityAction(label) { onAction(index); true } }
        }.padding(vertical = 10.dp)) { Text(visibleLabel) }
    if (menu) NativeReaderActionMenu(title, actions, language, { menu = false }, onAction)
}

@Composable
internal fun NativeReaderMenuTitle(title: String, actions: List<String>, language: String,
    modifier: Modifier = Modifier, onAction: (Int) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    TextButton(onClick = { menu = true }, modifier = modifier.fillMaxWidth().clearAndSetSemantics {
        heading()
        role = Role.Button
        contentDescription = title
        onClick(label = nativeReaderExtraText(language, 0)) { menu = true; true }
        customActions = actions.mapIndexed { index, label -> CustomAccessibilityAction(label) { onAction(index); true } }
    }) { Text(title, style = MaterialTheme.typography.headlineSmall) }
    if (menu) NativeReaderActionMenu(title, actions, language, { menu = false }, onAction)
}

/** Shared native defaults; book-specific overrides are edited inside each open book. */
@Composable
fun NativeReaderGeneralSettings(
    english: Boolean,
    onDataRestored: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uiLanguage = LocalNativeUiLanguage.current
    val prefs = remember {
        context.getSharedPreferences("native-reader-preferences", 0)
    }
    var nested by remember { mutableStateOf("") }
    var voiceRefresh by remember { mutableIntStateOf(0) }
    val speaker = remember(voiceRefresh) { NativeReaderSpeaker(context.applicationContext) }
    DisposableEffect(speaker) { onDispose { speaker.close() } }
    var selectedGroup by remember { mutableIntStateOf(-1) }
    val rootSettingsScroll = rememberScrollState()
    val detailSettingsScroll = remember(selectedGroup) { androidx.compose.foundation.ScrollState(0) }
    var speed by remember { mutableIntStateOf(
        SPEEDS.indices.minByOrNull { kotlin.math.abs(SPEEDS[it] - prefs.getFloat("rate", 1f)) } ?: 2
    ) }
    val pitchValues = listOf(.7f, .85f, 1f, 1.15f, 1.3f)
    var pitchIndex by remember {
        mutableIntStateOf(pitchValues.indices.minByOrNull {
            kotlin.math.abs(pitchValues[it] - prefs.getFloat("pitch", 1f))
        } ?: 2)
    }
    val pauseCommaValues = listOf(0, 100, 200, 350, 500, 750)
    var commaIndex by remember {
        mutableIntStateOf(pauseCommaValues.indices.minByOrNull {
            kotlin.math.abs(pauseCommaValues[it] - prefs.getInt("pause.comma", 200))
        } ?: 2)
    }
    val pausePeriodValues = listOf(0, 200, 400, 600, 900, 1200)
    var periodIndex by remember {
        mutableIntStateOf(pausePeriodValues.indices.minByOrNull {
            kotlin.math.abs(pausePeriodValues[it] - prefs.getInt("pause.period", 400))
        } ?: 2)
    }
    var presentationMode by remember {
        mutableStateOf(NativeReaderPresentation.fromStored(
            prefs.getInt(NativeReaderPresentation.PREFERENCE, 0)))
    }
    var brailleFocus by remember {
        mutableStateOf(prefs.getBoolean(NativeReaderPresentation.BRAILLE_FOCUS, true))
    }
    var brailleUnit by remember {
        mutableIntStateOf(prefs.getInt(NativeReaderPresentation.BRAILLE_UNIT,
            prefs.getInt("unit", 1)).coerceIn(0, 9))
    }
    val brailleUnits = NativeReaderPlaybackStrings.modes(uiLanguage, hasChapters = true, hasPages = true, hasHeadings = true)
    val generalUnits = NativeReaderPlaybackStrings.modes(uiLanguage, hasChapters = true, hasPages = true, hasHeadings = true)
    var unit by remember { mutableIntStateOf(prefs.getInt("unit", 1).coerceIn(0, 9)) }
    var font by remember { mutableIntStateOf(prefs.getInt("font", 3).coerceIn(0, 13)) }
    var spacing by remember { mutableIntStateOf(prefs.getInt("spacing", 0).coerceIn(0, 2)) }
    var bold by remember { mutableIntStateOf(prefs.getInt("bold", 0).coerceIn(0, 1)) }
    var voice by remember { mutableStateOf(prefs.getString("voice", "").orEmpty()) }
    var pauseBookmark by remember { mutableStateOf(prefs.getBoolean("pause.bookmark",false)) }
    var voiceFilter by remember { mutableIntStateOf(0) }
    val groups = NativeReaderSettingsStrings.options(uiLanguage, "groups")
    BackHandler(enabled = nested.isNotEmpty() || selectedGroup >= 0) {
        if (nested.isNotEmpty()) nested = "" else selectedGroup = -1
    }

    if (nested == "backup") {
        NativeReaderBackupScreen(english, onRestored = {
            presentationMode = NativeReaderPresentation.fromStored(prefs.getInt(NativeReaderPresentation.PREFERENCE, 0))
            brailleFocus = prefs.getBoolean(NativeReaderPresentation.BRAILLE_FOCUS, true)
            brailleUnit = prefs.getInt(NativeReaderPresentation.BRAILLE_UNIT, prefs.getInt("unit", 1)).coerceIn(0, 9)
            unit = prefs.getInt("unit",1).coerceIn(0,9)
            pauseBookmark = prefs.getBoolean("pause.bookmark",false)
            onDataRestored()
        }, onBack = { nested = "" })
        return
    }
    if (nested == "neural") {
        ReaderNeuralCatalogScreen(onBack = { nested = "" }, onBeforePreview = { speaker.stop() })
        return
    }
    if (nested == "external") {
        NativeExternalVoiceProvidersScreen(english, onBack = { nested = "" })
        return
    }
    if (nested == "keys") {
        NativeReaderExternalVoiceKeysScreen(english, onBack = { nested = "" })
        return
    }
    if (nested == "pronunciation") {
        NativePronunciationSettings(english, onBack = { nested = "" })
        return
    }
    if (nested == "voiceProfile") {
        val concreteVoice = speaker.profileVoiceName(voice)
        if (concreteVoice != null) NativeReaderVoiceProfileSettings(speaker, concreteVoice, prefs, uiLanguage) {
            nested = ""
        } else {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                TextButton(onClick = { nested = "" }) { Text(NativeReaderSettingsStrings.get(uiLanguage, "backSettings")) }
            }
        }
        return
    }
    if (nested == "feedback") {
        NativeReaderFeedbackSettings(uiLanguage, prefs, onBack = { nested = "" })
        return
    }
    if (nested == "quickMarks" || nested == "ocrGuide") {
        val quick = nested == "quickMarks"
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { nested = "" }) { Text(NativeReaderSettingsStrings.get(uiLanguage, "backSettings")) }
            Text(nativeReaderExtraText(uiLanguage, if (quick) 3 else 5),
                style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(nativeReaderExtraText(uiLanguage, if (quick) 4 else 6))
        }
        return
    }
    if (nested == "licenses") {
        val notices = remember {
            runCatching {
                context.assets.open("THIRD_PARTY_NOTICES.txt").bufferedReader().use { it.readText() }
            }.getOrDefault("Avisos de licencias: https://github.com/TifloAcosta/tifloacosta-app")
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClick = { nested = "" }) {
                Text(NativeReaderSettingsStrings.get(uiLanguage, "backSettings"))
            }
            Text(NativeReaderSettingsStrings.get(uiLanguage, "licenses"),
                style = MaterialTheme.typography.headlineSmall)
            Text(notices)
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(if (selectedGroup < 0) rootSettingsScroll else detailSettingsScroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(onClick = { if (selectedGroup >= 0) selectedGroup = -1 else onBack() }) {
            Text(NativeReaderSettingsStrings.get(uiLanguage,
                if (selectedGroup >= 0) "backSettings" else "backReader"))
        }
        // The reading-mode row names its own screen, as on iOS.
        if (selectedGroup != 1) Text(
            when {
                selectedGroup < 0 -> NativeReaderSettingsStrings.get(uiLanguage, "title")
                selectedGroup == 6 -> NativeReaderSettingsStrings.get(uiLanguage, "externalEngines")
                else -> groups[selectedGroup]
            },
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        if (selectedGroup < 0) {
            NativeHomeDestinationRow(groups[1]) { selectedGroup = 1 }
            NativeHomeMenuDivider()
            if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                NativeHomeDestinationRow(ReaderNeuralCopy.text(0, uiLanguage)) { nested = "neural" }
                NativeHomeMenuDivider()
            }
            NativeHomeDestinationRow(NativeReaderSettingsStrings.get(uiLanguage, "externalEngines")) {
                selectedGroup = 6
            }
            NativeHomeMenuDivider()
            NativeHomeDestinationRow(nativeReaderExtraText(uiLanguage, 3)) { nested = "quickMarks" }
            NativeHomeMenuDivider()
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
                .toggleable(value = pauseBookmark, role = Role.Switch, onValueChange = {
                    pauseBookmark=it; prefs.edit().putBoolean("pause.bookmark",it).apply()
                }),horizontalArrangement=Arrangement.SpaceBetween){
                Text(nativePauseBookmarkText(uiLanguage,0),modifier=Modifier.weight(1f))
                androidx.compose.material3.Switch(checked=pauseBookmark,onCheckedChange=null)
            }
            Text(nativePauseBookmarkText(uiLanguage,1))
            NativeHomeMenuDivider()
            NativeHomeDestinationRow(nativeReaderFeedbackText(uiLanguage, 0)) { nested = "feedback" }
            NativeHomeMenuDivider()
            NativeHomeDestinationRow(nativeReaderExtraText(uiLanguage, 5)) { nested = "ocrGuide" }
            for (index in listOf(3, 4, 5)) {
                NativeHomeMenuDivider()
                NativeHomeDestinationRow(groups[index]) { selectedGroup = index }
            }
            NativeHomeMenuDivider()
            NativeHomeDestinationRow(NativeReaderSettingsStrings.get(uiLanguage, "licenses")) { nested = "licenses" }
        } else {
            if (selectedGroup == 1) {
                ReaderAdjustableChoice(groups[1],
                    NativeReaderSettingsStrings.options(uiLanguage, "presentationModes"),
                    presentationMode.id) { chosen ->
                    presentationMode = NativeReaderPresentation.fromStored(chosen)
                    prefs.edit().putInt(NativeReaderPresentation.PREFERENCE, presentationMode.id).apply()
                    if (presentationMode != NativeReaderPresentation.VOICE) speaker.stop()
                }
            }
            val contentGroup = if (selectedGroup == 1) when (presentationMode) {
                NativeReaderPresentation.VOICE -> 0
                NativeReaderPresentation.VISUAL -> 2
                NativeReaderPresentation.BRAILLE -> 7
            } else selectedGroup
            when (contentGroup) {
                0 -> {
                    ReaderAdjustableChoice(
                        NativeReaderSettingsStrings.get(uiLanguage, "speechSpeed"),
                        listOf("0,75", "0,9", "Normal", "1,25", "1,5"), speed
                    ) {
                        speed = it
                        prefs.edit().putFloat("rate", SPEEDS[it]).apply()
                    }
                    ReaderAdjustableChoice(
                        NativeReaderSettingsStrings.get(uiLanguage, "systemPitch"),
                        listOf("0,7", "0,85", "Normal", "1,15", "1,3"),
                        pitchIndex
                    ) {
                        pitchIndex = it
                        prefs.edit().putFloat("pitch", pitchValues[it]).apply()
                    }
                    ReaderAdjustableChoice(
                        NativeReaderSettingsStrings.get(uiLanguage, "pauseComma"),
                        pauseCommaValues.map { it.toString() + " ms" }, commaIndex
                    ) {
                        commaIndex = it
                        prefs.edit().putInt("pause.comma", pauseCommaValues[it]).apply()
                    }
                    ReaderAdjustableChoice(
                        NativeReaderSettingsStrings.get(uiLanguage, "pausePeriod"),
                        pausePeriodValues.map { it.toString() + " ms" }, periodIndex
                    ) {
                        periodIndex = it
                        prefs.edit().putInt("pause.period", pausePeriodValues[it]).apply()
                    }
                    Text(NativeReaderSettingsStrings.get(uiLanguage, "pauseHelp"))
                    ReaderAdjustableChoice(
                        NativeReaderSettingsStrings.get(uiLanguage, "voices"),
                        NativeReaderSettingsStrings.options(uiLanguage, "voiceFilters"), voiceFilter
                    ) { voiceFilter = it }
                    NativeReaderVoicePicker(
                        english = english,
                        speaker = speaker,
                        selectedVoice = voice,
                        speed = SPEEDS[speed],
                        filter = voiceFilter,
                        onVoiceSelected = { chosen ->
                            voice = chosen
                            prefs.edit().putString("voice", chosen).apply()
                        }
                    )
                    if (speaker.profileVoiceName(voice) != null &&
                        NativeReaderVoiceProfiles.key(speaker.engineId(), speaker.profileVoiceName(voice).orEmpty()) != null) {
                        NativeHomeDestinationRow(readerVoiceProfileText(uiLanguage, 0)) { nested = "voiceProfile" }
                    }
                    ReaderNeuralVoiceSelectionControls(null){
                        val active=NativeReaderPlaybackService.snapshot.value
                        if(active.kind=="text"&&active.bookId.isNotBlank()){
                            NativeReaderPlaybackService.send(context,NativeReaderPlaybackService.ACTION_PAUSE,active.bookId)
                            NativeReaderPlaybackService.send(context,NativeReaderPlaybackService.ACTION_VOICE,active.bookId)
                        }
                    }
                    Button(onClick = { nested = "pronunciation" }) {
                        Text(NativeReaderSettingsStrings.get(uiLanguage, "pronunciation"))
                    }
                    Button(onClick = { voiceRefresh++ }) {
                        Text(NativeReaderSettingsStrings.get(uiLanguage, "refreshVoices"))
                    }
                    Button(onClick = {
                        val intent = Intent("com.android.settings.TTS_SETTINGS")
                        if (intent.resolveActivity(context.packageManager) != null) {
                            context.startActivity(intent)
                        } else context.startActivity(Intent(Settings.ACTION_SETTINGS))
                    }) { Text(NativeReaderSettingsStrings.get(uiLanguage, "androidVoices")) }
                }
                2 -> {
                    ReaderAdjustableChoice(NativeReaderSettingsStrings.get(uiLanguage, "textSize"),
                        (14..40 step 2).map { "$it" }, font
                    ) { font = it; prefs.edit().putInt("font", it).apply() }
                    ReaderAdjustableChoice(NativeReaderSettingsStrings.get(uiLanguage, "spacing"),
                        NativeReaderSettingsStrings.options(uiLanguage, "spacingOptions"), spacing
                    ) { spacing = it; prefs.edit().putInt("spacing", it).apply() }
                    ReaderAdjustableChoice(NativeReaderSettingsStrings.get(uiLanguage, "bold"),
                        NativeReaderSettingsStrings.options(uiLanguage, "onOff"), bold
                    ) { bold = it; prefs.edit().putInt("bold", it).apply() }
                }
                3 -> {
                    ReaderAdjustableChoice(
                        NativeReaderSettingsStrings.get(uiLanguage, "movement"),
                        generalUnits.map { it.second }, generalUnits.indexOfFirst { it.first == unit }.coerceAtLeast(0)
                    ) { choice ->
                        unit = generalUnits[choice].first
                        prefs.edit().putInt("unit", unit).apply()
                    }
                    Text(nativeReaderExtraText(uiLanguage, 7))
                }
                4 -> Text(NativeReaderSettingsStrings.get(uiLanguage, "formats"))
                5 -> {
                    Button(onClick = { nested = "backup" },
                        modifier = Modifier.fillMaxWidth()) {
                        Text(NativeReaderSettingsStrings.get(uiLanguage, "backupOpen"))
                    }
                }
                6 -> {
                    NativeHomeDestinationRow(NativeReaderSettingsStrings.get(uiLanguage, "externalEngines")) { nested = "keys" }
                    NativeHomeMenuDivider()
                    NativeHomeDestinationRow(NativeReaderSettingsStrings.get(uiLanguage, "otherVoices")) { nested = "external" }
                }
                7 -> {
                    val focusLabel = NativeReaderSettingsStrings.get(uiLanguage, "brailleInitialFocus")
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth().heightIn(min=48.dp)
                            .toggleable(value = brailleFocus, role = Role.Switch, onValueChange = {
                                brailleFocus = it
                                prefs.edit().putBoolean(NativeReaderPresentation.BRAILLE_FOCUS, it).apply()
                            }), horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(focusLabel, modifier = Modifier.weight(1f))
                        androidx.compose.material3.Switch(checked = brailleFocus, onCheckedChange = null)
                    }
                    ReaderAdjustableChoice(
                        NativeReaderSettingsStrings.get(uiLanguage, "brailleUnit"),
                        brailleUnits.map { it.second },
                        brailleUnits.indexOfFirst { it.first == brailleUnit }.coerceAtLeast(0)
                    ) { chosen ->
                        brailleUnit = brailleUnits[chosen].first
                        prefs.edit().putInt(NativeReaderPresentation.BRAILLE_UNIT, brailleUnit).apply()
                    }
                    Text(NativeReaderSettingsStrings.get(uiLanguage, "brailleHelp"))
                    TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                        Text(NativeReaderSettingsStrings.get(uiLanguage, "brailleAndroidSettings"))
                    }
                }
            }
        }
    }
}


/** Stable keys are shared across text and audio; layout changes never alter reading state. */
internal data class NativeReaderLayoutControl(
    val id:String, val label:String, val content:@Composable ()->Unit
)

internal val nativeReaderLayoutDefaults=listOf("details","daisy","navigation","convert","select","position","skip30","section","speed","sleep","audio","visual")

internal fun nativeReaderLayoutOrder(saved:String):List<String> =
    (saved.split(",")+nativeReaderLayoutDefaults).filter{it in nativeReaderLayoutDefaults}.distinct()

internal fun nativeReaderLayoutHidden(saved:String):Set<String> =
    saved.split(",").filter{it in nativeReaderLayoutDefaults}.toSet()

private fun nativeReaderLayoutText(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Personalizar pantalla del libro","Customize book screen","Personnaliser l’écran du livre","Buchansicht anpassen","Personalizza schermata del libro","Personalizar ecrã do livro"),
        listOf("Mostrar controles ocultos","Show hidden controls","Afficher les commandes masquées","Ausgeblendete Steuerelemente anzeigen","Mostra controlli nascosti","Mostrar controlos ocultos"),
        listOf("Ocultar controles adicionales","Hide additional controls","Masquer les commandes supplémentaires","Zusätzliche Steuerelemente ausblenden","Nascondi controlli aggiuntivi","Ocultar controlos adicionais"),
        listOf("Restablecer controles","Reset controls","Réinitialiser les commandes","Steuerelemente zurücksetzen","Ripristina controlli","Repor controlos"),
        listOf("Subir","Move up","Monter","Nach oben","Sposta su","Mover para cima"),
        listOf("Bajar","Move down","Descendre","Nach unten","Sposta giù","Mover para baixo"),
        listOf("Mostrar","Show","Afficher","Anzeigen","Mostra","Mostrar"),
        listOf("Cerrar","Close","Fermer","Schließen","Chiudi","Fechar")
    )[key][index]
}

@Composable
internal fun NativeReaderCustomizableControls(language:String,controls:List<NativeReaderLayoutControl>) {
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("native-reader-control-layout-v1",0)}
    var storedOrder by remember(prefs){mutableStateOf(prefs.getString("order","").orEmpty())}
    var storedHidden by remember(prefs){mutableStateOf(prefs.getString("hidden","").orEmpty())}
    var showHidden by remember{mutableStateOf(false)}
    var showSettings by remember{mutableStateOf(false)}
    val order=nativeReaderLayoutOrder(storedOrder)
    val hidden=nativeReaderLayoutHidden(storedHidden)
    val available=order.mapNotNull{id->controls.firstOrNull{it.id==id}}
    fun tr(key:Int)=nativeReaderLayoutText(language,key)
    fun saveOrder(value:List<String>){
        storedOrder=value.joinToString(",")
        prefs.edit().putString("order",storedOrder).apply()
    }
    fun saveHidden(value:Set<String>){
        storedHidden=value.sorted().joinToString(",")
        prefs.edit().putString("hidden",storedHidden).apply()
    }
    fun move(id:String,direction:Int){
        val from=available.indexOfFirst{it.id==id}
        val target=available.getOrNull(from+direction)?:return
        if(from<0)return
        val next=order.toMutableList()
        val a=next.indexOf(id);val b=next.indexOf(target.id)
        if(a<0||b<0)return
        next[a]=target.id;next[b]=id
        saveOrder(next)
    }
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        available.filter{it.id !in hidden}.forEach{control->
            androidx.compose.runtime.key(control.id){control.content()}
        }
        if(available.any{it.id in hidden}){
            TextButton(onClick={showHidden=!showHidden}){Text(tr(if(showHidden)2 else 1))}
            if(showHidden)available.filter{it.id in hidden}.forEach{control->
                androidx.compose.runtime.key(control.id){control.content()}
            }
        }
        TextButton(onClick={showSettings=true}){Text(tr(0))}
    }
    if(showSettings){
        androidx.compose.material3.AlertDialog(
            onDismissRequest={showSettings=false},
            title={Text(tr(0))},
            text={
                Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(8.dp)){
                    available.forEachIndexed{index,control->
                        androidx.compose.runtime.key(control.id){
                            androidx.compose.foundation.layout.Row(
                                verticalAlignment=androidx.compose.ui.Alignment.CenterVertically
                            ){
                                androidx.compose.material3.Checkbox(
                                    checked=control.id !in hidden,
                                    onCheckedChange={show->saveHidden(if(show)hidden-control.id else hidden+control.id)},
                                    modifier=Modifier.semantics{contentDescription=tr(6)+": "+control.label}
                                )
                                Text(control.label,modifier=Modifier.clearAndSetSemantics{})
                            }
                            TextButton(onClick={move(control.id,-1)},enabled=index>0){Text(tr(4)+": "+control.label)}
                            TextButton(onClick={move(control.id,1)},enabled=index<available.lastIndex){Text(tr(5)+": "+control.label)}
                        }
                    }
                    TextButton(onClick={saveOrder(emptyList());saveHidden(emptySet())}){Text(tr(3))}
                }
            },
            confirmButton={TextButton(onClick={showSettings=false}){Text(tr(7))}}
        )
    }
}


/** One accessible switch per preference; no separate focusable switch child. */
@Composable
private fun NativeReaderFeedbackSettings(language: String, prefs: android.content.SharedPreferences, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text(NativeReaderSettingsStrings.get(language, "backSettings")) }
        Text(nativeReaderFeedbackText(language, 0), style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        Text(nativeReaderFeedbackText(language, 1), style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() })
        listOf(NativeReaderFeedback.SOUNDS, NativeReaderFeedback.SPOKEN, NativeReaderFeedback.HAPTICS)
            .forEachIndexed { index, key ->
                var enabled by remember(key) { mutableStateOf(prefs.getBoolean(key, true)) }
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(value = enabled, role = Role.Switch, onValueChange = {
                            enabled = it
                            prefs.edit().putBoolean(key, it).apply()
                        }),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(nativeReaderFeedbackText(language, index + 2), modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(checked = enabled, onCheckedChange = null)
                }
            }
    }
}
