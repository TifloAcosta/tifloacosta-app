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
        assertTrue(pump.contains("phononActive?.end ?: textOffset"))
        assertTrue(pump.contains("reader.renderBuffered("))
        assertTrue(!pump.contains("NativeGeminiSpeech.generate"))
        assertTrue(pump.contains("generation == phononGeneration && phononEnabled"))
        assertTrue(pump.contains("completion == ReaderSynthesisWatchdog.Completion.NORMAL"))
        assertTrue(pump.contains("if (!phononSettingsFrozen) freezePhononSettings()"))
    }

    @Test fun playerCompletionOwnsTextProgressAndStaleResultsCannotRestart() {
        val service = src("NativeReaderPlaybackService.kt")
        val media = service.substringAfter("private fun startPhononMedia(").substringBefore("private fun speakPhonon()")
        assertTrue(media.contains("generation != phononGeneration || phononMedia !== media"))
        assertTrue(media.contains("textOffset = block.end"))
        assertTrue(media.contains("media.prepareAsync()"))
        assertTrue(media.contains("MediaDataSource()"))
        val reset = service.substringAfter("private fun resetPhononBuffer(").substringBefore("private fun failPhonon")
        assertTrue(reset.contains("phononGeneration++"))
        assertTrue(reset.contains("phononReady = null"))
        assertTrue(!reset.contains("phononRenderBusy = false"))
        val reader = src("NativePhononReader.kt").substringAfter("fun renderBuffered(").substringBefore("fun refreshModel()")
        assertTrue(reader.contains("worker.execute"))
        assertTrue(reader.contains("result(outcome)"))
        assertTrue(reader.contains("pcm.append(samples, cancelled)"))
    }

    @Test fun watchdogRetriesSameAudioWithoutConsumingText() {
        val service = src("NativeReaderPlaybackService.kt")
        val watch = service.substringAfter("private fun pollPhonon()").substringBefore("private fun speakPhonon()")
        assertTrue(watch.contains("phononSynthesisGuard.poll(now)"))
        assertTrue(watch.contains("phononReader?.stop()"))
        assertTrue(watch.contains("startPhononMedia(it, action.frame, fresh = false)"))
        assertTrue(watch.contains("media.setOnSeekCompleteListener { ready() }"))
        val recovery = watch.substringBefore("private fun startPhononMedia(")
        assertTrue(!recovery.contains("textOffset ="))
        val pause = service.substringAfter("private fun pauseReading(").substringBefore("private fun stopReading(")
        assertTrue(pause.contains("phononPlaybackGuard.clear()"))
    }

    @Test fun durableCheckpointIsGuardedByModelAndDocumentCursor() {
        val service=src("NativeReaderPlaybackService.kt")
        assertTrue(service.contains("ReaderPhononCheckpointStore.load(applicationContext, identity, cursor)"))
        assertTrue(service.contains("textOffset == cursor && saved.end <= text.length"))
        assertTrue(service.contains("startPhononMedia(next, next.resumeFrame)"))
        assertTrue(service.contains("ReaderPhononCheckpoint.create(identity, block.start, block.end, phononFrame, block.data)"))
        assertTrue(service.contains("phononModelRevision != NativePhononModelStore.resumeRevision(applicationContext)"))
        assertTrue(src("ReaderPhononCheckpointStore.kt").contains("AtomicFile(File(context.cacheDir"))
    }
}
