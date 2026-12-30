package com.tifloacosta.nativeprototype

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.net.CookieHandler
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal object ReaderNeuralCopy {
    private val values = mapOf(
        "es" to listOf("Catálogo de voces neuronales", "Catálogo en evaluación. Ninguna voz nueva está habilitada para leer o descargar.", "Idioma y variante", "Todos los idiomas", "Sin muestra autorizada", "Escuchar muestra generada por IA", "Detener muestra", "Volver", "No se pudo cargar el catálogo.", "Ruta no compatible con este sistema", "Compatibilidad pendiente de validar", "Tamaño de referencia", "Paquete completo", "Archivos de diagnóstico", "Modelo y voces; faltan componentes", "Solo modelo principal", "Tamaño pendiente de confirmar", "Preparando muestra", "Reproduciendo muestra", "No se pudo reproducir la muestra", "Voces registradas", "Escuchar muestra local", "Instala esta voz para escuchar una muestra sin conexión", "Motor disponible en este dispositivo"),
        "en" to listOf("Neural voice catalog", "Catalog under evaluation. No new voice is enabled for reading or downloading.", "Language and variant", "All languages", "No approved sample", "Listen to AI-generated sample", "Stop sample", "Back", "Could not load catalog.", "Runtime route not compatible with this system", "Compatibility awaiting validation", "Reference size", "Complete bundle", "Diagnostic assets", "Model and voices; other components excluded", "Main model only", "Size awaiting confirmation", "Preparing sample", "Playing sample", "Could not play sample", "Registered voices", "Listen to local sample", "Install this voice to listen to a sample offline", "Engine available on this device"),
        "pt" to listOf("Catálogo de vozes neurais", "Catálogo em avaliação. Nenhuma voz nova está disponível para leitura ou download.", "Idioma e variante", "Todos os idiomas", "Sem amostra autorizada", "Ouvir amostra gerada por IA", "Parar amostra", "Voltar", "Não foi possível carregar o catálogo.", "Runtime incompatível com este sistema", "Compatibilidade por validar", "Tamanho de referência", "Pacote completo", "Ficheiros de diagnóstico", "Modelo e vozes; faltam componentes", "Apenas modelo principal", "Tamanho por confirmar", "A preparar amostra", "A reproduzir amostra", "Não foi possível reproduzir a amostra", "Vozes registadas", "Ouvir amostra local", "Instala esta voz para ouvir uma amostra sem ligação", "Motor disponível neste dispositivo"),
        "fr" to listOf("Catalogue de voix neuronales", "Catalogue en cours d’évaluation. Aucune nouvelle voix n’est disponible pour la lecture ou le téléchargement.", "Langue et variante", "Toutes les langues", "Aucun extrait autorisé", "Écouter un extrait généré par IA", "Arrêter l’extrait", "Retour", "Impossible de charger le catalogue.", "Moteur incompatible avec ce système", "Compatibilité à valider", "Taille de référence", "Ensemble complet", "Fichiers de diagnostic", "Modèle et voix ; autres composants exclus", "Modèle principal uniquement", "Taille à confirmer", "Préparation de l’extrait", "Lecture de l’extrait", "Impossible de lire l’extrait", "Voix répertoriées", "Écouter un extrait local", "Installer cette voix pour écouter un extrait hors connexion", "Moteur disponible sur cet appareil"),
        "de" to listOf("Katalog neuronaler Stimmen", "Katalog in Prüfung. Keine neue Stimme ist zum Lesen oder Herunterladen verfügbar.", "Sprache und Variante", "Alle Sprachen", "Keine freigegebene Hörprobe", "KI-generierte Hörprobe anhören", "Hörprobe stoppen", "Zurück", "Katalog konnte nicht geladen werden.", "Laufzeit nicht mit diesem System kompatibel", "Kompatibilität noch zu prüfen", "Referenzgröße", "Vollständiges Paket", "Diagnosedateien", "Modell und Stimmen; weitere Komponenten fehlen", "Nur Hauptmodell", "Größe noch zu bestätigen", "Hörprobe wird vorbereitet", "Hörprobe wird abgespielt", "Hörprobe konnte nicht abgespielt werden", "Erfasste Stimmen", "Lokale Hörprobe anhören", "Diese Stimme installieren, um eine Hörprobe offline anzuhören", "Sprachmodul auf diesem Gerät verfügbar"),
        "it" to listOf("Catalogo di voci neurali", "Catalogo in valutazione. Nessuna nuova voce è disponibile per lettura o download.", "Lingua e variante", "Tutte le lingue", "Nessun campione autorizzato", "Ascolta campione generato dall’IA", "Interrompi campione", "Indietro", "Impossibile caricare il catalogo.", "Motore non compatibile con questo sistema", "Compatibilità da convalidare", "Dimensione di riferimento", "Pacchetto completo", "File diagnostici", "Modello e voci; mancano altri componenti", "Solo modello principale", "Dimensione da confermare", "Preparazione del campione", "Riproduzione del campione", "Impossibile riprodurre il campione", "Voci registrate", "Ascolta campione locale", "Installa questa voce per ascoltare un campione offline", "Motore disponibile su questo dispositivo")
    )
    fun text(index: Int, language: String) = (values[language] ?: values.getValue("es"))[index]
}

// Shared short-clip player. The research branch may play only pinned diagnostic
// samples; public 1.8 uses an exact installed voice's locally synthesized sample.
// No document data participates in either path.
private class ReaderNeuralPreviewPlayer(private val context: Context, private val scope: CoroutineScope) {
    var status by mutableStateOf<Int?>(null)
        private set
    var activeVoice by mutableStateOf<String?>(null)
        private set
    private var generation = 0L
    private var job: Job? = null
    private var localCancellation: java.util.concurrent.atomic.AtomicBoolean? = null
    private var player: MediaPlayer? = null
    private var file: File? = null
    private var focus: AudioManager.OnAudioFocusChangeListener? = null
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    @Suppress("DEPRECATION")
    fun stop() {
        generation++
        job?.cancel(); job = null
        localCancellation?.set(true); localCancellation = null
        player?.release(); player = null
        file?.delete(); file = null
        focus?.let { manager.abandonAudioFocus(it) }; focus = null
        activeVoice = null; status = null
    }
    @Suppress("DEPRECATION")
    fun play(catalog: ReaderNeuralCatalog, voice: ReaderNeuralCatalog.Voice, before: () -> Unit) {
        val sample = catalog.approvedPreview(voice) ?: return
        if (catalog.voices.none { it.id == voice.id && it.preview?.sha256 == sample.sha256 }) return
        stop()
        before()
        val current = generation
        activeVoice = voice.id; status = 17
        job = scope.launch {
            try {
                val bytes = withTimeout(20_000) { withContext(Dispatchers.IO) {
                    // Do not leak credentials from an application-wide cookie store.
                    require(CookieHandler.getDefault() == null)
                    val connection = URL(sample.url).openConnection() as HttpsURLConnection
                    connection.instanceFollowRedirects = false
                    connection.useCaches = false
                    connection.connectTimeout = 8000
                    connection.readTimeout = 5000
                    connection.setRequestProperty("Accept-Encoding", "identity")
                    try {
                        require(connection.responseCode == 200)
                        require(connection.url.toExternalForm() == sample.url)
                        require(connection.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) == sample.mimeType)
                        require(connection.contentLengthLong < 0 || connection.contentLengthLong == sample.bytes.toLong())
                        require(connection.contentEncoding.isNullOrBlank() || connection.contentEncoding.equals("identity",ignoreCase = true))
                        val result = ByteArrayOutputStream(sample.bytes)
                        connection.inputStream.use { input ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count == -1) break
                                require(count <= sample.bytes - result.size())
                                result.write(buffer,0,count)
                            }
                        }
                        result.toByteArray().also { require(catalog.verifySample(it,voice)) }
                    } finally { connection.disconnect() }
                }
                }
                ensureActive()
                if (generation != current) return@launch
                playBytes(bytes,sample.durationSeconds,current)
            } catch (e: TimeoutCancellationException) {
                if (generation == current) { stop(); status = 19 }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (generation == current) { stop(); status = 19 }
            }
        }
    }
    @androidx.annotation.RequiresApi(26)
    fun playLocal(voice:ReaderNeuralCatalog.Voice,installer:ReaderNeuralInstallController,before:()->Unit) {
        if(!installer.canPreview(voice.id))return
        stop()
        before()
        val current=generation
        val cancellation=java.util.concurrent.atomic.AtomicBoolean(false)
        localCancellation=cancellation
        activeVoice=voice.id;status=17
        installer.previewLocal(voice.id,cancellation){ clip ->
            if(generation==current&&!cancellation.get()){
                if(clip==null){stop();status=19}
                else try{playBytes(clip.wav,clip.duration,current)}catch(_:Exception){stop();status=19}
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun playBytes(bytes:ByteArray,expectedDuration:Double,current:Long) {
        if(generation!=current)return
        val local = File.createTempFile("reader-preview-", ".audio", context.cacheDir)
        file = local
        local.writeBytes(bytes)
        val p = MediaPlayer()
        player = p
        p.setAudioAttributes(attributes)
        p.setDataSource(local.absolutePath)
        p.setOnErrorListener { _, _, _ ->
            if (generation == current) { stop(); status = 19 }
            true
        }
        p.setOnCompletionListener { if (generation == current) stop() }
        p.setOnPreparedListener {
            if (generation != current) return@setOnPreparedListener
            val duration = p.duration / 1000.0
            if (duration <= 0 || duration > ReaderNeuralCatalog.MAX_PREVIEW_SECONDS ||
                kotlin.math.abs(duration - expectedDuration) > maxOf(0.25, expectedDuration * 0.1)) {
                stop(); status = 19
                return@setOnPreparedListener
            }
            // Legacy focus API also works on the actual app minimum API 24/25.
            val request = AudioManager.OnAudioFocusChangeListener { change ->
                if (generation == current && change != AudioManager.AUDIOFOCUS_GAIN) stop()
            }
            focus = request
            if (manager.requestAudioFocus(request, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                stop(); status = 19
            } else {
                runCatching { p.start() }.onSuccess { status = 18 }.onFailure { stop(); status = 19 }
            }
        }
        p.prepareAsync()
    }

}

@Composable
internal fun ReaderNeuralCatalogScreen(onBack: () -> Unit, onBeforePreview: () -> Unit) {
    val context = LocalContext.current
    val language = LocalNativeUiLanguage.current
    val scope = rememberCoroutineScope()
    val preview = remember { ReaderNeuralPreviewPlayer(context.applicationContext,scope) }
    val installer=remember { if(Build.VERSION.SDK_INT>=26) ReaderNeuralInstallController.get(context) else null }
    val installStates by (installer?.states ?: remember { kotlinx.coroutines.flow.MutableStateFlow<Map<String,ReaderNeuralInstallPresentation.State>>(emptyMap()) }).collectAsState()
    val supertonicTerms by (installer?.supertonicTerms ?: remember { kotlinx.coroutines.flow.MutableStateFlow(ReaderNeuralSupertonicTermsPolicy.State(null,false)) }).collectAsState()
    val selectedInstallVoice by (installer?.selectedVoice ?: remember { kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }).collectAsState()
    val maintenance by (installer?.maintenance ?: remember { kotlinx.coroutines.flow.MutableStateFlow<ReaderNeuralRemovalOwner.Summary?>(null) }).collectAsState()
    val maintenanceBusy by (installer?.maintenanceBusy ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    val maintenanceMessage by (installer?.maintenanceMessage ?: remember { kotlinx.coroutines.flow.MutableStateFlow<Int?>(null) }).collectAsState()
    LaunchedEffect(installer){if(Build.VERSION.SDK_INT>=26)installer?.refresh()}
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle,preview) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) {preview.stop();if(Build.VERSION.SDK_INT>=26)installer?.pauseOnExit()} }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); preview.stop();if(Build.VERSION.SDK_INT>=26)installer?.pauseOnExit() }
    }
    val catalog = remember {
        runCatching {
            val inventory = context.assets.open("reader-neural-voice-catalog.json").use { ReaderNeuralCatalog.decode(it.readBytes()) }
            if (ReaderNeuralNativeAdapters.public18RuntimeBundled()) inventory.forAndroid18() else inventory
        }.getOrNull()
    }
    var selectedEngineId by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf("") }
    val activeEngine = catalog?.engines?.firstOrNull { it.id == selectedEngineId }
    val rootListState = rememberLazyListState()
    val engineListState = key(activeEngine?.id) { rememberLazyListState() }
    fun goBack() {
        preview.stop()
        if (selectedEngineId != null) {
            selectedEngineId = null
            selected = ""
        } else onBack()
    }
    BackHandler { goBack() }
    val locale = Locale.forLanguageTag(language)
    fun tr(index: Int) = ReaderNeuralCopy.text(index,language)
    fun label(tag: String) = Locale.forLanguageTag(tag).getDisplayName(locale).ifBlank { tag }
    val engineVoices = catalog?.voices?.filter { it.engine == activeEngine?.id }.orEmpty()
    val filters = remember(engineVoices, language) {
        val tags = engineVoices.map { it.locale }
        (tags + tags.map { it.substringBefore('-') }).distinct().sortedWith(compareBy { label(it) })
    }
    fun sizeLabel(engine: ReaderNeuralCatalog.Engine): String {
        val bytes = engine.modelBytes ?: return tr(16)
        val formatted = android.text.format.Formatter.formatFileSize(context,bytes)
        val kind = when (engine.modelScope) {
            "bundle" -> 12
            "diagnostic-assets" -> 13
            "model-and-voice-assets-excludes-frontend-runtime" -> 14
            "q8-main-model-only" -> 15
            else -> 16
        }
        return tr(11) + ": " + formatted + ". " + tr(kind)
    }
    val pane = activeEngine?.name ?: tr(0)
    LazyColumn(
        state = if (activeEngine == null) rootListState else engineListState,
        modifier = Modifier.fillMaxSize().padding(16.dp).semantics { paneTitle = pane },
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("header") {
            TextButton(onClick = { goBack() }) { Text(tr(7)) }
            Text(pane,style = MaterialTheme.typography.headlineSmall,modifier = Modifier.semantics { heading() })
            if (activeEngine == null) {
                ReaderNeuralNotices(language)
                if(installer?.hasApprovals()!=true)Text(tr(1))
                if (ReaderNeuralInstallPresentation.supportsInstaller(Build.VERSION.SDK_INT)) {
                    if(installer?.hasApprovals()!=true)ReaderNeuralInstallControls(ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.BLOCKED), language) { _ -> }
                    else maintenance?.let{summary->
                        ReaderNeuralStorageControls(summary,language,selectedInstallVoice==null && !maintenanceBusy,maintenanceMessage){expected->preview.stop();installer?.cleanupUnused(expected)}
                    }
                } else {
                    Text(ReaderNeuralInstallPresentation.legacyMessage(language))
                }
            } else if (catalog != null) {
                if (installer?.hasApprovals() != true) Text(tr(1))
                Text(sizeLabel(activeEngine))
                if(activeEngine.id=="supertonic3" && installer!=null && engineVoices.any{installer.approved(it.id)})
                    ReaderNeuralSupertonicTermsPanel(language,supertonicTerms,installer::acceptSupertonicTerms)
                Text(when {
                    engineVoices.any { installer?.approved(it.id)==true } -> tr(23)
                    catalog.compatibility(activeEngine,Build.VERSION.SDK_INT) is ReaderNeuralCatalog.Compatibility.IncompatibleRoute -> tr(9)
                    else -> tr(10)
                })
            }
        }
        if (catalog == null) item("error") { Text(tr(8)) }
        else if (activeEngine == null) {
            items(catalog.engines.filter { engine -> catalog.voices.any { it.engine == engine.id } }, key = { "engine:" + it.id }) { engine ->
                OutlinedButton(modifier = Modifier.fillMaxWidth(),onClick = {
                    preview.stop()
                    selected = ""
                    selectedEngineId = engine.id
                }) { Text(engine.name) }
            }
        } else {
            val voices = catalog.filtered(selected).filter { it.engine == activeEngine.id }
            item("filter") {
                Column {
                    val tags = listOf("") + filters
                    ReaderCompactChoice(
                        label = tr(2),
                        choices = tags.map { if (it.isEmpty()) tr(3) else label(it) },
                        selected = tags.indexOf(selected).coerceAtLeast(0)
                    ) { index ->
                        tags.getOrNull(index)?.let { tag ->
                            if (tag != selected) {
                                preview.stop()
                                selected = tag
                            }
                        }
                    }
                    Text(tr(20) + ": " + voices.size)
                    preview.status?.let { Text(tr(it),modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                }
            }
            items(voices,key = { it.id }) { voice ->
                val name = voice.providerVoice + ", " + label(voice.locale)
                Column {
                    Text(name)
                    val state=installStates[voice.id]
                    if(Build.VERSION.SDK_INT>=26 && installer!=null && installer.approved(voice.id) && state!=null) {
                        val allowedActions=state.actions.filter{ReaderNeuralSupertonicTermsPolicy.permitsAction(voice.id,it,supertonicTerms)}
                        ReaderNeuralInstallControls(state,language,!maintenanceBusy && (selectedInstallVoice==null || selectedInstallVoice==voice.id),allowedActions=allowedActions) { action->
                            preview.stop();installer.perform(voice.id,action)
                        }
                    }
                    if(Build.VERSION.SDK_INT>=26 && installer!=null && installer.canPreview(voice.id)) {
                        if(state?.phase==ReaderNeuralInstallPresentation.Phase.INSTALLED) {
                            OutlinedButton(modifier=Modifier.fillMaxWidth(),
                                enabled=preview.activeVoice==voice.id || (!maintenanceBusy && selectedInstallVoice==null),
                                onClick={
                                    if(preview.activeVoice==voice.id)preview.stop()
                                    else preview.playLocal(voice,installer,onBeforePreview)
                                }){ Text(tr(if(preview.activeVoice==voice.id)6 else 21) + ": " + name) }
                        } else Text(tr(22))
                    } else if (catalog.approvedPreview(voice) == null) Text(tr(4))
                    else OutlinedButton(modifier = Modifier.fillMaxWidth(),onClick = {
                        if (preview.activeVoice == voice.id) preview.stop()
                        else preview.play(catalog,voice,onBeforePreview)
                    }) { Text(tr(if (preview.activeVoice == voice.id) 6 else 5) + ": " + name) }
                }
            }
        }
    }
}

/** Explicit confirmation carries the candidate snapshot to the worker. */
@Composable
private fun ReaderNeuralStorageControls(summary:ReaderNeuralRemovalOwner.Summary,language:String,
                                        enabled:Boolean,message:Int?,onCleanup:(Set<String>)->Unit){
    var confirmed by remember { mutableStateOf<Set<String>?>(null) }
    fun tr(index:Int)=ReaderNeuralInstallPresentation.maintenanceText(index,language)
    Column {
        Text(tr(0),modifier=Modifier.semantics{heading()})
        Text(ReaderNeuralInstallPresentation.maintenanceSize(1,summary.occupied,language))
        Text(ReaderNeuralInstallPresentation.maintenanceSize(2,summary.reclaimable,language))
        if(enabled && summary.candidates.isNotEmpty()){
            OutlinedButton(onClick={confirmed=summary.candidates.toSet()},modifier=Modifier.fillMaxWidth()){Text(tr(3))}
        }
        if(message!=null)Text(tr(message),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
    }
    val expected=confirmed
    if(expected!=null && enabled && expected==summary.candidates){
        AlertDialog(onDismissRequest={confirmed=null},title={Text(tr(4))},text={Text(tr(5))},
            confirmButton={TextButton(onClick={confirmed=null;onCleanup(expected)}){Text(tr(3))}},
            dismissButton={TextButton(onClick={confirmed=null}){Text(ReaderNeuralInstallPresentation.text(18,language))}})
    }
    LaunchedEffect(enabled,summary.candidates){if(!enabled || confirmed!=summary.candidates)confirmed=null}
}

/** Reusable menu, with no actionable controls while production is blocked. */
@Composable
internal fun ReaderNeuralInstallControls(state: ReaderNeuralInstallPresentation.State,
                                         language: String,
                                         actionsEnabled:Boolean=true,
                                         allowedActions:List<ReaderNeuralInstallPresentation.Action> = state.actions,
                                         onAction: (ReaderNeuralInstallPresentation.Action) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    fun tr(index: Int) = ReaderNeuralInstallPresentation.text(index,language)
    val status = ReaderNeuralInstallPresentation.status(state,language) + (ReaderNeuralInstallPresentation.progressText(state,language)?.let { " · $it" } ?: "")
    Column {
        Text(tr(0),modifier=Modifier.semantics { heading() })
        // Avoid announcing every progress update; the user can read this text.
        Text(status,modifier=Modifier.semantics {
            if (state.phase != ReaderNeuralInstallPresentation.Phase.DOWNLOADING) liveRegion = LiveRegionMode.Polite
        })
        ReaderNeuralInstallPresentation.storageText(state.storage,language)?.let { Text(it) }
        if (actionsEnabled && allowedActions.isNotEmpty()) {
            OutlinedButton(onClick={ expanded = true },modifier=Modifier.fillMaxWidth()) { Text(tr(15)) }
            DropdownMenu(expanded=expanded,onDismissRequest={ expanded=false }) {
                allowedActions.forEach { action ->
                    DropdownMenuItem(text={ Text(tr(9+action.ordinal)) },onClick={
                        expanded=false
                        if (action == ReaderNeuralInstallPresentation.Action.REMOVE) confirmRemove=true
                        else if (action in allowedActions) onAction(action)
                    })
                }
            }
        }
    }
    if (confirmRemove && actionsEnabled && ReaderNeuralInstallPresentation.Action.REMOVE in state.actions) {
        AlertDialog(onDismissRequest={ confirmRemove=false },title={Text(tr(16))},text={Text(tr(17))},
            confirmButton={TextButton(onClick={confirmRemove=false; onAction(ReaderNeuralInstallPresentation.Action.REMOVE)}){Text(tr(19))}},
            dismissButton={TextButton(onClick={confirmRemove=false}){Text(tr(18))}})
    }
    LaunchedEffect(state.phase) {
        if (ReaderNeuralInstallPresentation.Action.REMOVE !in state.actions) confirmRemove=false
        if (state.actions.isEmpty()) expanded=false
    }
}
