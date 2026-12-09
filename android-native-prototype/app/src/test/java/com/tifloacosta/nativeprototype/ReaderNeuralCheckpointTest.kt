package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import java.nio.file.Files
import java.io.File

class ReaderNeuralCheckpointTest {
    @Test fun onlyMatchingPartialCanResume() {
        val root = Files.createTempDirectory("reader-checkpoint").toFile()
        try {
            val stage = File(root,".stage-12345678-1234-1234-1234-123456789abc")
            assertTrue(stage.mkdir())
            val a = ReaderNeuralModelVerifier.Artifact("model.onnx",3,
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            val pin = ReaderNeuralCheckpoint.Pin("engine-v1","https://example.invalid/v1/model.onnx",a)
            val file = File(stage,a.name)
            file.writeText("a")
            val resume = ReaderNeuralTransferPolicy.Resume(1,"\"v1\"")
            val saved = ReaderNeuralCheckpoint.Saved(stage.name,pin,resume)
            assertTrue(ReaderNeuralCheckpoint.save(root,saved,pin))
            assertEquals(saved,ReaderNeuralCheckpoint.load(root,pin))
            assertNull(ReaderNeuralCheckpoint.load(root,pin.copy(version="engine-v2")))
            assertNull(ReaderNeuralCheckpoint.load(root,pin.copy(source="https://example.invalid/v2/model.onnx")))
            assertNull(ReaderNeuralCheckpoint.load(root,pin.copy(artifact=a.copy(sha256="0".repeat(64)))))
            assertFalse(ReaderNeuralCheckpoint.save(root,saved.copy(stageName="../elsewhere"),pin))
            assertFalse(ReaderNeuralCheckpoint.save(root,saved.copy(resume=resume.copy(etag="W/\"v1\"")),pin))
            val store = ReaderNeuralModelStore(root)
            val recovery = requireNotNull(store.recover(pin,listOf(a)))
            assertEquals(1L,recovery.resume.offset)
            assertFalse(store.discardAbandonedStages())
            assertNull(store.commit(recovery.stage))
            file.writeText("ab")
            assertNull(ReaderNeuralCheckpoint.load(root,pin))
            file.writeText("abc")
            val installed = requireNotNull(store.commit(recovery.stage))
            assertEquals("abc",File(installed,a.name).readText())
            assertTrue(ReaderNeuralCheckpoint.clear(root))
            assertNull(ReaderNeuralCheckpoint.load(root,pin))
        } finally { root.deleteRecursively() }
    }
}
