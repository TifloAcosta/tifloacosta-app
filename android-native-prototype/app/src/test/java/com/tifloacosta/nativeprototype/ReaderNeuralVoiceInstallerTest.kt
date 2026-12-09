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
            assertNull(service.acquireForReading("kokoro:b",emptySet()))
            assertNull(service.acquireForReading("kokoro:b",setOf("c".repeat(64))))
            assertNull(service.acquireForReading("missing",setOf(id)))
            val lease=requireNotNull(service.acquireForReading("kokoro:b",setOf(id)))
            assertEquals(ReaderNeuralRemovalOwner.Outcome.RETAINED,service.remove("kokoro:a"))
            assertEquals(ReaderNeuralRemovalOwner.Outcome.RETAINED,service.remove("kokoro:b"))
            assertTrue(File(root,"packages/$id/model-$id/model.onnx").exists())
            service.release(lease)
        }finally{root.deleteRecursively()}
    }

    @Test fun pauseBetweenPackagesAndCancelKeepsVerifiedData() {
        val root=Files.createTempDirectory("reader-pause").toFile()
        try {
            val a="a".repeat(64);val b="b".repeat(64)
            val artifact=ReaderNeuralModelVerifier.Artifact("model.onnx",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            val pins=listOf(a,b).associateWith{listOf(ReaderNeuralCheckpoint.Pin(it,"https://example.invalid/v1/model.onnx",artifact))}
            var calls=0
            var pause=false
            val service=ReaderNeuralVoiceInstaller.fixture(root,mapOf("kokoro:a" to listOf(a,b),"kokoro:b" to listOf(b)),pins){pin,dir,_,_,_->
                calls++;File(dir,pin.artifact.name).writeText("abc");ReaderNeuralModelTransfer.Result.Complete
            }
            val stop={if(pause)ReaderNeuralInstallCoordinator.Stop.PAUSE else ReaderNeuralInstallCoordinator.Stop.CONTINUE}
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.PAUSED,service.install("kokoro:a",stop){n,_->if(n==3L)pause=true})
            assertEquals(1,calls)
            assertNull(service.acquireForReading("kokoro:a"))
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.RESTART_REQUIRED,service.install("kokoro:b",stop){_,_->})
            // New owner simulates a process restart. No implicit network operation.
            val reopened=ReaderNeuralVoiceInstaller.fixture(root,mapOf("kokoro:a" to listOf(a,b),"kokoro:b" to listOf(b)),pins){pin,dir,_,_,_->
                calls++;File(dir,pin.artifact.name).writeText("abc");ReaderNeuralModelTransfer.Result.Complete
            }
            assertEquals(setOf(a,b),(reopened.pending() as ReaderNeuralPackageRegistry.State.Ready).snapshot.references["kokoro:a"])
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.RESTART_REQUIRED,reopened.install("kokoro:b",stop){_,_->})
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.CANCELLED,reopened.cancelPaused("kokoro:a"))
            assertEquals(3L,reopened.maintenance()?.reclaimable)
            assertEquals(setOf(a),reopened.maintenance()?.candidates)
            assertTrue(File(root,"packages/$a/model-$a/model.onnx").exists())
            pause=false
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.INSTALLED,reopened.install("kokoro:a",stop){_,_->})
            assertEquals(2,calls)
        }finally{root.deleteRecursively()}
    }

    @Test fun aggregateStoragePreflightBeforeTransfer() {
        val root=Files.createTempDirectory("neural-space").toFile()
        try {
            val a="a".repeat(64);val b="b".repeat(64)
            val art=ReaderNeuralModelVerifier.Artifact("model.onnx",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            val pins=listOf(a,b).associateWith{listOf(ReaderNeuralCheckpoint.Pin(it,"https://example.invalid/v1/model.onnx",art))}
            var free=3L
            var transfers=0
            val service=ReaderNeuralVoiceInstaller.fixture(root,mapOf("voice:a" to listOf(a),"voice:b" to listOf(a,b)),pins,availableBytes={free}) {pin,dir,_,_,_->
                transfers++;File(dir,pin.artifact.name).writeText("abc");ReaderNeuralModelTransfer.Result.Complete
            }
            val go={ReaderNeuralInstallCoordinator.Stop.CONTINUE}
            assertNull(service.storage("unknown"))
            assertEquals(ReaderNeuralInstallPresentation.Storage(6,3),service.storage("voice:b"))
            assertFalse(File(root,"packages").exists())
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.INSUFFICIENT_SPACE,service.install("voice:b",go){_,_->})
            assertEquals(0,transfers)
            assertFalse(File(root,"packages").exists())
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.INSTALLED,service.install("voice:a",go){_,_->})
            assertEquals(ReaderNeuralInstallPresentation.Storage(3,3),service.storage("voice:b"))
            assertEquals(ReaderNeuralInstallPresentation.Storage(0,3),service.storage("voice:a"))
            assertEquals(ReaderNeuralVoiceInstaller.Outcome.INSTALLED,service.install("voice:b",go){_,_->})
            assertEquals(2,transfers)
        }finally{root.deleteRecursively()}
    }
}
