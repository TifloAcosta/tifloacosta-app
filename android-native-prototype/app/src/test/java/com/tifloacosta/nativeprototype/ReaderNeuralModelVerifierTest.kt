package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import java.nio.file.Files
import java.io.File

class ReaderNeuralModelVerifierTest {
    private val artifact = ReaderNeuralModelVerifier.Artifact(
        "model.onnx", 3, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    )
    @Test fun exactDataAndCorruption() {
        val dir = Files.createTempDirectory("reader-model-test").toFile()
        try {
            val file = File(dir, artifact.name)
            file.writeText("abc")
            assertTrue(ReaderNeuralModelVerifier.verify(dir, listOf(artifact)))
            file.writeText("abd")
            assertFalse(ReaderNeuralModelVerifier.verify(dir, listOf(artifact)))
            file.writeText("abcd")
            assertFalse(ReaderNeuralModelVerifier.verify(dir, listOf(artifact)))
            file.writeText("abc")
            File(dir, "extra.bin").writeText("extra")
            assertFalse(ReaderNeuralModelVerifier.verify(dir, listOf(artifact)))
            File(dir, "extra.bin").delete()
            file.delete()
            assertFalse(ReaderNeuralModelVerifier.verify(dir, listOf(artifact)))
        } finally { dir.deleteRecursively() }
    }
    @Test fun rejectsUnsafeManifest() {
        val verifier = ReaderNeuralModelVerifier
        assertEquals(3L, verifier.requiredBytes(listOf(artifact)))
        assertNull(verifier.requiredBytes(emptyList()))
        assertNull(verifier.requiredBytes(listOf(artifact, artifact.copy(name="MODEL.onnx"))))
        assertNull(verifier.requiredBytes(listOf(artifact.copy(name="../model.onnx"))))
        assertNull(verifier.requiredBytes(listOf(artifact.copy(name="preview.wav"))))
        assertNull(verifier.requiredBytes(listOf(artifact.copy(sha256="invalid"))))
        assertNull(verifier.requiredBytes(listOf(artifact.copy(bytes=0))))
        assertNull(verifier.requiredBytes(listOf(artifact.copy(bytes=Long.MAX_VALUE), artifact.copy(name="other.onnx"))))
    }
    @Test fun onlyExactLiteRTSpeechDataNamesAreEligible() {
        val verifier = ReaderNeuralModelVerifier
        val names = listOf("kokoro_int8_fp16.litertlm", "kokoro_int8_gpu_fp16.litertlm", "phonon_int8.litertlm")
        for (name in names) {
            val item = artifact.copy(name=name)
            assertEquals(3L, verifier.requiredBytes(listOf(item)))
            val dir = Files.createTempDirectory("reader-litert-data").toFile()
            try {
                val model = File(dir,name)
                model.writeText("abc")
                assertTrue(verifier.verify(dir,listOf(item)))
                model.writeText("abd")
                assertFalse(verifier.verify(dir,listOf(item)))
                model.writeText("abc")
                File(dir,"extra.bin").writeText("extra")
                assertFalse(verifier.verify(dir,listOf(item)))
            } finally { dir.deleteRecursively() }
        }
        for (name in listOf("unknown.litertlm","pocket_tts_en_int8.litertlm","../phonon_int8.litertlm",
                            "PHONON_INT8.litertlm","phonon_int8.litertlm.so","phonon_int8.litertlm\n","model.apk","model.so")) {
            assertNull(verifier.requiredBytes(listOf(artifact.copy(name=name))))
        }
    }
    @Test fun rejectsSymbolicLink() {
        val base = Files.createTempDirectory("reader-model-link")
        try {
            val target = Files.write(base.resolve("outside"), "abc".toByteArray())
            val stage = Files.createDirectory(base.resolve("stage"))
            val link = stage.resolve(artifact.name)
            Files.createSymbolicLink(link, target)
            try { assertFalse(ReaderNeuralModelVerifier.verify(stage.toFile(), listOf(artifact))) }
            finally { Files.deleteIfExists(link) }
        } finally { base.toFile().deleteRecursively() }
    }
}
