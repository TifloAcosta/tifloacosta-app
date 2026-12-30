package com.tifloacosta.nativeprototype

/** Compiled runtime registry. No downloaded executable, sample, preference or
 * server response can register an adapter. Entries require reviewed evidence. */
internal object ReaderNeuralNativeAdapters {
    interface DevelopmentProvider {
        fun adapters():List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>>
    }
    interface PublicRuntimeProvider {
        fun adapters(manifest:ReaderNeuralApprovedManifest.Compiled):List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>>
    }
    private fun bundledPublicRuntime():PublicRuntimeProvider? = try {
        Class.forName("com.tifloacosta.nativeprototype.ReaderNeuralAndroid18RuntimeRegistry",
            false,ReaderNeuralNativeAdapters::class.java.classLoader)
            .getDeclaredConstructor().newInstance() as? PublicRuntimeProvider
    } catch(_:ReflectiveOperationException){null} catch(_:SecurityException){null} catch(_:LinkageError){null}
    fun public18RuntimeBundled():Boolean = bundledPublicRuntime()!=null
    fun production():List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> {
        val development=ReaderNeuralApprovedManifest.bundledDevelopmentProvider() as? DevelopmentProvider
        if(!public18RuntimeBundled()&&development!=null)return development.adapters()
        val manifest=ReaderNeuralApprovedManifest.production()
        if(manifest.voices.isEmpty())return emptyList()
        return bundledPublicRuntime()?.adapters(manifest).orEmpty()
    }
}
