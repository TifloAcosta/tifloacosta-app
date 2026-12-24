package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class ReaderNeuralMagpiePcmTest {
    private fun encode(samples:ShortArray):ByteArray=ByteArray(samples.size*2).also{bytes->
        samples.forEachIndexed{i,v->
            bytes[2*i]=(v.toInt() and 255).toByte()
            bytes[2*i+1]=((v.toInt() ushr 8) and 255).toByte()
        }
    }
    private fun sample(wav:ByteArray,i:Int):Int =
        ((wav[44+2*i].toInt() and 255) or ((wav[45+2*i].toInt() and 255) shl 8)).toShort().toInt()

    @Test fun exactNativeRateConvertsToCanonicalReaderDurationAndSignedSamples() {
        val samples=ShortArray(22_050){i->if(i<11_025)16_384.toShort() else (-16_384).toShort()}
        val wav=ReaderNeuralMagpiePcm.toReaderWav(encode(samples),22_050){false}
        assertEquals(24_000,ReaderNeuralAudioContract.validate(wav)?.frames)
        assertTrue(sample(wav,1000) in 16_200..16_500)
        assertTrue(sample(wav,20_000) in -16_500..-16_200)
    }

    @Test fun rejectsWrongRateEmptyOddSilenceAndOversizedInput() {
        val good=encode(shortArrayOf(1234,-1234))
        for((bytes,rate) in listOf(
            good to 24_000,ByteArray(0) to 22_050,byteArrayOf(1,2,3) to 22_050,
            ByteArray(10) to 22_050,ByteArray(22_050*30*2+2) to 22_050
        )) assertTrue(runCatching{ReaderNeuralMagpiePcm.toReaderWav(bytes,rate){false}}.isFailure)
    }

    @Test fun cancellationAlwaysPreventsPublishingAClip() {
        val pcm=encode(ShortArray(22_050){1234})
        assertTrue(runCatching{
            ReaderNeuralMagpiePcm.toReaderWav(pcm,22_050){true}
        }.exceptionOrNull() is ReaderLocalPCM.Failure)
        var checks=0
        assertTrue(runCatching{
            ReaderNeuralMagpiePcm.toReaderWav(pcm,22_050){++checks>40}
        }.exceptionOrNull() is ReaderLocalPCM.Failure)
    }
}
