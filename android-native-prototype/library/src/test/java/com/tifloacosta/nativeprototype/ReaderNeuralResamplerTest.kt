package com.tifloacosta.nativeprototype

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class ReaderNeuralResamplerTest {
    private fun tone(rate: Int, hz: Double) = FloatArray(rate) { i -> sin(2 * PI * hz * i / rate).toFloat() }
    private fun middleRms(samples: FloatArray): Double {
        val slice = samples.copyOfRange(256, samples.size - 256)
        return sqrt(slice.sumOf { (it * it).toDouble() } / slice.size)
    }

    @Test fun supertonicConvertsToReaderPcmWithoutChangingDuration() {
        val samples = tone(44_100, 1_000.0)
        val output = ReaderNeuralResampler.toReaderRate(samples, 44_100) { false }
        assertEquals(24_000, output.size)
        assertTrue(middleRms(output) in 0.65..0.75)
        val pcm = ReaderLocalPCM(1_440_044)
        pcm.append(output) { false }
        assertEquals(24_000, ReaderNeuralAudioContract.validate(pcm.finish { false })?.frames)
    }

    @Test fun suppressesFrequenciesAboveReaderNyquistBeforeDownsampling() {
        val output = ReaderNeuralResampler.toReaderRate(tone(44_100, 17_000.0), 44_100) { false }
        assertTrue("High-frequency alias must be attenuated", middleRms(output) < 0.02)
    }

    @Test fun preservesCanonicalRateAndSupportsOtherValidRates() {
        val original = floatArrayOf(0.1f, 0.2f, -0.3f)
        assertSame(original, ReaderNeuralResampler.toReaderRate(original, 24_000) { false })
        assertEquals(24_000, ReaderNeuralResampler.toReaderRate(tone(16_000, 900.0), 16_000) { false }.size)
    }

    @Test fun rejectsInvalidInputAndStopsCancelledConversion() {
        assertTrue(runCatching { ReaderNeuralResampler.toReaderRate(floatArrayOf(Float.NaN), 44_100) { false } }.isFailure)
        assertTrue(runCatching { ReaderNeuralResampler.toReaderRate(floatArrayOf(0.1f), 1) { false } }.isFailure)
        assertTrue(runCatching { ReaderNeuralResampler.toReaderRate(FloatArray(44_100*30+1), 44_100) { false } }.isFailure)
        var calls = 0
        assertTrue(runCatching {
            ReaderNeuralResampler.toReaderRate(tone(44_100, 500.0), 44_100) { ++calls > 100 }
        }.exceptionOrNull() is ReaderLocalPCM.Failure)
    }
}
