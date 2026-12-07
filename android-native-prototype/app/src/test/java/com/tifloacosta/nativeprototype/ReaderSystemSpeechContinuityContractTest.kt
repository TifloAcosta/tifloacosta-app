package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ReaderSystemSpeechContinuityContractTest {
    private val source = File("src/main/java/com/tifloacosta/nativeprototype/NativeReaderPlaybackService.kt").readText()

    @Test fun queuedNativeSpeechPreservesPunctuationAndRejectsLateEvents() {
        assertTrue(source.contains("TextToSpeech.QUEUE_ADD"))
        assertTrue(source.contains("engine.playSilentUtterance"))
        assertTrue(source.contains("systemSpeechWindow.finish(utteranceId) ?: return@post"))
        assertTrue(source.contains("if (!completed.silence)"))
        assertTrue(source.contains("systemSpeechWindow.contains(utteranceId)"))
        assertTrue(source.contains("systemSpeechWindow.range(utteranceId, start, end)"))
        assertTrue(source.contains("if(output==trimmed)"))
        assertTrue(source.contains("clearSystemSpeech()"))
    }

    @Test fun twoSpeechEntriesAndSilenceAreBoundedAndOrdered() {
        val q=ReaderSystemSpeechWindow()
        q.append(ReaderSystemSpeechWindow.Entry("a",10,0,10))
        q.append(ReaderSystemSpeechWindow.Entry("gap",10,null,0,true))
        q.append(ReaderSystemSpeechWindow.Entry("b",20,10,10))
        q.append(ReaderSystemSpeechWindow.Entry("gap2",20,null,0,true))
        assertFalse(q.canAddSpeech)
        assertFalse(q.canAddSilence)
        assertNull(q.finish("b"))
        assertEquals(3,q.range("a",3,5))
        assertNull(q.range("b",1,2))
        assertEquals(10,q.finish("a")!!.sourceEnd)
        assertNull(q.finish("a"))
        assertTrue(q.finish("gap")!!.silence)
        assertEquals(10,q.range("b",0,2))
        q.clear()
        assertTrue(q.empty)
        assertNull(q.finish("b"))
    }
}
