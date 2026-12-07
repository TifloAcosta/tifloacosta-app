package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ReaderBufferedPhononContractTest {
    private fun src(name: String) = File("src/main/java/com/tifloacosta/nativeprototype/$name").readText()

    @Test fun boundedWavIsCanonicalAndRejectsBadInput() {
        val pcm = ReaderLocalPCM(48)
        pcm.append(floatArrayOf(-1f,1f)) { false }
        val wav = pcm.finish { false }
        assertEquals(48, wav.size)
        assertEquals("RIFF", String(wav,0,4,Charsets.US_ASCII))
        assertArrayEquals(byteArrayOf(1,-128,-1,127),wav.copyOfRange(44,48))
        fun failure(expected:ReaderLocalPCM.Reason, block:()->Unit) {
            try { block(); fail("Expected "+expected) }
            catch(e:ReaderLocalPCM.Failure) { assertEquals(expected,e.reason) }
        }
        failure(ReaderLocalPCM.Reason.OVERSIZED) { ReaderLocalPCM(45).append(floatArrayOf(1f)){false} }
        failure(ReaderLocalPCM.Reason.INVALID_SAMPLE) { ReaderLocalPCM(48).append(floatArrayOf(Float.NaN)){false} }
        failure(ReaderLocalPCM.Reason.CANCELLED) { ReaderLocalPCM(48).append(floatArrayOf(1f)){true} }
        failure(ReaderLocalPCM.Reason.EMPTY) { ReaderLocalPCM(48).finish{false} }
    }

    @Test fun readerPreviewAndExportShareNativeSynthesisPermit() {
        val wrapper=src("NativePhononTTS.kt")
        assertTrue(wrapper.contains("synthesisActive.compareAndSet(false, true)"))
        assertTrue(wrapper.contains("finally {"))
        assertTrue(wrapper.contains("synthesisActive.set(false)"))
        val synth=src("NativePhononAudioSynth.kt")
        assertTrue(synth.contains("fun renderBounded("))
        assertTrue(synth.contains("pcm.append(samples, cancelled)"))
        assertTrue(synth.contains("return pcm.finish(cancelled)"))
        val reader=src("NativePhononReader.kt")
        assertTrue(reader.contains("if (done <= 0) throw IllegalStateException"))
        assertTrue(reader.contains("request == sequence.get() && frames == 0L"))
    }
}
