package com.tifloacosta.nativeprototype

import android.os.Build
import androidx.annotation.RequiresApi
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import java.io.File

/**
 * Isolated, debug-only Supertonic candidate. This is intentionally NOT registered in
 * ReaderNeuralCandidateRegistry or any production approval manifest.
 * Diagnostic opens only exact, independently verified model DATA.
 */
@RequiresApi(26)
internal class ReaderNeuralSupertonicEngine private constructor(private var engine: OfflineTts?) {
    data class Rendered(val wav: ByteArray, val nativeRate: Int, val nativeFrames: Int)
    /** Partial native state must remain owned until close succeeds. */
    sealed class Open {
        data class Ready(val engine:ReaderNeuralSupertonicEngine):Open()
        data class CleanFailure(val error:Throwable):Open()
        data class PartialFailure(val engine:ReaderNeuralSupertonicEngine,val error:Throwable):Open()
    }
    companion object {
        fun openRecoverable(root:File):Open {
            val owner=ReaderNeuralSupertonicEngine(null)
            return try {
                require(Build.VERSION.SDK_INT >= 26)
                require(ReaderNeuralModelVerifier.verify(root, ReaderNeuralSupertonicSpec.files.map { it.artifact }))
                fun file(name: String) = File(root, name).path
                val config = OfflineTtsSupertonicModelConfig(
                    durationPredictor = file("duration_predictor_int8.onnx"),
                    textEncoder = file("text_encoder_int8.onnx"),
                    vectorEstimator = file("vector_estimator_int8.onnx"),
                    vocoder = file("vocoder_int8.onnx"),
                    ttsJson = file("tts.json"),
                    unicodeIndexer = file("unicode_indexer.bin"),
                    voiceStyle = file("voice.bin")
                )
                val runtime = OfflineTts(config = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(supertonic = config, numThreads = 2, provider = "cpu")
                ))
                owner.engine=runtime
                check(runtime.numSpeakers() >= 10)
                check(runtime.sampleRate() == 44_100)
                Open.Ready(owner)
            } catch(error:Throwable) {
                try { owner.close(); Open.CleanFailure(error) }
                catch(cleanup:Throwable) {
                    if(cleanup!==error)error.addSuppressed(cleanup)
                    Open.PartialFailure(owner,error)
                }
            }
        }
        // Historic isolated probe API remains unchanged. The lease-aware caller
        // uses openRecoverable() so a failed cleanup cannot release a lease.
        fun openDiagnostic(root:File):ReaderNeuralSupertonicEngine = when(val result=openRecoverable(root)) {
            is Open.Ready -> result.engine
            is Open.CleanFailure -> throw result.error
            is Open.PartialFailure -> {
                try { result.engine.close() }
                catch(cleanup:Throwable) { if(cleanup!==result.error)result.error.addSuppressed(cleanup) }
                throw result.error
            }
        }
    }

    @Synchronized
    fun render(variant: ReaderNeuralSupertonicSpec.Variant, text: String, cancelled: () -> Boolean): Rendered {
        require(variant in ReaderNeuralSupertonicSpec.variants)
        require(text.isNotBlank() && text.length <= 1_200)
        if (cancelled()) throw ReaderLocalPCM.Failure(ReaderLocalPCM.Reason.CANCELLED)
        val runtime = checkNotNull(engine)
        val config = GenerationConfig(sid = variant.speaker, numSteps = 5, extra = mapOf("lang" to variant.language))
        val audio = runtime.generateWithConfigAndCallback(text, config) { if (cancelled()) 0 else 1 }
        if (cancelled()) throw ReaderLocalPCM.Failure(ReaderLocalPCM.Reason.CANCELLED)
        require(audio.sampleRate == 44_100 && audio.samples.size in audio.sampleRate / 10..audio.sampleRate * 30)
        require(audio.samples.all { it.isFinite() })
        require(audio.samples.any { kotlin.math.abs(it) > 0.0001f })
        val samples = ReaderNeuralResampler.toReaderRate(audio.samples, audio.sampleRate, cancelled)
        val pcm = ReaderLocalPCM(1_440_044)
        pcm.append(samples, cancelled)
        val wav = pcm.finish(cancelled)
        require(ReaderNeuralAudioContract.validate(wav) != null)
        return Rendered(wav, audio.sampleRate, audio.samples.size)
    }

    @Synchronized
    fun close() {
        engine?.release()
        engine = null
    }
}
