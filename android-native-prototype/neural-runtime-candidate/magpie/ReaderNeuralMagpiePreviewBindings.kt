package com.tifloacosta.nativeprototype

import java.io.File
import java.net.URI

/** Isolated preview bindings. No registered provider calls these functions.
 * No distribution permission or license assent is inferred from exact file pins.
 * The current Android installer cannot prepare the tokenizer from its raw TAR;
 * an independently reviewed source/installer solution is still mandatory.
 */
internal object ReaderNeuralMagpiePreviewBindings {
    data class Packages(val tts:String,val codec:String,val tokenizer:String) {
        val all:Set<String> get()=setOf(tts,codec,tokenizer)
    }
    // The pinned codec repository has dots in a non-terminal path segment.
    // Compare the two immutable source strings exactly; this diagnostic performs
    // no downloads and does not relax the general installer URL policy.
    private fun exactRole(manifest:ReaderNeuralApprovedManifest.Compiled,
                          expected:List<ReaderNeuralMagpieAssets.Pin>):String? {
        val byName=expected.associateBy{it.name}
        return manifest.packages.filter{(id,pins)->
            id.matches(Regex("[a-f0-9]{64}")) && pins.size==expected.size &&
                pins.map{it.artifact.name}.toSet()==byName.keys && pins.all{actual->
                    val pin=byName[actual.artifact.name]
                    pin!=null && actual.version==id && actual.artifact.bytes==pin.bytes &&
                        actual.artifact.sha256==pin.sha256 &&
                        (if(pin.source!=null)actual.source==pin.source
                        else ReaderNeuralTransferPolicy.validSource(actual.source) &&
                            URI(actual.source).path.substringAfterLast('/')==pin.name)
                }
        }.keys.singleOrNull()
    }

    fun exactPackages(manifest:ReaderNeuralApprovedManifest.Compiled):Packages? {
        val result=Packages(
            exactRole(manifest,listOf(ReaderNeuralMagpieAssets.tts))?:return null,
            exactRole(manifest,listOf(ReaderNeuralMagpieAssets.codec))?:return null,
            exactRole(manifest,ReaderNeuralMagpieAssets.tokenizer)?:return null)
        return result.takeIf{it.all.size==3}
    }

    private data class Handle(val engine:ReaderNeuralMagpieEngine,val voice:ReaderNeuralMagpieInventory.Variant)

    fun adapters(manifest:ReaderNeuralApprovedManifest.Compiled,sdkInt:Int,supportedAbis:Set<String>,
                 diagnosticPreviewAllowed:Boolean=false):List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> {
        // Explicit diagnostic opt-in only, not a physical-device performance certification.
        if(!diagnosticPreviewAllowed || !ReaderNeuralMagpieEngine.compatible(sdkInt,supportedAbis))return emptyList()
        val p=exactPackages(manifest)?:return emptyList()
        return ReaderNeuralMagpieInventory.variants.mapNotNull{voice->
            val approved=manifest.voices[voice.id]
            if(approved==null||approved.size!=3||approved.toSet()!=p.all)return@mapNotNull null
            val choice=ReaderNeuralReadingGate.Choice(voice.id,p.all)
            ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>(
                runtime=ReaderNeuralReadingGate.Runtime(choice,setOf(ReaderNeuralReadingGate.Use.PREVIEW),true),
                fragmentLimit=120,
                open={access->
                    val dirs=access.directories
                    if(dirs.keys!=choice.packages) {
                        ReaderNeuralSession.OpenResult.FailedClean(IllegalStateException("Invalid package lease"))
                    } else {
                        val paths=ReaderNeuralMagpieAssets.Paths(
                            File(dirs.getValue(p.tts),ReaderNeuralMagpieAssets.tts.name),
                            File(dirs.getValue(p.codec),ReaderNeuralMagpieAssets.codec.name),dirs.getValue(p.tokenizer))
                        when(val result=ReaderNeuralMagpieEngine.openRecoverable(paths)){
                            is ReaderNeuralMagpieEngine.Open.Ready -> ReaderNeuralSession.OpenResult.Opened(Handle(result.engine,voice))
                            is ReaderNeuralMagpieEngine.Open.CleanFailure -> ReaderNeuralSession.OpenResult.FailedClean(result.error)
                            is ReaderNeuralMagpieEngine.Open.PartialFailure -> ReaderNeuralSession.OpenResult.FailedPartial(Handle(result.engine,voice))
                        }
                    }
                },
                render={raw,text,cancelled->val handle=raw as Handle;handle.engine.render(handle.voice,text,cancelled)},
                close={raw->(raw as Handle).engine.close()}
            )
        }
    }
}
