package com.tifloacosta.nativeprototype

import com.k2fsa.sherpa.onnx.*
import android.os.Build
import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject

/** Bundled native provider candidate, deliberately outside release source set.
 * Only open under ReaderNeuralSpanishAdapter and its verified package lease. */
internal object ReaderNeuralNativeG2P {
    init { System.loadLibrary("tiflo_neural_g2p") }
    external fun openNative(path:String):Long
    external fun inferNative(handle:Long,ids:LongArray):LongArray
    external fun closeNative(handle:Long)
}

internal class ReaderNeuralKokoroEngine private constructor(
    private val files:ReaderNeuralSpanishAdapter.ModelFiles,
    private val mode:Mode,
    private val japaneseTokenizer:((String)->List<ReaderNeuralKokoroJapaneseFrontend.Token>)?
):ReaderNeuralSpanishAdapter.Engine {
    private enum class Mode { SPANISH, NEURAL_DIAGNOSTIC, LATIN_DIAGNOSTIC, CHINESE_DIAGNOSTIC, JAPANESE_DIAGNOSTIC }
    private var tts:OfflineTts?=null
    private var frontend=0L
    private var mandarinConverter:((String)->String)?=null
    private lateinit var src:JSONObject
    private lateinit var dst:Map<Long,String>
    private lateinit var allowed:Set<Int>
    companion object {
        fun open(files:ReaderNeuralSpanishAdapter.ModelFiles):ReaderNeuralSpanishAdapter.Open = open(files,Mode.SPANISH)
        /** Isolated emulator probe only; never called by the development or production registry. */
        fun openDiagnostic(files:ReaderNeuralSpanishAdapter.ModelFiles):ReaderNeuralSpanishAdapter.Open = open(files,Mode.NEURAL_DIAGNOSTIC)
        /** Isolated Latin phonemizer test, not registered by the app. */
        fun openLatinDiagnostic(files:ReaderNeuralSpanishAdapter.ModelFiles):ReaderNeuralSpanishAdapter.Open = open(files,Mode.LATIN_DIAGNOSTIC)
        /** API 29+ platform transliteration probe only; never invoked by a registry. */
        fun openChineseDiagnostic(files:ReaderNeuralSpanishAdapter.ModelFiles):ReaderNeuralSpanishAdapter.Open =
            if(Build.VERSION.SDK_INT>=29) open(files,Mode.CHINESE_DIAGNOSTIC)
            else ReaderNeuralSpanishAdapter.Open.CleanFailure(IllegalStateException("Mandarin platform converter requires API 29"))
        /** Only the isolated probe supplies a verified dictionary callback. */
        fun openJapaneseDiagnostic(files:ReaderNeuralSpanishAdapter.ModelFiles,
            tokenize:(String)->List<ReaderNeuralKokoroJapaneseFrontend.Token>):ReaderNeuralSpanishAdapter.Open =
            open(files,Mode.JAPANESE_DIAGNOSTIC,tokenize)
        private fun open(files:ReaderNeuralSpanishAdapter.ModelFiles,mode:Mode,
            tokenize:((String)->List<ReaderNeuralKokoroJapaneseFrontend.Token>)?=null):ReaderNeuralSpanishAdapter.Open {
            val engine=ReaderNeuralKokoroEngine(files,mode,tokenize)
            return try {
                engine.initialize()
                ReaderNeuralSpanishAdapter.Open.Ready(engine)
            }catch(error:Throwable){
                try{engine.close();ReaderNeuralSpanishAdapter.Open.CleanFailure(error)}
                catch(_:Throwable){ReaderNeuralSpanishAdapter.Open.PartialFailure(engine)}
            }
        }
    }
    private fun initialize(){
        val tok=JSONObject(files.tokenizer.readText())
        src=tok.getJSONObject("src_vocab")
        val target=tok.getJSONObject("tgt_vocab")
        dst=target.keys().asSequence().associate{target.getInt(it).toLong() to it}
        allowed=files.tokens.readLines().filter{it.isNotEmpty()}.mapNotNull{line->
            val token=line.substringBeforeLast(' ')
            if(token.codePointCount(0,token.length)==1)token.codePointAt(0)
            else if(token=="<space>"||token.isEmpty())32 else null
        }.toSet()
        check(files.encoder.parentFile==files.decoder.parentFile)
        val model=OfflineTtsKokoroModelConfig(model=files.model.path,voices=files.voices.path,tokens=files.tokens.path)
        tts=OfflineTts(config=OfflineTtsConfig(model=OfflineTtsModelConfig(kokoro=model,numThreads=2)))
        frontend=ReaderNeuralNativeG2P.openNative(checkNotNull(files.encoder.parentFile).path)
        check(frontend!=0L)
        if(mode==Mode.CHINESE_DIAGNOSTIC)mandarinConverter=ReaderNeuralKokoroChineseFrontend.createPlatformConverter()
    }
    private fun phonemes(word:String,language:String):String {
        check(language in setOf("es","en","fr"))
        val ids=mutableListOf(src.getLong("<$language>"))
        Normalizer.normalize(word.lowercase(Locale.ROOT),Normalizer.Form.NFC).codePoints().forEach{cp->
            val ch=String(Character.toChars(cp))
            if(src.has(ch))ids.add(src.getLong(ch))
            else ch.toByteArray(Charsets.UTF_8).forEach{b->ids.add(src.getLong("<byte_%02x>".format(Locale.ROOT,b.toInt() and 255)))}
        }
        ids.add(2)
        return ReaderNeuralNativeG2P.inferNative(frontend,ids.toLongArray()).joinToString(""){checkNotNull(dst[it])}
            .also{check(it.isNotBlank())}
    }
    override fun render(text:String,sid:Int,cancelled:()->Boolean):FloatArray {
        check(!cancelled() && frontend!=0L)
        val language=when(mode) {
            Mode.SPANISH -> { check(sid in listOf(28,29,53)); "es" }
            Mode.NEURAL_DIAGNOSTIC -> checkNotNull(ReaderNeuralKokoroInventory.neuralLanguage(sid))
            Mode.LATIN_DIAGNOSTIC -> checkNotNull(ReaderNeuralKokoroInventory.latinLanguage(sid))
            Mode.CHINESE_DIAGNOSTIC -> checkNotNull(ReaderNeuralKokoroInventory.chineseLanguage(sid))
            Mode.JAPANESE_DIAGNOSTIC -> checkNotNull(ReaderNeuralKokoroInventory.japaneseLanguage(sid))
        }
        val engine=checkNotNull(tts)
        val prepared=if(language=="es") ReaderNeuralSpanishText.prepare(text) else {
            check(text.length in 1..120)
            Normalizer.normalize(text,Normalizer.Form.NFC).replace('’','\'').trim().also{check(it.isNotBlank())}
        }
        val ipa=if(mode==Mode.LATIN_DIAGNOSTIC) {
            ReaderNeuralKokoroLatinFrontend.phonemes(prepared,language,cancelled)
        } else if(mode==Mode.CHINESE_DIAGNOSTIC) {
            ReaderNeuralKokoroChineseFrontend.phonemes(prepared,checkNotNull(mandarinConverter),cancelled)
        } else if(mode==Mode.JAPANESE_DIAGNOSTIC) {
            ReaderNeuralKokoroJapaneseFrontend.phonemes(prepared,checkNotNull(japaneseTokenizer),cancelled)
        } else {
            val pieces=Regex("[\\p{L}\\p{M}]+|[.,!?;:]|\\s+").findAll(prepared).map{it.value}.toList()
            // Fail closed on digits and unsupported punctuation until a normalizer
            // is validated. Do not silently drop any source content.
            check(pieces.joinToString("")==prepared)
            pieces.joinToString(""){p->
                check(!cancelled())
                if(p.codePoints().anyMatch{Character.isLetter(it)})phonemes(p,language)
                else if(p.isBlank())" " else p
            }
        }
        check(ipa.isNotBlank()&&ipa.codePoints().allMatch{it in allowed})
        val audio=engine.generateWithConfigAndCallback(prepared,GenerationConfig(sid=sid,phonemeCodepoints=arrayOf(ipa.codePoints().toArray()))){if(cancelled())0 else 1}
        // Native in-flight cancellation is a separate release gate. Never
        // return audio after cancellation, even if the native call finishes.
        check(!cancelled()&&audio.sampleRate==24000&&audio.samples.size in 1..720000)
        return audio.samples
    }
    override fun close(){
        mandarinConverter=null
        if(frontend!=0L){ReaderNeuralNativeG2P.closeNative(frontend);frontend=0}
        tts?.release();tts=null
    }
}
