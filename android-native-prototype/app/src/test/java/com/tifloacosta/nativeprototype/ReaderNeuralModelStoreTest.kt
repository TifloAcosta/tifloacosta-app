package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files

class ReaderNeuralModelStoreTest {
    private val a = ReaderNeuralModelVerifier.Artifact(
        "model.onnx", 3, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    )
    @Test fun installationFailurePreservesPreviousVersionAndRecovery() {
        val root = Files.createTempDirectory("reader-model-store").toFile()
        try {
            val store = ReaderNeuralModelStore(root)
            assertNull(store.begin("../outside", listOf(a)))
            val first = requireNotNull(store.begin("engine-v1", listOf(a)))
            assertNull(store.begin("engine-other", listOf(a)))
            assertFalse(store.discardAbandonedStages())
            File(first.directory,a.name).writeText("abc")
            val installed = requireNotNull(store.commit(first))
            assertEquals("model-engine-v1", installed.name)
            assertFalse(first.directory.exists())
            assertNull(store.commit(first))
            assertNull(store.begin("engine-v1",listOf(a)))

            val second = requireNotNull(store.begin("engine-v2", listOf(a)))
            File(second.directory,a.name).writeText("abd")
            assertNull(store.commit(second))
            assertEquals("abc",File(installed,a.name).readText())
            assertFalse(File(root,"model-engine-v2").exists())
            assertTrue(store.cancel(second))
            assertFalse(second.directory.exists())

            val third = requireNotNull(store.begin("engine-v2", listOf(a)))
            File(third.directory,a.name).writeText("partial")
            // Simulate process death; original owner is no longer used.
            val recovered = ReaderNeuralModelStore(root)
            assertTrue(recovered.discardAbandonedStages())
            assertFalse(third.directory.exists())
            assertEquals("abc",File(installed,a.name).readText())
            val replacement = requireNotNull(recovered.begin("engine-v2", listOf(a)))
            File(replacement.directory,a.name).writeText("abc")
            assertNotNull(recovered.commit(replacement))
            assertTrue(installed.exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun manifestCannotChangeAfterBegin() {
        val root = Files.createTempDirectory("reader-model-manifest").toFile()
        try {
            val store = ReaderNeuralModelStore(root)
            val manifest = mutableListOf(a)
            val stage = requireNotNull(store.begin("engine-v1",manifest))
            manifest.clear()
            File(stage.directory,a.name).writeText("abc")
            assertNotNull(store.commit(stage))
        } finally { root.deleteRecursively() }
    }
}
