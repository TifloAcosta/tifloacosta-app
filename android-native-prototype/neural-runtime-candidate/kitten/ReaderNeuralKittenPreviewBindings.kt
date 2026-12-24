package com.tifloacosta.nativeprototype

/** Isolated Kitten preview candidate only. Not registered in the reader or
 * packaged in the existing development/release Gradle source sets.
 * The approved manifest must be independently reviewed; pinned files alone
 * are never license, installation, reading or distribution approval.
 */
internal object ReaderNeuralKittenPreviewBindings {
    private data class Handle(val engine:ReaderNeuralKittenEngine,val voice:String)
    val ids=ReaderNeuralKittenAssets.hashes.keys.map{"kitten-pico-es:$it:es"}

    internal fun exactPackageID(manifest:ReaderNeuralApprovedManifest.Compiled):String? {
        val expected=ReaderNeuralKittenAssets.files
        val matching=manifest.packages.filter{(id,pins)->
            id.matches(Regex("[a-f0-9]{64}")) && pins.size==expected.size &&
                pins.sortedBy{it.artifact.name}==expected.sortedBy{it.name}.map{
                    ReaderNeuralCheckpoint.Pin(id,it.source,ReaderNeuralModelVerifier.Artifact(it.name,it.bytes,it.sha256))
                }
        }.keys
        // Do not infer the license, fabricate an approval or silently choose between packages.
        return matching.singleOrNull()
    }

    fun adapters(manifest:ReaderNeuralApprovedManifest.Compiled,sdkInt:Int,
                 supportedAbis:Set<String>):List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> {
        if(sdkInt<26 || supportedAbis.none{it in setOf("arm64-v8a","armeabi-v7a","x86","x86_64")})return emptyList()
        val packageID=exactPackageID(manifest)?:return emptyList()
        return ReaderNeuralKittenAssets.hashes.keys.mapNotNull{voice->
            val id="kitten-pico-es:$voice:es"
            if(manifest.voices[id]!=listOf(packageID))return@mapNotNull null
            val choice=ReaderNeuralReadingGate.Choice(id,setOf(packageID))
            ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>(
                runtime=ReaderNeuralReadingGate.Runtime(choice,setOf(ReaderNeuralReadingGate.Use.PREVIEW),true),
                fragmentLimit=120,
                open={access->
                    val root=access.directories[packageID]
                    if(root==null || access.directories.keys!=choice.packages) {
                        ReaderNeuralSession.OpenResult.FailedClean(IllegalStateException("Invalid package lease"))
                    } else when(val result=ReaderNeuralKittenEngine.openRecoverable(root)) {
                        is ReaderNeuralKittenEngine.Open.Ready -> ReaderNeuralSession.OpenResult.Opened(Handle(result.engine,voice))
                        is ReaderNeuralKittenEngine.Open.CleanFailure -> ReaderNeuralSession.OpenResult.FailedClean(result.error)
                        is ReaderNeuralKittenEngine.Open.PartialFailure -> ReaderNeuralSession.OpenResult.FailedPartial(Handle(result.engine,voice))
                    }
                },
                render={raw,text,cancelled->
                    val handle=raw as Handle
                    check(!cancelled())
                    val samples=handle.engine.render(handle.voice,text,cancelled)
                    val pcm=ReaderLocalPCM(1_440_044)
                    pcm.append(samples,cancelled)
                    pcm.finish(cancelled)
                },
                close={raw->(raw as Handle).engine.close()}
            )
        }
    }
}
