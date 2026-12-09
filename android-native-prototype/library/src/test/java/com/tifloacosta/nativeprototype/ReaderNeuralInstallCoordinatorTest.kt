package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import java.nio.file.Files
import java.io.File

class ReaderNeuralInstallCoordinatorTest {
    @Test fun noProductionApprovalAndResumeToVerifiedInstall() {
        val root = Files.createTempDirectory("reader-install").toFile()
        try {
            val a = ReaderNeuralModelVerifier.Artifact("model.onnx",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            val p = ReaderNeuralCheckpoint.Pin("engine-v1","https://example.invalid/v1/model.onnx",a)
            val go = { ReaderNeuralInstallCoordinator.Stop.CONTINUE }
            val progress = { _:Long,_:Long -> Unit }
            assertEquals(ReaderNeuralInstallCoordinator.Outcome.NOT_APPROVED,ReaderNeuralInstallCoordinator.fixture(root,emptyList()) { _,_,_,_,_ -> error("unapproved transfer") }.run(p.version,go,progress))
            var calls = 0
            val c = ReaderNeuralInstallCoordinator.fixture(root,listOf(p)) { pin,dir,resume,_,_ ->
                val file = File(dir,pin.artifact.name)
                calls++
                if (resume == null) {
                    file.writeText("a")
                    ReaderNeuralModelTransfer.Result.Interrupted(ReaderNeuralTransferPolicy.Resume(1,"\"v1\""))
                } else {
                    assertEquals(1L,resume.offset)
                    file.appendText("bc")
                    ReaderNeuralModelTransfer.Result.Complete
                }
            }
            assertEquals(ReaderNeuralInstallCoordinator.Outcome.PAUSED,c.run(p.version,go,progress))
            assertEquals(ReaderNeuralInstallCoordinator.Outcome.INSTALLED,c.run(p.version,go,progress))
            assertEquals("abc",File(root,"model-engine-v1/model.onnx").readText())
            assertEquals(ReaderNeuralInstallCoordinator.Outcome.ALREADY_INSTALLED,c.run(p.version,go,progress))
            assertEquals(2,calls)
        } finally { root.deleteRecursively() }
    }
    @Test fun corruptTransferCannotInstall() {
        val root = Files.createTempDirectory("reader-install-corrupt").toFile()
        try {
            val a = ReaderNeuralModelVerifier.Artifact("model.onnx",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            val p = ReaderNeuralCheckpoint.Pin("engine-v1","https://example.invalid/v1/model.onnx",a)
            val c = ReaderNeuralInstallCoordinator.fixture(root,listOf(p)) { pin,dir,_,_,_ ->
                File(dir,pin.artifact.name).writeText("abd")
                ReaderNeuralModelTransfer.Result.Complete
            }
            assertEquals(ReaderNeuralInstallCoordinator.Outcome.RESTART_REQUIRED,c.run(p.version,{ReaderNeuralInstallCoordinator.Stop.CONTINUE},{_,_->}))
            assertFalse(File(root,"model-engine-v1").exists())
        } finally { root.deleteRecursively() }
    }
}
