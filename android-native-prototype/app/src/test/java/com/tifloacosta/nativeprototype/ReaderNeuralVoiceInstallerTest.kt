package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files

class ReaderNeuralVoiceInstallerTest {
    @Test fun transactionSharesPackagesAndKeepsActiveReader() {
        val root=Files.createTempDirectory("reader-voice-install").toFile()
        try {
            val id="a".repeat(64)
            val a=ReaderNeuralModelVerifier.Artifact("model.onnx",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            val p=ReaderNeuralCheckpoint.Pin(id,"https://example.invalid/v1/model.onnx",a)
            var calls=0
            val service=ReaderNeuralVoiceInstaller.fixture(root,mapOf("kokoro:a" to listOf(id),"kokoro:b" to listOf(id)),mapOf(id to listOf(p))) {pin,dir,_,_,_ ->
                calls++;File(dir,pin.artifact.name).writeText("abc");ReaderNeuralModelTransfer.Result.Complete
            }
            val go={ReaderNeuralInstallCoordinator.Stop.CONTINUE}
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.NOT_APPROVED,service.install("unknown",go){_,_->})
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.INSTALLED,service.install("kokoro:a",go){_,_->})
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.INSTALLED,service.install("kokoro:b",go){_,_->})
            assertEquals(1,calls)
            val lease=requireNotNull(service.acquireForReading("kokoro:b"))
            assertEquals(ReaderNeuralRemovalOwner.Outcome.RETAINED,service.remove("kokoro:a"))
            assertEquals(ReaderNeuralRemovalOwner.Outcome.RETAINED,service.remove("kokoro:b"))
            assertTrue(File(root,"packages/$id/model-$id/model.onnx").exists())
            service.release(lease)
        }finally{root.deleteRecursively()}
    }
}
