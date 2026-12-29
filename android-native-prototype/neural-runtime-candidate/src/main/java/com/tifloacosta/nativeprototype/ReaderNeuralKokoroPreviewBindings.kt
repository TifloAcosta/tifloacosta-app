package com.tifloacosta.nativeprototype

/** Runtime routing for previously verified Kokoro corpus identities.
 * Only an independently approved manifest may yield adapter routes.
 * Does not produce approvals, fetch assets, or bypass a verified package lease. */
internal object ReaderNeuralKokoroPreviewBindings {
    enum class Frontend { SPANISH, NEURAL, LATIN, MANDARIN, JAPANESE }
    data class Route(val voice:String,val sid:Int,val frontend:Frontend)
    private data class Handle(val engine:ReaderNeuralSpanishAdapter.Engine,val sid:Int)

    fun routes(sdkInt:Int,supportedAbis:Set<String>,hasVerifiedJapaneseTokenizer:Boolean):List<Route> {
        if(sdkInt<26 || supportedAbis.none{it in setOf("arm64-v8a","armeabi-v7a","x86","x86_64")})return emptyList()
        return ReaderNeuralKokoroInventory.releaseEntries.mapNotNull{voice->
            val frontend=when {
                voice.locale=="es" -> Frontend.SPANISH
                ReaderNeuralKokoroInventory.neuralLanguage(voice.sid)!=null -> Frontend.NEURAL
                ReaderNeuralKokoroInventory.latinLanguage(voice.sid)!=null -> Frontend.LATIN
                sdkInt>=29 && ReaderNeuralKokoroInventory.chineseLanguage(voice.sid)!=null -> Frontend.MANDARIN
                hasVerifiedJapaneseTokenizer && ReaderNeuralKokoroInventory.japaneseLanguage(voice.sid)!=null -> Frontend.JAPANESE
                else -> null
            }
            frontend?.let{Route(voice.voice,voice.sid,it)}
        }
    }

    // Only the registry's independently checked manifest/package identity may call this.
    internal fun adapters(
        approved:Map<String,List<String>>,packageID:String,sdkInt:Int,supportedAbis:Set<String>,
        japaneseTokenizer:((String)->List<ReaderNeuralKokoroJapaneseFrontend.Token>)?
    ):List<ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>> {
        if(!packageID.matches(Regex("[a-f0-9]{64}")))return emptyList()
        return routes(sdkInt,supportedAbis,japaneseTokenizer!=null).mapNotNull{route->
            if(approved[route.voice]!=listOf(packageID))return@mapNotNull null
            val choice=ReaderNeuralReadingGate.Choice(route.voice,setOf(packageID))
            ReaderNeuralRuntimeOwner.Adapter<ReaderNeuralVoiceInstaller.ReadingAccess,Any>(
                runtime=ReaderNeuralReadingGate.Runtime(choice,setOf(ReaderNeuralReadingGate.Use.PREVIEW),true),
                fragmentLimit=120,
                open={access->
                    val root=access.directories[packageID]
                    if(root==null || access.directories.keys!=choice.packages) {
                        ReaderNeuralSession.OpenResult.FailedClean(IllegalStateException("Invalid package lease"))
                    } else {
                        val files=ReaderNeuralSpanishAdapter.ModelFiles(
                            java.io.File(root,"model_int8.onnx"),java.io.File(root,"voices.bin"),
                            java.io.File(root,"tokens.txt"),java.io.File(root,"g2p_encoder_int8.onnx"),
                            java.io.File(root,"g2p_decoder_int8.onnx"),java.io.File(root,"g2p_tokenizer.json"))
                        val outcome=when(route.frontend) {
                            Frontend.SPANISH -> ReaderNeuralKokoroEngine.open(files)
                            Frontend.NEURAL -> ReaderNeuralKokoroEngine.openDiagnostic(files)
                            Frontend.LATIN -> ReaderNeuralKokoroEngine.openLatinDiagnostic(files)
                            Frontend.MANDARIN -> ReaderNeuralKokoroEngine.openChineseDiagnostic(files)
                            Frontend.JAPANESE -> ReaderNeuralKokoroEngine.openJapaneseDiagnostic(files,checkNotNull(japaneseTokenizer))
                        }
                        when(outcome) {
                            is ReaderNeuralSpanishAdapter.Open.Ready -> ReaderNeuralSession.OpenResult.Opened(Handle(outcome.engine,route.sid))
                            is ReaderNeuralSpanishAdapter.Open.CleanFailure -> ReaderNeuralSession.OpenResult.FailedClean(outcome.error)
                            is ReaderNeuralSpanishAdapter.Open.PartialFailure -> ReaderNeuralSession.OpenResult.FailedPartial(Handle(outcome.engine,route.sid))
                        }
                    }
                },
                render={raw,text,cancelled->
                    val handle=raw as Handle
                    check(!cancelled())
                    val samples=handle.engine.render(text,handle.sid,cancelled)
                    val pcm=ReaderLocalPCM(1_440_044)
                    pcm.append(samples,cancelled)
                    pcm.finish(cancelled)
                },
                close={raw->(raw as Handle).engine.close()}
            )
        }
    }
}
