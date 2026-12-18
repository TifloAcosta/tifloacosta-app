package com.tifloacosta.nativeprototype

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SupertonicProbe {
    private val texts = mapOf(
        "es" to "Hola, esta es una prueba de lectura.",
        "en" to "This is a reading test.",
        "de" to "Dies ist ein Lesetest.",
        "fr" to "Ceci est un test de lecture.",
        "it" to "Questa è una prova di lettura.",
        "pt" to "Este é um teste de leitura.",
        "ko" to "이것은 읽기 테스트입니다.",
        "ja" to "これは読み上げのテストです。",
        "hi" to "यह पढ़ने का परीक्षण है।",
        "ar" to "هذا اختبار للقراءة."
    )

    @Test fun allNineteenVariantsAndCanonicalReaderWav() {
        val root = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "supertonic")
        assertTrue(ReaderNeuralModelVerifier.verify(root, ReaderNeuralSupertonicSpec.files.map { it.artifact }))
        val variants = ReaderNeuralSupertonicSpec.variants
        assertEquals(19, variants.size)
        assertEquals(19, variants.map { it.id }.toSet().size)
        val engine = ReaderNeuralSupertonicEngine.openDiagnostic(root)
        try {
            for (voice in variants) {
                val started = SystemClock.elapsedRealtime()
                val output = engine.render(voice, texts.getValue(voice.language)) { false }
                val duration = SystemClock.elapsedRealtime() - started
                val clip = requireNotNull(ReaderNeuralAudioContract.validate(output.wav))
                assertEquals(44_100, output.nativeRate)
                val expected = ((output.nativeFrames.toLong() * 24_000 + output.nativeRate / 2) / output.nativeRate).toInt()
                assertEquals(expected, clip.frames)
                assertTrue(clip.frames in 2400..720_000)
                Log.i("TIFLO_SUPER", "SUPER_PASS id=${voice.id} sid=${voice.speaker} nativeRate=${output.nativeRate} nativeFrames=${output.nativeFrames} readerFrames=${clip.frames} elapsedMs=$duration")
            }
            val voice = variants.first()
            assertTrue(runCatching { engine.render(voice, texts.getValue("es")) { true } }.isFailure)
            var checks = 0
            assertTrue(runCatching { engine.render(voice, texts.getValue("es")) { ++checks >= 2 } }.isFailure)
            assertNotNull(ReaderNeuralAudioContract.validate(engine.render(voice, texts.getValue("es")) { false }.wav))
        } finally { engine.close() }
        assertTrue(runCatching { engine.render(variants.first(), texts.getValue("es")) { false } }.isFailure)
        Log.i("TIFLO_SUPER", "SUPER_RECOVERY_PASS")
    }
}
