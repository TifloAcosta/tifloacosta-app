package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ReaderPhononLookaheadContractTest {
    private fun src(name: String) = File("src/main/java/com/tifloacosta/nativeprototype/$name").readText()

    @Test fun reserveUsesLocalWorkerAndOneAhead() {
        val service = src("NativeReaderPlaybackService.kt")
        val pump = service.substringAfter("private fun speakPhonon()").substringBefore("private fun speakGemini()")
        assertTrue(pump.contains("!playing || !focused || !phononEnabled"))
        assertTrue(pump.contains("phononRenderBusy || phononReady != null || phononFailure != null"))
        assertTrue(pump.contains("if (phononMedia != null) phononActiveEnd else textOffset"))
        assertTrue(pump.contains("reader.renderBuffered("))
        assertTrue(!pump.contains("NativeGeminiSpeech.generate"))
        assertTrue(pump.contains("generation == phononGeneration && phononEnabled"))
        assertTrue(pump.contains("if (!phononSettingsFrozen) freezePhononSettings()"))
    }

    @Test fun playerCompletionOwnsTextProgressAndStaleResultsCannotRestart() {
        val service = src("NativeReaderPlaybackService.kt")
        val media = service.substringAfter("private fun startPhononMedia(").substringBefore("private fun speakPhonon()")
        assertTrue(media.contains("generation != phononGeneration || phononMedia !== media"))
        assertTrue(media.contains("textOffset = block.end"))
        assertTrue(media.contains("media.prepareAsync()"))
        assertTrue(media.contains("MediaDataSource()"))
        val reset = service.substringAfter("private fun resetPhononBuffer()").substringBefore("private fun failPhonon")
        assertTrue(reset.contains("phononGeneration++"))
        assertTrue(reset.contains("phononReady = null"))
        assertTrue(!reset.contains("phononRenderBusy = false"))
        val reader = src("NativePhononReader.kt").substringAfter("fun renderBuffered(").substringBefore("fun refreshModel()")
        assertTrue(reader.contains("worker.execute"))
        assertTrue(reader.contains("result(outcome)"))
        assertTrue(reader.contains("pcm.append(samples, cancelled)"))
    }
}
