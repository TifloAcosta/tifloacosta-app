package com.tifloacosta.nativeprototype

import android.os.Build
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.Locale

/** Exact diagnostic model identities from the pinned Magpie iOS/Android preparation.
 * No generated/downloaded executable is accepted; this is a data verifier only.
 * A future installer still needs an independently reviewed source for the prepared tokenizer.
 */
internal object ReaderNeuralMagpieAssets {
    data class Pin(val name:String,val bytes:Long,val sha256:String,val source:String?)
    data class Paths(val model:File,val codec:File,val tokenizer:File)

    val tts=Pin("magpie_tts_multilingual_357m.v2607.f16.gguf",568663328L,"30d27551fc4a050e8095139f0185796024493373e83d49443c8ddba33c514e68","https://huggingface.co/nvidia/magpie_tts_multilingual_357m/resolve/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/magpie_tts_multilingual_357m.v2607.f16.gguf")
    val codec=Pin("nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf",78823104L,"cc86d36d821a27cdc1d4ef600a3e2b0dabe76e88fcc2a8652d9543134c07ef2d","https://huggingface.co/nvidia/nemo-nano-codec-22khz-1.89kbps-21.5fps/resolve/fc00890b604aa2de298d2641ffc6c5f6caf8c4d7/nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf")
    // These are the official PREPARED tokenizer outputs, not raw TAR members.
    // No independently authorized individual download source has been established.
    val tokenizer=listOf(
        Pin("05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict",3580284L,"6492abc404db16bbad83dd9d7f9a60eb617699f0a3ff54b3be6184e14507b745",null),
        Pin("339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict",7319864L,"3b50cc2c21cd8d34983d8492c91308e9db4a58c1194d6506fdbb2b97aead75fc",null),
        Pin("41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json",68L,"36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf",null),
        Pin("61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722",1606L,"b701909aedf753172eff223950f8859cd4b9b4c80199cf0a6e9ac4a307c8f8ec",null),
        Pin("74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt",5419L,"252e8eaf60dfd891520759913dc8534393eebfa8d57192365f76f9229f294e9e",null),
        Pin("7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict",2230910L,"94c9a25bb359f733cd863c887d0112e7ae19a744b0333ef64b6a88e576428669",null),
        Pin("c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym",44566L,"771cc585a574fd35bd14f4ce6108edf1e0e512a8dbc810db7de4c1165ba9d0ef",null),
        Pin("cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict",4313907L,"5c7bbf3346ebd6dc57769b5cc805124215cb1bcc3b8174c4254e9e928c5d6094",null),
        Pin("dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt",3093097L,"7ea5c4c2c59cc780748b24d4ab60bd689779c4ac4ea7e27c0a8c3e20f300c0fa",null),
        Pin("model_config.yaml",8358L,"9577bfa4769981849feccd6a54d38425d81fff41ac16c282f60be97faf46ebe4",null)
    )

    private fun verifyFile(file:File,pin:Pin):Boolean {
        if(file.name!=pin.name)return false
        val path=file.toPath()
        val parent=path.parent?:return false
        if(!Files.isDirectory(parent,LinkOption.NOFOLLOW_LINKS)||
            !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)!=pin.bytes)return false
        val digest=MessageDigest.getInstance("SHA-256")
        var count=0L
        Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS).use{input->
            val buffer=ByteArray(65536)
            while(true){
                val n=input.read(buffer)
                if(n<0)break
                if(n.toLong()>pin.bytes-count)return false
                digest.update(buffer,0,n)
                count+=n
            }
        }
        return count==pin.bytes && digest.digest().joinToString(""){String.format(Locale.ROOT,"%02x",it.toInt() and 255)}==pin.sha256
    }

    fun verify(paths:Paths):Boolean=try {
        val root=paths.tokenizer
        Files.isDirectory(root.toPath(),LinkOption.NOFOLLOW_LINKS) &&
            root.list()?.toSet()==tokenizer.map{it.name}.toSet() &&
            verifyFile(paths.model,tts) && verifyFile(paths.codec,codec) &&
            tokenizer.all{verifyFile(File(root,it.name),it)}
    }catch(_:Exception){false}
}

internal object ReaderNeuralMagpieInventory {
    data class Variant(val speaker:Int,val language:String) {
        val id:String get()="magpie:$speaker:$language"
    }
    val variants=listOf(
        Variant(0,"es"),
        Variant(1,"en"),
        Variant(2,"de"),
        Variant(3,"fr"),
        Variant(4,"it"),
        Variant(3,"ko"),
        Variant(4,"hi"),
        Variant(1,"vi"),
        Variant(4,"es"),
        Variant(0,"pt-BR"),
        Variant(0,"ar-MSA"),
        Variant(0,"ar-AE"),
        Variant(0,"ar-SA")
    )
}

/** Compiled only inside the isolated JNI diagnostic project, not the existing
 * Android application's development or release source set. */
internal object ReaderNeuralMagpieNative {
    init { System.loadLibrary("tiflo_magpie_jni") }
    fun interface Cancellation { fun isCancelled():Boolean }
    external fun createNative(model:ByteArray,codec:ByteArray,tokenizer:ByteArray):Long
    external fun renderNative(handle:Long,text:ByteArray,language:ByteArray,speaker:Int,cancellation:Cancellation):ByteArray?
    external fun closeNative(handle:Long):Boolean
}

/** Single serialized native owner. The lease-aware caller retains its verified
 * model lease until close successfully releases the native session. */
internal class ReaderNeuralMagpieEngine private constructor() {
    sealed class Open {
        data class Ready(val engine:ReaderNeuralMagpieEngine):Open()
        data class CleanFailure(val error:Throwable):Open()
        data class PartialFailure(val engine:ReaderNeuralMagpieEngine,val error:Throwable):Open()
    }
    private var handle=0L
    private var rendering=false
    companion object {
        fun compatible(sdkInt:Int,abis:Set<String>):Boolean =
            sdkInt>=26 && abis.any{it=="arm64-v8a"||it=="x86_64"}

        private fun utf8(value:String):ByteArray {
            check(value.isNotEmpty() && '\u0000' !in value)
            return value.toByteArray(Charsets.UTF_8).also{check(it.toString(Charsets.UTF_8)==value)}
        }

        fun openRecoverable(paths:ReaderNeuralMagpieAssets.Paths):Open {
            val owner=ReaderNeuralMagpieEngine()
            return try {
                check(compatible(Build.VERSION.SDK_INT,Build.SUPPORTED_ABIS.toSet()))
                check(ReaderNeuralMagpieAssets.verify(paths)){"Magpie asset identity mismatch"}
                owner.handle=ReaderNeuralMagpieNative.createNative(utf8(paths.model.absolutePath),
                    utf8(paths.codec.absolutePath),utf8(paths.tokenizer.absolutePath))
                check(owner.handle>0L){"Native Magpie initialization failed"}
                Open.Ready(owner)
            }catch(error:Throwable){
                try{owner.close();Open.CleanFailure(error)}
                catch(cleanup:Throwable){
                    if(cleanup!==error)error.addSuppressed(cleanup)
                    Open.PartialFailure(owner,error)
                }
            }
        }
    }

    private fun checkCancellation(cancelled:()->Boolean) {
        if(cancelled())throw ReaderLocalPCM.Failure(ReaderLocalPCM.Reason.CANCELLED)
    }

    @Synchronized
    fun render(voice:ReaderNeuralMagpieInventory.Variant,text:String,cancelled:()->Boolean):ByteArray {
        check(handle>0L&&!rendering)
        check(voice in ReaderNeuralMagpieInventory.variants)
        require(text.isNotBlank()&&text.length<=120)
        checkCancellation(cancelled)
        rendering=true
        try {
            val packet=ReaderNeuralMagpieNative.renderNative(handle,utf8(text),utf8(voice.language),
                voice.speaker,ReaderNeuralMagpieNative.Cancellation{cancelled()})
            checkCancellation(cancelled)
            checkNotNull(packet){"Magpie synthesis failed; no PCM published"}
            require(packet.size in 6..(22_050*30*2+4) && (packet.size-4)%2==0)
            var rate=0
            for(i in 0..3)rate=rate or ((packet[i].toInt() and 255) shl (8*i))
            val wav=ReaderNeuralMagpiePcm.toReaderWav(packet.copyOfRange(4,packet.size),rate,cancelled)
            checkCancellation(cancelled)
            return wav
        }finally{rendering=false}
    }

    @Synchronized
    fun close() {
        check(!rendering){"Magpie session still rendering"}
        if(handle!=0L){
            check(ReaderNeuralMagpieNative.closeNative(handle)){"Magpie session cleanup failed"}
            handle=0L
        }
    }
}
