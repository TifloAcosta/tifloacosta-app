package com.tifloacosta.nativeprototype

import android.os.Build

/** Compiled in the explicit integrated release candidate, not an approval provider.
 * Do not activate a voice because its model, native library or license exists.
 * The current adapters retain their independently tested PREVIEW-only scope.
 * Japanese and Magpie still require their respective runtime integrations.
 */
@androidx.annotation.Keep
internal class ReaderNeuralAndroid18RuntimeRegistry : ReaderNeuralNativeAdapters.PublicRuntimeProvider {
    override fun adapters(manifest:ReaderNeuralApprovedManifest.Compiled):List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> {
        if(manifest.voices.isEmpty() || Build.VERSION.SDK_INT<26)return emptyList()
        val abis=Build.SUPPORTED_ABIS.toSet()
        val kokoro=ReaderNeuralKokoroPackageSpec.exactPackageID(manifest)?.let { id ->
            ReaderNeuralKokoroPreviewBindings.adapters(manifest.voices,id,Build.VERSION.SDK_INT,abis,null)
        }.orEmpty()
        return kokoro + ReaderNeuralKittenPreviewBindings.adapters(manifest,Build.VERSION.SDK_INT,abis) +
            ReaderNeuralSupertonicPreviewBindings.adapters(manifest,Build.VERSION.SDK_INT,abis)
    }
}
