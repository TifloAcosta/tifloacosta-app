package com.tifloacosta.nativeprototype

import java.io.File

/**
 * Runtime binding for the verified Spanish Kokoro/G2P model, independent of
 * native packaging. The provider is supplied by compiled code, never by a
 * download. No provider or approval is installed in production yet.
 */
internal object ReaderNeuralSpanishAdapter {
    data class Variant(val voice:String,val sid:Int)
    val variants=listOf(Variant("kokoro:ef_dora",28),Variant("kokoro:em_alex",29),Variant("kokoro:em_santa",53))
    data class ModelFiles(val model:File,val voices:File,val tokens:File,val encoder:File,val decoder:File,val tokenizer:File)
    interface Engine {
        fun render(text:String,sid:Int,cancelled:()->Boolean):FloatArray
        fun close()
    }
    sealed class Open {
        data class Ready(val engine:Engine):Open()
        data class CleanFailure(val error:Throwable):Open()
        data class PartialFailure(val engine:Engine):Open()
    }
    private data class Handle(val engine:Engine,val sid:Int)
    fun adapters(approved:Map<String,Set<String>>,packageID:String,
                 compatible:()->Boolean,open:(ModelFiles)->Open):List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> {
        if(!compatible()||!packageID.matches(Regex("[a-f0-9]{64}")))return emptyList()
        return variants.mapNotNull { variant ->
            val choice=ReaderNeuralReadingGate.Choice(variant.voice,setOf(packageID))
            if(approved[variant.voice]!=choice.packages)return@mapNotNull null
            ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>(
                runtime=ReaderNeuralReadingGate.Runtime(choice,ReaderNeuralReadingGate.Use.entries.toSet(),true),
                fragmentLimit=120,
                open={access->
                    val root=access.directories[packageID]
                    if(root==null||access.directories.keys!=choice.packages)
                        ReaderNeuralSession.OpenResult.FailedClean(IllegalStateException("Invalid package lease"))
                    else {
                        val files=ModelFiles(File(root,"model_int8.onnx"),File(root,"voices.bin"),File(root,"tokens.txt"),
                            File(root,"g2p_encoder_int8.onnx"),File(root,"g2p_decoder_int8.onnx"),File(root,"g2p_tokenizer.json"))
                        when(val result=open(files)){
                            is Open.Ready->ReaderNeuralSession.OpenResult.Opened(Handle(result.engine,variant.sid))
                            is Open.CleanFailure->ReaderNeuralSession.OpenResult.FailedClean(result.error)
                            is Open.PartialFailure->ReaderNeuralSession.OpenResult.FailedPartial(Handle(result.engine,variant.sid))
                        }
                    }
                },
                render={raw,text,cancelled->
                    val handle=raw as Handle
                    check(!cancelled())
                    val samples=handle.engine.render(text,handle.sid,cancelled)
                    val pcm=ReaderLocalPCM(1_440_044)
                    pcm.append(samples,cancelled);pcm.finish(cancelled)
                },close={raw->(raw as Handle).engine.close()})
        }
    }
}
