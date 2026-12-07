package com.tifloacosta.nativeprototype

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReaderSystemSpeechContinuityContractTest {
    private val source = File("src/main/java/com/tifloacosta/nativeprototype/NativeReaderPlaybackService.kt").readText()

    @Test fun onlyCurrentSystemUtteranceCanChangeProgress() {
        val gate = source.substringAfter("private fun isCurrentSystemSpeech").substringBefore("private fun failSystemSpeech")
        assertTrue(gate.contains("playing && kind == \"text\" && !geminiEnabled && !phononEnabled"))
        assertTrue(gate.contains("pendingUtterance.isNotEmpty() && utteranceId == pendingUtterance"))
        val done = source.substringAfter("override fun onDone").substringBefore("override fun onError")
        assertTrue(done.contains("if (!isCurrentSystemSpeech(utteranceId)) return@post"))
        assertTrue(done.indexOf("pendingUtterance = \"\"") in 0 until done.indexOf("textOffset = next"))
    }

    @Test fun errorsAndUnexpectedStopsPreserveCursorAndPublishFailure() {
        val failure = source.substringAfter("private fun failSystemSpeech").substringBefore("private fun speakCurrent")
        assertTrue(failure.contains("if (!isCurrentSystemSpeech(utteranceId)) return"))
        assertTrue(failure.indexOf("pendingUtterance = \"\"") in 0 until failure.indexOf("pauseReading()"))
        assertTrue(failure.indexOf("pauseReading()") < failure.indexOf("publish(message)"))
        assertTrue(!failure.contains("textOffset =") && !failure.contains("playReading()"))
        val listener = source.substringAfter("override fun onError").substringBefore("tts?.language =")
        assertTrue(listener.contains("override fun onStop"))
        assertTrue(listener.split("failSystemSpeech(").size == 3)
    }

    @Test fun navigationAndDestructionInvalidatePendingSpeech() {
        val speak = source.substringAfter("private fun speakCurrent()").substringBefore("val currentIndex")
        assertTrue(speak.contains("handler.removeCallbacks(resumeAfterPunctuation)"))
        assertTrue(speak.contains("pendingUtterance = \"\""))
        val destroy = source.substringAfter("override fun onDestroy()")
        assertTrue(destroy.indexOf("playing = false") in 0 until destroy.indexOf("tts?.stop()"))
        assertTrue(destroy.indexOf("pendingUtterance = \"\"") in 0 until destroy.indexOf("tts?.stop()"))
    }
}
