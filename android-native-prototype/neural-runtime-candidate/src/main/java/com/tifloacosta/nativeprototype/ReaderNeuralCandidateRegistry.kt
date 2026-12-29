package com.tifloacosta.nativeprototype

import android.os.Build

/** Debug-only compiled provider, never derived from downloaded metadata.
 * Exact six-file model identity must match the independent approval manifest.
 * No placeholder license or reading evidence; no unapproved voice is exposed. */
@androidx.annotation.Keep
internal class ReaderNeuralCandidateRegistry : ReaderNeuralApprovedManifest.DevelopmentProvider,
    ReaderNeuralNativeAdapters.DevelopmentProvider {
    // Evidence identifiers hash factual internal-test records; they are NOT
    // distribution or full reading-quality approval.
    private fun evidence(record:String)=java.security.MessageDigest.getInstance("SHA-256")
        .digest(record.toByteArray(Charsets.UTF_8)).joinToString(""){ "%02x".format(it.toInt() and 255) }
    internal fun exactKokoroPackage()=ReaderNeuralKokoroPackageSpec.exactKokoroPackage()
    override fun developmentApprovals():List<ReaderNeuralApprovedManifest.Approval> {
        if(Build.VERSION.SDK_INT<26 || Build.SUPPORTED_ABIS.none{it in setOf("arm64-v8a","armeabi-v7a","x86","x86_64")})return emptyList()
        val pkg=exactKokoroPackage()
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
        val packageID=exactPackageID(manifest)?:return emptyList()
        return ReaderNeuralSpanishAdapter.adapters(approved,packageID,{true},ReaderNeuralKokoroEngine::open)
    }
    internal fun exactPackageID(manifest:ReaderNeuralApprovedManifest.Compiled)=ReaderNeuralKokoroPackageSpec.exactPackageID(manifest)
    /**
     * Isolated candidate only: the existing registry entry points above do NOT call this.
     * An independent manifest with the exact installed package is still mandatory.
     * Preview only; reading, export, DAISY and physical-device approval are separate gates.
     * A Japanese tokenizer may only be supplied by separately verified compiled code.
     */
    internal fun candidatePreviewBindings(
        manifest:ReaderNeuralApprovedManifest.Compiled,
        sdkInt:Int,
        supportedAbis:Set<String>,
        japaneseTokenizer:((String)->List<ReaderNeuralKokoroJapaneseFrontend.Token>)?=null
    ):List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> {
        val packageID=exactPackageID(manifest)?:return emptyList()
        return ReaderNeuralKokoroPreviewBindings.adapters(manifest.voices,packageID,sdkInt,supportedAbis,japaneseTokenizer)
    }
}
