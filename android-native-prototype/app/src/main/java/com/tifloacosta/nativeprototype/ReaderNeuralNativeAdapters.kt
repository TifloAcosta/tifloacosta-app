package com.tifloacosta.nativeprototype

/** Compiled runtime registry. No downloaded executable, sample, preference or
 * server response can register an adapter. Entries require reviewed evidence. */
internal object ReaderNeuralNativeAdapters {
    interface DevelopmentProvider {
        fun adapters():List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>>
    }
    fun production():List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> =
        (ReaderNeuralApprovedManifest.bundledDevelopmentProvider() as? DevelopmentProvider)?.adapters().orEmpty()
}
