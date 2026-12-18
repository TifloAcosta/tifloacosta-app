package com.tifloacosta.nativeprototype

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Local, bounded mono PCM conversion for native neural engines whose output
 * rate differs from the TifloLector 24 kHz contract. A windowed-sinc low pass
 * avoids naive downsampling aliasing. No remote service or new dependency.
 */
internal object ReaderNeuralResampler {
    private const val outputRate = 24_000
    private const val radius = 24
    private const val phases = 256
    private const val maxOutputFrames = 720_000

    private fun cancellation(cancelled: () -> Boolean) {
        if (cancelled()) throw ReaderLocalPCM.Failure(ReaderLocalPCM.Reason.CANCELLED)
    }

    fun toReaderRate(samples: FloatArray, sourceRate: Int, cancelled: () -> Boolean): FloatArray {
        cancellation(cancelled)
        require(sourceRate in 8_000..96_000 && samples.size in 1..sourceRate * 30)
        for (i in samples.indices) {
            if (i % 1024 == 0) cancellation(cancelled)
            require(samples[i].isFinite())
        }
        if (sourceRate == outputRate) return samples
        val count = ((samples.size.toLong() * outputRate + sourceRate / 2) / sourceRate).toInt()
        require(count in 1..maxOutputFrames)
        val cutoff = 0.94 * min(1.0, outputRate.toDouble() / sourceRate)
        val size = radius * 2 + 1
        val bank = Array(phases) { phase ->
            cancellation(cancelled)
            val fraction = phase.toDouble() / phases
            val row = DoubleArray(size) { tap ->
                val x = tap - radius - fraction
                if (abs(x) > radius) 0.0 else {
                    val sinc = if (abs(x) < 1e-10) cutoff else sin(PI * cutoff * x) / (PI * x)
                    val window = 0.42 + 0.5 * cos(PI * x / radius) + 0.08 * cos(2 * PI * x / radius)
                    sinc * window
                }
            }
            val sum = row.sum()
            require(sum.isFinite() && abs(sum) > 1e-12)
            row.map { it / sum }.toDoubleArray()
        }
        val converted = FloatArray(count)
        for (i in converted.indices) {
            if (i % 256 == 0) cancellation(cancelled)
            val position = i.toLong() * sourceRate
            val center = (position / outputRate).toInt()
            val phase = ((position % outputRate) * phases / outputRate).toInt()
            val coefficients = bank[phase]
            var sum = 0.0
            for (tap in coefficients.indices) {
                val index = (center + tap - radius).coerceIn(0, samples.lastIndex)
                sum += samples[index] * coefficients[tap]
            }
            require(sum.isFinite())
            converted[i] = sum.toFloat()
        }
        cancellation(cancelled)
        return converted
    }
}
