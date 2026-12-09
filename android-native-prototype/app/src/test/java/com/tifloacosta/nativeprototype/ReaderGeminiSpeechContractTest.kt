package com.tifloacosta.nativeprototype

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReaderGeminiSpeechContractTest {
    private fun source(file: String) =
        File("src/main/java/com/tifloacosta/nativeprototype/$file").readText()

    @Test fun ttsUsesGeminiAudioEndpointAndSecureHeader() {
        val tts = source("NativeGeminiSpeech.kt")
        val protocolSource = source("NativeGeminiInteraction.kt")
        assertTrue(protocolSource.contains("/v1beta/interactions"))
        assertTrue(protocolSource.contains("response_format"))
        assertTrue(protocolSource.contains("speech_config"))
        assertTrue(protocolSource.contains(".put(\"store\",false)"))
        assertTrue(tts.contains("x-goog-api-key"))
        assertTrue(tts.contains("NativeVoiceCredentials"))
        assertTrue(!tts.contains("?key="))
        assertTrue(protocolSource.contains("model_output"))
        assertTrue(protocolSource.contains("RIFF"))
    }

    @Test fun userRequestsSampleAndCanStopPlayback() {
        val ui = source("NativeReaderExternalVoiceKeys.kt")
        assertTrue(ui.contains("NativeGeminiSpeech.generate"))
        assertTrue(ui.contains("preview.play(wav)"))
        assertTrue(ui.contains("preview.stop()"))
        assertTrue(ui.contains("gemini.validated.model"))
        assertTrue(ui.contains("runGeminiTest()"))
        assertTrue(!ui.contains("/v1beta/models"))
        assertTrue(ui.contains("NativeReaderGeminiStrings.get(uiLanguage, \"quota\")"))
        assertTrue(source("NativeReaderGeminiStrings.kt").contains("puede consumir cuota"))
    }
}
