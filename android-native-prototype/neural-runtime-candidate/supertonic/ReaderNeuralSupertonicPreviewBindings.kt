package com.tifloacosta.nativeprototype

/** Isolated preview candidate for the 19 Supertonic corpus identities.
 * Not included in the existing development registry or release Gradle source set.
 * Package identity is not license assent or approval: caller must supply an
 * independently reviewed compiled manifest and an installer-verified lease.
 */
internal object ReaderNeuralSupertonicPreviewBindings {
    private data class Handle(val engine:ReaderNeuralSupertonicEngine,
                              val variant:ReaderNeuralSupertonicSpec.Variant)

    internal fun exactPackage():ReaderNeuralApprovedManifest.Package =
        ReaderNeuralApprovedManifest.Package(ReaderNeuralSupertonicSpec.files.map{pin->
            ReaderNeuralApprovedManifest.DataFile(pin.source,pin.artifact,
                ReaderNeuralSupertonicSpec.licenseName,ReaderNeuralSupertonicSpec.licenseSHA256)
        })

    internal fun exactPackageID(manifest:ReaderNeuralApprovedManifest.Compiled):String? {
        val pinned=exactPackage()
        val expectedID=ReaderNeuralApprovedManifest.packageID(pinned)?:return null
        val expected=pinned.files.sortedBy{it.artifact.name}.map{
            ReaderNeuralCheckpoint.Pin(expectedID,it.source,it.artifact)
        }
        val actual=manifest.packages[expectedID]?:return null
        if(actual.sortedBy{it.artifact.name}!=expected)return null
        return expectedID
    }

    fun adapters(manifest:ReaderNeuralApprovedManifest.Compiled,sdkInt:Int,
                 supportedAbis:Set<String>):List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> {
        if(sdkInt<26 || supportedAbis.none{it in setOf("arm64-v8a","armeabi-v7a","x86","x86_64")})return emptyList()
        val packageID=exactPackageID(manifest)?:return emptyList()
        return ReaderNeuralSupertonicSpec.variants.mapNotNull{voice->
            if(manifest.voices[voice.id]!=listOf(packageID))return@mapNotNull null
            val choice=ReaderNeuralReadingGate.Choice(voice.id,setOf(packageID))
            ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>(
                runtime=ReaderNeuralReadingGate.Runtime(choice,setOf(ReaderNeuralReadingGate.Use.PREVIEW),true),
                fragmentLimit=120,
                open={access->
                    val root=access.directories[packageID]
                    if(root==null || access.directories.keys!=choice.packages) {
                        ReaderNeuralSession.OpenResult.FailedClean(IllegalStateException("Invalid package lease"))
                    } else when(val result=ReaderNeuralSupertonicEngine.openRecoverable(root)) {
                        is ReaderNeuralSupertonicEngine.Open.Ready -> ReaderNeuralSession.OpenResult.Opened(Handle(result.engine,voice))
                        is ReaderNeuralSupertonicEngine.Open.CleanFailure -> ReaderNeuralSession.OpenResult.FailedClean(result.error)
                        is ReaderNeuralSupertonicEngine.Open.PartialFailure -> ReaderNeuralSession.OpenResult.FailedPartial(Handle(result.engine,voice))
                    }
                },
                render={raw,text,cancelled->
                    val handle=raw as Handle
                    check(!cancelled())
                    handle.engine.render(handle.variant,text,cancelled).wav
                },
                close={raw->(raw as Handle).engine.close()}
            )
        }
    }
}
