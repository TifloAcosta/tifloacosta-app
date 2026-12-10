package com.tifloacosta.nativeprototype

import android.os.Build

/** Debug-only compiled provider, never derived from downloaded metadata.
 * Exact six-file model identity must match the independent approval manifest.
 * No placeholder license or reading evidence; no unapproved voice is exposed. */
@androidx.annotation.Keep
internal class ReaderNeuralCandidateRegistry : ReaderNeuralApprovedManifest.DevelopmentProvider,
    ReaderNeuralNativeAdapters.DevelopmentProvider {
    private data class Pin(val bytes:Long,val sha:String,val source:String)
    private val exact=mapOf(
        "model_int8.onnx" to Pin(114202993L,"75635ea3b85a32d00094dcdd61a258aba87c160f7c264c304a7b3ae9d734195e","https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/model.int8.onnx"),
        "voices.bin" to Pin(28200960L,"1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29","https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/voices.bin"),
        "tokens.txt" to Pin(687L,"6ebb6bb288f20f3ae8d004d3c2ca27697da27c037d75e81a60e2a6a663f95425","https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/tokens.txt"),
        "g2p_encoder_int8.onnx" to Pin(7442863L,"096c71ce8373bd6d4c364b9fb2b20d8bad069fe3377e8753bd0fe15547d4be7d","https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/onnx/g2p_encoder_int8.onnx"),
        "g2p_decoder_int8.onnx" to Pin(8760593L,"c49ed6acd4df71eb97cd9c85c91bdb9eb8b2dfbc603c3ce76773e8177b089b1f","https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/onnx/g2p_decoder_int8.onnx"),
        "g2p_tokenizer.json" to Pin(56791L,"c91cf2b63537edbcd03a45bb27dc5be86ca8f870b972870e791655d9d947f124","https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/g2p_tokenizer.json"))
    // Evidence identifiers hash factual internal-test records; they are NOT
    // distribution or full reading-quality approval.
    private fun evidence(record:String)=java.security.MessageDigest.getInstance("SHA-256")
        .digest(record.toByteArray(Charsets.UTF_8)).joinToString(""){ "%02x".format(it.toInt() and 255) }
    override fun developmentApprovals():List<ReaderNeuralApprovedManifest.Approval> {
        if(Build.VERSION.SDK_INT<26 || Build.SUPPORTED_ABIS.none{it in setOf("arm64-v8a","armeabi-v7a","x86","x86_64")})return emptyList()
        val files=exact.map{(name,pin)->
            val license=if(name.startsWith("g2p_"))"c453c7b25c9128700edbf46d323dcd6945cafdc2f74e24bf006171627dd5ebf7"
                else "cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30"
            ReaderNeuralApprovedManifest.DataFile(pin.source,ReaderNeuralModelVerifier.Artifact(name,pin.bytes,pin.sha),"Apache-2.0",license)
        }
        val pkg=ReaderNeuralApprovedManifest.Package(files)
        return ReaderNeuralSpanishAdapter.variants.map{variant->
            ReaderNeuralApprovedManifest.Approval(variant.voice,listOf(pkg),
                evidence("Internal development only; Sherpa 2.0.4 and ORT 1.28.2: Android 48582750759 job149280706203 SUCCESS; iOS 48572033447 job149242361275 produced twelve valid clips, test deletion expectation corrected; latest iOS test pending. No production certification."),
                evidence("Internal development only; four Spanish phrases and three voices, Android normalization/cancellation/recovery verified 48582750759; iOS combined 48558656242 SUCCESS. General reading fidelity and current iOS normalization verification remain pending. No production certification."),
                evidence("Internal development only; 48558751828 seven verified artifacts and four resumed transfers; 48563625907 exact runtime archive inventory; docs/reader-neural-kokoro-attributions.md. Public distribution not approved; full notices and dependency review required."),true,true)
        }
    }
    override fun adapters():List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> {
        if(Build.VERSION.SDK_INT<26 || Build.SUPPORTED_ABIS.none{it in setOf("arm64-v8a","armeabi-v7a","x86","x86_64")})return emptyList()
        val manifest=ReaderNeuralApprovedManifest.production()
        val approved=manifest.voices.mapValues{it.value.toSet()}
        val matches=manifest.packages.filter{(id,pins)->
            pins.size==exact.size && pins.map{it.artifact.name}.toSet()==exact.keys &&
                pins.all{p->p.version==id && exact[p.artifact.name]==Pin(p.artifact.bytes,p.artifact.sha256,p.source)}
        }.keys
        if(matches.size!=1)return emptyList()
        return ReaderNeuralSpanishAdapter.adapters(approved,matches.single(),{true},ReaderNeuralKokoroEngine::open)
    }
}
