package com.tifloacosta.nativeprototype

/** Canonical PCM boundary for the pinned Magpie diagnostic model (22,050 Hz).
 * This pure conversion is not a native binding, model loader or registration.
 * It rejects malformed, silent, oversized, cancelled or unexpected-rate output
 * instead of presenting it as successful local reader speech.
 */
internal object ReaderNeuralMagpiePcm {
    const val nativeRate=22_050
    private const val maxNativeBytes=nativeRate*30*2

    private fun checkCancellation(cancelled:()->Boolean) {
        if(cancelled())throw ReaderLocalPCM.Failure(ReaderLocalPCM.Reason.CANCELLED)
    }

    /** Input is borrowed PCM16LE copied out of the verified native session.
     * Output is the existing reader contract: mono PCM16LE WAV at 24 kHz. */
    fun toReaderWav(pcm:ByteArray,sampleRate:Int,cancelled:()->Boolean):ByteArray {
        checkCancellation(cancelled)
        require(sampleRate==nativeRate){"Unexpected Magpie sample rate"}
        require(pcm.size in 2..maxNativeBytes && pcm.size%2==0){"Invalid Magpie PCM length"}
        val samples=FloatArray(pcm.size/2)
        var nonSilent=false
        for(i in samples.indices) {
            if(i%1024==0)checkCancellation(cancelled)
            val word=(pcm[2*i].toInt() and 255) or ((pcm[2*i+1].toInt() and 255) shl 8)
            val signed=word.toShort().toInt()
            if(signed!=0)nonSilent=true
            samples[i]=signed/32768f
        }
        require(nonSilent){"Silent Magpie output"}
        val converted=ReaderNeuralResampler.toReaderRate(samples,sampleRate,cancelled)
        val output=ReaderLocalPCM(1_440_044)
        output.append(converted,cancelled)
        val wav=output.finish(cancelled)
        checkCancellation(cancelled)
        checkNotNull(ReaderNeuralAudioContract.validate(wav)){"Invalid canonical Magpie WAV"}
        return wav
    }
}
