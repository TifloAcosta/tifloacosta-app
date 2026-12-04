package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import android.media.MediaExtractor
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.AudioFormat
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder

/** Native Chromaprint ABI. No substitute hash is accepted as an acoustic fingerprint. */
internal class NativeChromaprint(context: Context) : NativeAcousticFingerprinter {
    private val app = context.applicationContext

    internal interface Api : Library {
        fun chromaprint_new(algorithm: Int): Pointer?
        fun chromaprint_free(ctx: Pointer)
        fun chromaprint_start(ctx: Pointer, rate: Int, channels: Int): Int
        fun chromaprint_feed(ctx: Pointer, samples: ShortArray, size: Int): Int
        fun chromaprint_finish(ctx: Pointer): Int
        fun chromaprint_get_fingerprint(ctx: Pointer, fingerprint: PointerByReference): Int
        fun chromaprint_dealloc(value: Pointer)
    }

    override suspend fun fingerprint(uri: Uri): NativeAcousticFingerprint = withContext(Dispatchers.IO) {
        require(uri.scheme == "content" || uri.scheme == "file")
        val api = library ?: error("Chromaprint unavailable")
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var ctx: Pointer? = null
        try {
            extractor.setDataSource(app, uri, null)
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("No audio track")
            val format = extractor.getTrackFormat(index)
            val duration = format.getLong(MediaFormat.KEY_DURATION) / 1000000L
            require(duration in 1..Int.MAX_VALUE.toLong())
            extractor.selectTrack(index)
            val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            decoder = codec
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            codec.configure(format, null, null, 0)
            codec.start()
            val handle = requireNotNull(api.chromaprint_new(1))
            ctx = handle
            var started = false
            var inputEnded = false
            var outputEnded = false
            var rate = 0
            var channels = 0
            var samplesFed = 0L
            val info = MediaCodec.BufferInfo()
            var idle = 0
            while (!outputEnded) {
                ensureActive()
                var progress = false
                if (!inputEnded) {
                    val slot = codec.dequeueInputBuffer(10000)
                    if (slot >= 0) {
                        val input = requireNotNull(codec.getInputBuffer(slot))
                        input.clear()
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0 || extractor.sampleTime >= 120000000L) {
                            codec.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            codec.queueInputBuffer(slot, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                        progress = true
                    }
                }
                val out = codec.dequeueOutputBuffer(info, 10000)
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val actual = codec.outputFormat
                    val nextRate = actual.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val nextChannels = actual.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    require(nextRate > 0 && nextChannels in 1..2)
                    require(!actual.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
                        actual.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
                    if (started) require(nextRate == rate && nextChannels == channels)
                    else {
                        rate = nextRate
                        channels = nextChannels
                        check(api.chromaprint_start(handle, rate, channels) == 1)
                        started = true
                    }
                    progress = true
                } else if (out >= 0) {
                    try {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            check(started)
                            val buffer = requireNotNull(codec.getOutputBuffer(out)).duplicate().order(ByteOrder.nativeOrder())
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val pcm = buffer.slice().order(ByteOrder.nativeOrder()).asShortBuffer()
                            val remaining = (rate.toLong() * channels * 120 - samplesFed).coerceAtLeast(0)
                            val count = minOf(pcm.remaining().toLong(), remaining).toInt().let { it - it % channels }
                            if (count > 0) {
                                val samples = ShortArray(count)
                                pcm.get(samples)
                                check(api.chromaprint_feed(handle, samples, count) == 1)
                                samplesFed += count
                            }
                            if (samplesFed >= rate.toLong() * channels * 120) outputEnded = true
                        }
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputEnded = true
                    } finally { codec.releaseOutputBuffer(out, false) }
                    progress = true
                }
                idle = if (progress) 0 else idle + 1
                check(idle < 1500) { "Audio decoder timed out" }
            }
            ensureActive()
            check(started && samplesFed > 0 && api.chromaprint_finish(handle) == 1)
            val result = PointerByReference()
            check(api.chromaprint_get_fingerprint(handle, result) == 1)
            val pointer = requireNotNull(result.value)
            val fingerprint = try { pointer.getString(0) } finally { api.chromaprint_dealloc(pointer) }
            NativeAcousticFingerprint(fingerprint, duration.toInt())
        } finally {
            ctx?.let { api.chromaprint_free(it) }
            decoder?.let { runCatching { it.stop() }; it.release() }
            extractor.release()
        }
    }

    companion object {
        private val library: Api? by lazy {
            try { Native.load("chromaprint", Api::class.java) }
            catch (_: UnsatisfiedLinkError) { null }
            catch (_: Exception) { null }
        }
        fun available(): Boolean = library != null
    }
}
