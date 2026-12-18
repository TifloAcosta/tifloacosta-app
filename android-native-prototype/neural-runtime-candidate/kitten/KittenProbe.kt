package com.tifloacosta.nativeprototype

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class KittenProbe {
    @Test fun installedOriginalKittenFour() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        val root = File(dir, "kitten")
        val evidence = File(dir, "kitten-results.txt")
        evidence.writeText("")
        val vocab = mapOf("a" to 3L, "é" to 9L)
        val matrix = FloatArray(510 * 256) { it.toFloat() }
        val test = ReaderNeuralKittenInput.tensors("ae\u0301", vocab, matrix)
        assertArrayEquals(longArrayOf(0, 3, 9, 0), test.ids)
        assertEquals(512f, test.style.first(), 0f)
        assertEquals(767f, test.style.last(), 0f)
        assertTrue(runCatching { ReaderNeuralKittenInput.tensors("@", vocab, matrix) }.isFailure)
        assertTrue(runCatching { ReaderNeuralKittenAssets.matrix(root, "unknown") }.isFailure)

        ReaderNeuralKittenEngine(root).use { engine ->
            val samples = listOf("Esta es una prueba de lectura.", "La canción del pingüino.", "El libro está abierto.")
            val distinct = mutableSetOf<String>()
            for (voice in ReaderNeuralKittenAssets.hashes.keys) {
                val digests = mutableListOf<String>()
                for (text in samples) {
                    val audio = engine.render(voice, text) { false }
                    val pcm = ReaderLocalPCM(1_440_044)
                    pcm.append(audio) { false }
                    val wav = pcm.finish { false }
                    val clip = checkNotNull(ReaderNeuralAudioContract.validate(wav))
                    assertTrue(clip.duration > 0.15 && clip.duration <= 30)
                    val digest = MessageDigest.getInstance("SHA-256").digest(wav).joinToString("") { "%02x".format(it.toInt() and 255) }
                    digests.add(digest)
                    evidence.appendText("KIT_AUDIO voice=$voice frames=" + clip.frames + " sha256=$digest\n")
                }
                assertEquals(samples.size, digests.toSet().size)
                assertTrue(distinct.add(digests.first()))
                evidence.appendText("KIT_PASS name=$voice cases=" + samples.size + "\n")
            }
            assertTrue(runCatching { engine.render("elena", "Prueba de cancelación.") { true } }.isFailure)
            assertTrue(runCatching { engine.render("elena", "Texto ☃.") { false } }.isFailure)
            val pcm = ReaderLocalPCM(1_440_044)
            pcm.append(engine.render("elena", "La lectura continúa.") { false }) { false }
            assertNotNull(ReaderNeuralAudioContract.validate(pcm.finish { false }))
            evidence.appendText("KIT_RECOVERY_PASS\n")
        }
    }
}
