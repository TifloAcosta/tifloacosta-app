package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files

class ReaderNeuralRemovalOwnerTest {
    @Test fun sharedModelsAndLeasesAreRetained() {
        val root=Files.createTempDirectory("reader-remove").toFile()
        try {
            val a=ReaderNeuralModelVerifier.Artifact("model.onnx",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            val e="a".repeat(64); val b="b".repeat(64); val c="c".repeat(64)
            fun dir(id:String)=File(root,"packages/$id/model-$id")
            for(id in listOf(e,b,c)) { assertTrue(dir(id).mkdirs()); File(dir(id),a.name).writeText("abc") }
            val owner=ReaderNeuralRemovalOwner.fixture(root,listOf(e,b,c).associateWith{listOf(a)})
            val refs=ReaderNeuralPackageRegistry.Snapshot(mapOf("voice-a" to setOf(e,b),"voice-b" to setOf(e,c)))
            assertEquals(ReaderNeuralRemovalOwner.Outcome.BLOCKED,owner.removeVoice("voice-a"))
            assertTrue(ReaderNeuralPackageRegistry.write(root,ReaderNeuralPackageRegistry.State.Missing,refs))
            assertEquals(ReaderNeuralRemovalOwner.Outcome.RETAINED,owner.removeVoice("voice-a"))
            assertTrue(dir(e).exists()); assertFalse(dir(b).exists())
            val lease=requireNotNull(owner.acquire(setOf(e)))
            assertEquals(ReaderNeuralRemovalOwner.Outcome.RETAINED,owner.removeVoice("voice-b"))
            assertTrue(dir(e).exists()); assertFalse(dir(c).exists())
            owner.release(lease)
            // Release never triggers unattended deletion.
            assertTrue(dir(e).exists())
        } finally {root.deleteRecursively()}
    }
}
