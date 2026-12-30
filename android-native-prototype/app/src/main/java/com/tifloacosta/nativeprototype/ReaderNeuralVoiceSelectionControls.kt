package com.tifloacosta.nativeprototype

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.util.UUID
import java.util.Locale

internal object ReaderNeuralSelectionCopy {
    private val translations=mapOf(
        "es" to listOf("Voz neuronal local","Usar los motores habituales","Heredar los ajustes generales","Voz seleccionada no disponible","Usar la voz neuronal de lectura","No se pudo guardar la voz."),
        "en" to listOf("Local neural voice","Use existing engines","Use general settings","Selected voice unavailable","Use the reading neural voice","Could not save the voice."),
        "pt" to listOf("Voz neural local","Usar os motores habituais","Herdar as definições gerais","Voz selecionada indisponível","Usar a voz neural de leitura","Não foi possível guardar a voz."),
        "fr" to listOf("Voix neuronale locale","Utiliser les moteurs habituels","Hériter des réglages généraux","Voix sélectionnée indisponible","Utiliser la voix neuronale de lecture","Impossible d’enregistrer la voix."),
        "de" to listOf("Lokale neuronale Stimme","Vorhandene Sprachmodule verwenden","Allgemeine Einstellungen übernehmen","Ausgewählte Stimme nicht verfügbar","Neuronale Lesestimme verwenden","Stimme konnte nicht gespeichert werden."),
        "it" to listOf("Voce neurale locale","Usare i motori abituali","Ereditare le impostazioni generali","Voce selezionata non disponibile","Usare la voce neurale di lettura","Impossibile salvare la voce.")
    )
    fun text(index:Int,language:String)=(translations[language]?:translations.getValue("es"))[index]
}
internal fun neuralReadingRequested(context:android.content.Context,book:UUID?):Boolean =
    when(neuralPreferences(context).effective(book)){
        is ReaderNeuralSelection.Stored.Neural,ReaderNeuralSelection.Stored.Invalid->true
        else->false
    }

@Composable
internal fun ReaderNeuralVoiceSelectionControls(book:UUID?,onChanged:()->Unit){
    val context=LocalContext.current
    val language=LocalNativeUiLanguage.current
    val owner=remember{ReaderNeuralInstallController.get(context)}
    val store=remember{neuralPreferences(context)}
    var choices by remember(book){mutableStateOf<List<ReaderNeuralReadingGate.Choice>>(emptyList())}
    var storedSelection by remember(book){mutableStateOf(store.stored(book))}
    var effective by remember(book){mutableStateOf(store.effective(book))}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    val catalog=remember{runCatching{context.assets.open("reader-neural-voice-catalog.json").use{ReaderNeuralCatalog.decode(it.readBytes())}}.getOrNull()}
    fun tr(index:Int)=ReaderNeuralSelectionCopy.text(index,language)
    fun label(choice:ReaderNeuralReadingGate.Choice):String {
        val voice=catalog?.voices?.firstOrNull{it.id==choice.voice}?:return choice.voice
        val engine=catalog?.engines?.firstOrNull{it.id==voice.engine}?.name?:voice.engine
        return engine+", "+voice.providerVoice+", "+Locale.forLanguageTag(voice.locale).getDisplayName(Locale.forLanguageTag(language))
    }
    fun chosenLabel():String=when(val value=storedSelection){
        ReaderNeuralSelection.Stored.Inherit->tr(if(book==null)1 else 2)
        ReaderNeuralSelection.Stored.ExistingEngine->tr(1)
        ReaderNeuralSelection.Stored.Invalid->tr(3)
        is ReaderNeuralSelection.Stored.Neural->if(value.choice in choices)label(value.choice) else tr(3)
    }
    fun save(value:ReaderNeuralSelection.Stored){
        val controller=owner?:return
        busy=true
        controller.saveLocalChoice(book,value){ok->
            busy=false
            if(ok){storedSelection=store.stored(book);effective=store.effective(book);message="";onChanged()}
            else message=tr(5)
        }
    }
    val states by (owner?.states ?: remember{ kotlinx.coroutines.flow.MutableStateFlow<Map<String,ReaderNeuralInstallPresentation.State>>(emptyMap()) }).collectAsState()
    val terms by (owner?.supertonicTerms ?: remember{ kotlinx.coroutines.flow.MutableStateFlow(ReaderNeuralSupertonicTermsPolicy.State(null,false)) }).collectAsState()
    LaunchedEffect(book,states,terms){
        owner?.localChoices(ReaderNeuralReadingGate.Use.READING){choices=it;storedSelection=store.stored(book);effective=store.effective(book)}
    }
    if(choices.isNotEmpty()||effective is ReaderNeuralSelection.Stored.Neural||effective==ReaderNeuralSelection.Stored.Invalid){
        val entries = buildList<Pair<ReaderNeuralSelection.Stored?,String>> {
            if(book!=null) add(ReaderNeuralSelection.Stored.Inherit to tr(2))
            add(ReaderNeuralSelection.Stored.ExistingEngine to tr(1))
            choices.forEach { choice -> add(ReaderNeuralSelection.Stored.Neural(choice) to label(choice)) }
        }
        val current = if(book==null && storedSelection==ReaderNeuralSelection.Stored.Inherit)
            ReaderNeuralSelection.Stored.ExistingEngine else storedSelection
        val options = if(entries.none { it.first==current })
            listOf<Pair<ReaderNeuralSelection.Stored?,String>>(null to tr(3)) + entries else entries
        val index = options.indexOfFirst { it.first==current }.coerceAtLeast(0)
        if(busy) {
            OutlinedButton(onClick={},enabled=false,modifier=Modifier.fillMaxWidth()){Text(tr(0)+": "+chosenLabel())}
        } else {
            ReaderCompactChoice(label=tr(0),choices=options.map { it.second },selected=index) { target ->
                options.getOrNull(target)?.first?.let { value ->
                    if(!busy && value!=current) save(value)
                }
            }
        }
        val value=effective
        if(value is ReaderNeuralSelection.Stored.Neural&&value.choice !in choices)Text(tr(3))
        if(message.isNotEmpty())Text(message)
    }
}
