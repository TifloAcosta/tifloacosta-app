package com.tifloacosta.nativeprototype

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Local, fixed notice files only; never fetch URLs embedded in notices. */
@Composable
internal fun ReaderNeuralNotices(language:String) {
    val context=LocalContext.current
    val names=remember { listOf("g2p-license","g2p-licenses","g2p-notice","hclust-cpp-license","kaldi-decoder-license","kaldi-hmm-gmm-license","kaldi-native-fbank-license","kaldi-native-io-license","kaldifst-license","kissfft-bsd-license","kissfft-copying-license","kissfft-unlicense-license","kokoro-license","kokoro-original-readme","kokoro-original-voices","onnxruntime-license","onnxruntime-third-party-notices","openfst-license","sherpa-license","simple-sentencepiece-license","utf8proc-license","supertonic-openrail-m","kitten-model-card","KittenML-Attribution","kuromoji-license","kuromoji-notice","kuromoji-contributors","kuromoji-ipadic-notice","nemo-speech-license","nemo-speech-notice","nemo-speech-third-party-notices","nemo-miniaudio-license","nemo-ggml-llama-license","sentencepiece-license","sentencepiece-absl-license","sentencepiece-protobuf-lite-license","sentencepiece-darts-clone-license","sentencepiece-esaxx-license","nemo-dictionary-source-license","cmudict-license","cmudict-attribution","magpie-tts-model-card","magpie-codec-model-card","nvidia-open-model-license-2025","nvidia-open-model-license-2024","nvidia-trustworthy-ai-terms","nvidia-model-notice").filter { name ->
        runCatching { context.assets.open(name+".txt").use{} }.isSuccess
    } }
    if(names.isEmpty())return
    val title=mapOf("es" to "Licencias y atribuciones","en" to "Licenses and attributions","pt" to "Licenças e atribuições","fr" to "Licences et attributions","de" to "Lizenzen und Namensnennungen","it" to "Licenze e attribuzioni")[language] ?: "Licencias y atribuciones"
    val back=ReaderNeuralCopy.text(7,language)
    var open by remember{mutableStateOf(false)}
    var selected by remember{mutableStateOf<String?>(null)}
    var contents by remember{mutableStateOf<List<String>>(emptyList())}
    LaunchedEffect(selected){
        contents=emptyList()
        val name=selected?:return@LaunchedEffect
        contents=withContext(Dispatchers.IO){
            runCatching{
                context.assets.open(name+".txt").bufferedReader(Charsets.UTF_8).use{it.readText()}.chunked(1800)
            }.getOrElse{listOf(ReaderNeuralCopy.text(8,language))}
        }
    }
    OutlinedButton(onClick={open=true}){Text(title)}
    if(open)AlertDialog(onDismissRequest={open=false;selected=null},title={Text(selected?.replace('-',' ')?:title)},
        text={
            LazyColumn(Modifier.heightIn(max=440.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(selected==null)items(names){name->TextButton(onClick={selected=name}){Text(name.replace('-',' '))}}
                else items(contents){part->Text(part)}
            }
        },confirmButton={TextButton(onClick={if(selected!=null)selected=null else open=false}){Text(back)}})
}
