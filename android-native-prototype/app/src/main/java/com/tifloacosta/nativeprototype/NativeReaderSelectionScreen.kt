package com.tifloacosta.nativeprototype

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import java.text.BreakIterator
import java.util.Locale

/** UTF-16 boundaries shared by editable view selection and the absolute range.
 * A bounded display window never truncates the text actually copied. */
internal object NativeReaderSelectionRange {
    fun boundary(text:String,offset:Int):Int {
        val safe=offset.coerceIn(0,text.length)
        return if(safe in 1 until text.length && Character.isLowSurrogate(text[safe]) && Character.isHighSurrogate(text[safe-1])) safe-1 else safe
    }
    /** Return only text still inside the selected range, not text just removed from it. */
    fun preview(text:String,start:Int,end:Int,preferEnd:Boolean,limit:Int=250):Pair<String,Boolean> {
        val first=boundary(text,start)
        val last=boundary(text,end).coerceAtLeast(first)
        val partial=last-first>limit
        if(!partial)return text.substring(first,last) to false
        val previewStart=if(preferEnd)boundary(text,last-limit).coerceAtLeast(first) else first
        val previewEnd=if(preferEnd)last else boundary(text,first+limit).coerceAtMost(last)
        return text.substring(previewStart,previewEnd) to true
    }
    fun step(text:String,offset:Int,forward:Boolean,word:Boolean):Int {
        val here=boundary(text,offset)
        if(!word)return if(forward && here<text.length) here+Character.charCount(text.codePointAt(here))
            else if(!forward && here>0)here-Character.charCount(text.codePointBefore(here)) else here
        val iterator=BreakIterator.getWordInstance(Locale.ROOT)
        iterator.setText(text)
        val next=if(forward)iterator.following(here) else iterator.preceding(here)
        return if(next==BreakIterator.DONE) if(forward)text.length else 0 else boundary(text,next)
    }
}
private fun selectionCopy(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Seleccionar y copiar texto","Select and copy text","Sélectionner et copier le texte","Text auswählen und kopieren","Seleziona e copia testo","Selecionar e copiar texto"),
        listOf("Inicio de la selección","Selection start","Début de la sélection","Auswahlbeginn","Inizio selezione","Início da seleção"),
        listOf("Fin de la selección","Selection end","Fin de la sélection","Auswahlende","Fine selezione","Fim da seleção"),
        listOf("Carácter","Character","Caractère","Zeichen","Carattere","Caráter"),
        listOf("Palabra","Word","Mot","Wort","Parola","Palavra"),
        listOf("Mover límite hacia atrás","Move boundary backward","Reculer la limite","Grenze zurück","Sposta limite indietro","Recuar limite"),
        listOf("Mover límite hacia delante","Move boundary forward","Avancer la limite","Grenze vor","Sposta limite avanti","Avançar limite"),
        listOf("Copiar texto seleccionado","Copy selected text","Copier le texte sélectionné","Ausgewählten Text kopieren","Copia testo selezionato","Copiar texto selecionado"),
        listOf("Texto seleccionado copiado.","Selected text copied.","Texte sélectionné copié.","Ausgewählter Text kopiert.","Testo selezionato copiato.","Texto selecionado copiado."),
        listOf("Texto seleccionado","Selected text","Texte sélectionné","Ausgewählter Text","Testo selezionato","Texto selecionado"),
        listOf("Vista parcial; se copiará la selección completa.","Partial preview; the whole selection will be copied.","Aperçu partiel ; toute la sélection sera copiée.","Teilvorschau; die gesamte Auswahl wird kopiert.","Anteprima parziale; verrà copiata tutta la selezione.","Pré-visualização parcial; toda a seleção será copiada."),
        listOf("Sin selección","No selection","Aucune sélection","Keine Auswahl","Nessuna selezione","Sem seleção"),
        listOf("Texto de la posición actual","Text at current position","Texte à la position actuelle","Text an der aktuellen Position","Testo alla posizione corrente","Texto na posição atual"),
        listOf("Cerrar","Close","Fermer","Schließen","Chiudi","Fechar"),
        listOf("Selección completa demasiado grande para el portapapeles. Reduce el intervalo.","Selection is too large for the clipboard. Reduce the range.","Sélection trop grande pour le presse-papiers. Réduisez la plage.","Auswahl zu groß für die Zwischenablage. Bereich verkleinern.","Selezione troppo grande per gli appunti. Riduci l’intervallo.","Seleção demasiado grande para a área de transferência. Reduz o intervalo."),
        listOf("Unidad de selección","Selection unit","Unité de sélection","Auswahleinheit","Unità di selezione","Unidade de seleção"),
        listOf("Fragmento del texto seleccionado","Selected text excerpt","Extrait du texte sélectionné","Ausschnitt des ausgewählten Textes","Estratto del testo selezionato","Excerto do texto selecionado")
    )[key][index]
}
internal fun nativeReaderSelectLabel(language:String)=selectionCopy(language,0)

@Composable
internal fun NativeReaderSelectionScreen(text:String,initialOffset:Int,language:String,onClose:()->Unit) {
    val context=LocalContext.current
    val initial=remember(text,initialOffset){NativeReaderSelectionRange.boundary(text,initialOffset)}
    var start by remember(text,initialOffset){mutableIntStateOf(initial)}
    var end by remember(text,initialOffset){mutableIntStateOf(initial)}
    var edge by remember{mutableIntStateOf(1)}
    var unit by remember{mutableIntStateOf(1)}
    var notice by remember{mutableStateOf("")}
    val focus=remember{FocusRequester()}
    fun label(key:Int)=selectionCopy(language,key)
    fun announceSelection(preferEnd:Boolean){
        if(start==end){notice=label(11);return}
        val (preview,partial)=NativeReaderSelectionRange.preview(text,start,end,preferEnd)
        notice=(if(partial)label(16) else label(9))+": "+preview
    }
    fun move(forward:Boolean){
        val old=if(edge==0)start else end
        val next=NativeReaderSelectionRange.step(text,old,forward,unit==1)
        if(edge==0)start=next.coerceAtMost(end) else end=next.coerceAtLeast(start)
        announceSelection(preferEnd=edge==1)
    }
    val cursor=if(edge==0)start else end
    val windowStart=NativeReaderSelectionRange.boundary(text,(cursor-2000).coerceAtLeast(0))
    val windowEnd=NativeReaderSelectionRange.boundary(text,(windowStart+8000).coerceAtMost(text.length))
    val window=text.substring(windowStart,windowEnd)
    val localStart=(start-windowStart).coerceIn(0,window.length)
    val localEnd=(end-windowStart).coerceIn(0,window.length)
    BackHandler{onClose()}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        TextButton(onClick=onClose){Text(label(13))}
        Text(label(0),style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics{heading()})
        OutlinedTextField(
            value=TextFieldValue(window,TextRange(localStart,localEnd)),
            onValueChange={value->
                // A programmatic, clipped range is not a new user selection.
                if(value.text==window && value.selection!=TextRange(localStart,localEnd)){
                    start=NativeReaderSelectionRange.boundary(text,windowStart+value.selection.min)
                    end=NativeReaderSelectionRange.boundary(text,windowStart+value.selection.max)
                    announceSelection(preferEnd=value.selection.end>=value.selection.start)
                }
            },
            modifier=Modifier.fillMaxWidth().focusRequester(focus),readOnly=true,label={Text(label(12))},minLines=4,maxLines=8
        )
        ReaderCompactChoice(label(9),listOf(label(1),label(2)),edge){edge=it}
        ReaderCompactChoice(label(15),listOf(label(3),label(4)),unit){unit=it}
        TextButton(onClick={move(false)},enabled=cursor>0 && (edge==0 || end>start)){Text(label(5))}
        TextButton(onClick={move(true)},enabled=cursor<text.length && (edge==1 || end>start)){Text(label(6))}
        Text(if(start==end)label(11) else label(9)+": "+(end-start))
        if(end>start){
            val limit=NativeReaderSelectionRange.boundary(text,minOf(end,start+3000))
            Text(text.substring(start,limit))
            if(limit<end)Text(label(10))
        }
        Button(enabled=end>start,onClick={
            // Android IPC clipboard size is bounded; never silently truncate.
            if(end-start>200_000){notice=label(14)}
            else runCatching {
                val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(label(9),text.substring(start,end)))
            }.onSuccess{notice=label(8)}.onFailure{notice=label(14)}
        }){Text(label(7))}
        if(notice.isNotEmpty())Text(notice,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
    }
    LaunchedEffect(Unit){focus.requestFocus()}
}
