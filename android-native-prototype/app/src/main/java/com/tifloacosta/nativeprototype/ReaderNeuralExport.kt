package com.tifloacosta.nativeprototype

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Internal export path for an already opened, authorized local runtime.
 * The caller holds its lease through synthesis and successful native shutdown.
 * No Gemini invocation or system voice fallback. */
internal object ReaderNeuralExport {
    enum class Format { WAV, MP3, M4A, DAISY }
    suspend fun generate(
        context:Context,text:String,title:String,voice:String,format:Format,fragmentLimit:Int,
        progress:suspend (Int,Int)->Unit,
        synthesize:suspend (String)->ByteArray
    ):File {
        require(fragmentLimit in 2..1200)
        val checked:suspend (String,String)->ByteArray={part,chosen->
            check(chosen==voice && part.length<=fragmentLimit)
            currentCoroutineContext().ensureActive()
            val wav=synthesize(part)
            currentCoroutineContext().ensureActive()
            if(ReaderNeuralAudioContract.validate(wav)==null)throw IOException("Invalid local speech audio")
            wav
        }
        return when(format){
            Format.WAV->NativeStreamingLocalWav.generateWithLimit(context,text,voice,progress,fragmentLimit,checked)
            Format.MP3->NativeStreamingLocalMp3.generateWithLimit(context,text,voice,progress,fragmentLimit,checked)
            Format.M4A->NativeStreamingLocalM4a.generateWithLimit(context,text,voice,progress,fragmentLimit,checked)
            Format.DAISY->NativeGeminiDaisyExport.generateToFileWithLimit(context,text,title,voice,progress,fragmentLimit,checked)
        }
    }
}
