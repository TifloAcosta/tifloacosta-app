package com.tifloacosta.nativeprototype

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
internal fun NativeReaderVoiceProfileSettings(speaker: NativeReaderSpeaker, voice: String,
                                              prefs: SharedPreferences, language: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val engine = speaker.engineId()
    val key = NativeReaderVoiceProfiles.key(engine, voice)
    val natural = NativeReaderVoiceProfiles.NATURAL
    var draft by remember(key) { mutableStateOf(NativeReaderVoiceProfiles.read(prefs.all, engine, voice) ?: natural) }
    var status by remember(key) { mutableStateOf("") }
    BackHandler { onBack() }
    DisposableEffect(key) { onDispose { speaker.stop() } }
    val locale = Locale.forLanguageTag(language)
    fun decimal(value: Float) = String.format(locale, "%.2f", value)
    fun closest(values: List<Float>, value: Float) = values.indices.minByOrNull { kotlin.math.abs(values[it]-value) } ?: 0
    fun t(index: Int) = readerVoiceProfileText(language,index)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text(NativeReaderSettingsStrings.get(language,"backSettings")) }
        Text(t(0), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(voice)
        if (key != null) {
            val rates = NativeReaderVoiceProfiles.rates
            ReaderAdjustableChoice(NativeReaderSettingsStrings.get(language,"speechSpeed"),
                rates.map(::decimal), closest(rates,draft.rate)) { draft=draft.copy(rate=rates[it]); status="" }
            val pitches = NativeReaderVoiceProfiles.pitches
            ReaderAdjustableChoice(NativeReaderSettingsStrings.get(language,"systemPitch"),
                pitches.map(::decimal), closest(pitches,draft.pitch)) { draft=draft.copy(pitch=pitches[it]); status="" }
            val volumes = NativeReaderVoiceProfiles.volumes
            ReaderAdjustableChoice(t(1), volumes.indices.map { "${it*5} %" },
                closest(volumes,draft.volume)) { draft=draft.copy(volume=volumes[it]); status="" }
            ReaderAdjustableChoice(t(2),(3..6).map(::t),draft.style) { draft=draft.copy(style=it); status="" }
            if(draft.style==3) for(i in 0..4) {
                val durations = NativeReaderVoiceProfiles.durations
                val selected = durations.indices.minByOrNull { kotlin.math.abs(durations[it]-draft.pauses[i]) } ?: 0
                ReaderAdjustableChoice(t(7+i),durations.map { "$it ms" },selected) { index ->
                    draft=draft.copy(pauses=draft.pauses.toMutableList().apply { this[i]=durations[index] }); status=""
                }
            }
            Button(modifier=Modifier.fillMaxWidth(),onClick={
                val active=NativeReaderPlaybackService.snapshot.value
                if(active.kind=="text"&&active.playing) NativeReaderPlaybackService.send(context,
                    NativeReaderPlaybackService.ACTION_PAUSE_QUIET,active.bookId)
                val sample=t(17)
                status=if(speaker.previewProfile(sample,voice,draft){}) "" else NativeReaderVoicePickerStrings.get(language,"previewError")
            }) { Text(NativeReaderVoicePickerStrings.get(language,"listen")) }
            TextButton(onClick={ speaker.stop() }) { Text(NativeReaderVoicePickerStrings.get(language,"stop")) }
            Button(modifier=Modifier.fillMaxWidth(),onClick={
                speaker.stop()
                status=if(prefs.edit().putString(key,NativeReaderVoiceProfiles.encode(draft)).commit()) t(15) else t(16)
            }) { Text(t(12)) }
            TextButton(onClick={
                speaker.stop()
                draft=NativeReaderVoiceProfiles.read(prefs.all,engine,voice) ?: natural
                status=""
            }) { Text(t(13)) }
            TextButton(onClick={
                speaker.stop()
                if(prefs.edit().remove(key).commit()) { draft=natural; status=t(18) } else status=t(16)
            }) { Text(t(14)) }
            Text(t(19))
        }
        if(status.isNotBlank()) Text(status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
    }
}

internal fun readerVoiceProfileText(language:String,index:Int):String {
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Personalizar esta voz","Customize this voice","Personnaliser cette voix","Diese Stimme anpassen","Personalizza questa voce","Personalizar esta voz"),
        listOf("Volumen de esta voz","Voice volume","Volume de cette voix","Stimmenlautstärke","Volume della voce","Volume desta voz"),
        listOf("Pausas por puntuación","Punctuation pauses","Pauses de ponctuation","Satzzeichenpausen","Pause di punteggiatura","Pausas de pontuação"),
        listOf("Natural","Natural","Naturel","Natürlich","Naturale","Natural"),
        listOf("Mayor","Longer","Plus longues","Länger","Più lunghe","Mais longas"),
        listOf("Expresiva","Expressive","Expressives","Ausdrucksstark","Espressive","Expressivas"),
        listOf("Personalizadas","Custom","Personnalisées","Benutzerdefiniert","Personalizzate","Personalizadas"),
        listOf("Pausa después de coma","Pause after comma","Pause après virgule","Pause nach Komma","Pausa dopo virgola","Pausa após vírgula"),
        listOf("Pausa después de punto y coma","Pause after semicolon","Pause après point-virgule","Pause nach Semikolon","Pausa dopo punto e virgola","Pausa após ponto e vírgula"),
        listOf("Pausa después de dos puntos","Pause after colon","Pause après deux-points","Pause nach Doppelpunkt","Pausa dopo due punti","Pausa após dois pontos"),
        listOf("Pausa al finalizar una frase","Pause after sentence","Pause en fin de phrase","Pause am Satzende","Pausa a fine frase","Pausa no fim da frase"),
        listOf("Pausa entre párrafos","Pause between paragraphs","Pause entre paragraphes","Pause zwischen Absätzen","Pausa tra paragrafi","Pausa entre parágrafos"),
        listOf("Guardar cambios de esta voz","Save changes for this voice","Enregistrer les changements","Änderungen für diese Stimme speichern","Salva modifiche per questa voce","Guardar alterações desta voz"),
        listOf("Descartar cambios","Discard changes","Annuler les modifications","Änderungen verwerfen","Annulla modifiche","Descartar alterações"),
        listOf("Usar ajustes generales","Use general settings","Utiliser les réglages généraux","Allgemeine Einstellungen verwenden","Usa impostazioni generali","Usar definições gerais"),
        listOf("Cambios guardados para esta voz.","Changes saved for this voice.","Modifications enregistrées.","Änderungen gespeichert.","Modifiche salvate.","Alterações guardadas."),
        listOf("No se pudieron guardar los cambios.","Changes could not be saved.","Échec de l’enregistrement.","Änderungen konnten nicht gespeichert werden.","Impossibile salvare le modifiche.","Não foi possível guardar."),
        listOf("Hola, esta es una prueba de voz; escucha las pausas: ¿te gusta?\nAhora sigue otro párrafo.","Hello, this is a voice test; listen to the pauses: do you like it?\nHere is another paragraph.","Bonjour, voici un test de voix ; écoutez les pauses : cela vous plaît ?\nVoici un autre paragraphe.","Hallo, dies ist ein Stimmtest; höre die Pausen: Gefällt es dir?\nEin weiterer Absatz.","Ciao, questa è una prova; ascolta le pause: ti piace?\nEcco un altro paragrafo.","Olá, este é um teste de voz; ouça as pausas: gosta?\nAgora outro parágrafo."),
        listOf("Esta voz vuelve a los ajustes generales.","This voice uses general settings again.","Cette voix utilise les réglages généraux.","Diese Stimme nutzt wieder allgemeine Einstellungen.","La voce usa le impostazioni generali.","A voz volta às definições gerais."),
        listOf("La muestra utiliza el borrador. Los cambios guardados se aplican al iniciar o reanudar la lectura; la velocidad específica de un libro tiene prioridad.","The sample uses the draft. Saved settings apply on starting or resuming reading; a book-specific speed takes precedence.","L’échantillon utilise le brouillon. Les réglages s’appliquent à la reprise de la lecture ; la vitesse du livre est prioritaire.","Die Vorschau nutzt den Entwurf. Gespeicherte Einstellungen gelten beim Start oder Fortsetzen; die Buchgeschwindigkeit hat Vorrang.","L’anteprima usa la bozza. Le impostazioni salvate si applicano alla ripresa; la velocità del libro ha priorità.","A amostra usa o rascunho. As definições guardadas aplicam-se ao iniciar ou retomar; a velocidade do livro tem prioridade."),
        listOf("Velocidad predeterminada","Default speed","Vitesse par défaut","Standardgeschwindigkeit","Velocità predefinita","Velocidade predefinida")
    )[index][i]
}
