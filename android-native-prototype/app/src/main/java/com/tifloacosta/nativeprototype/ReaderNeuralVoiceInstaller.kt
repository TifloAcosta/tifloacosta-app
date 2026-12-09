package com.tifloacosta.nativeprototype

import androidx.annotation.RequiresApi
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** App-facing install transaction: one owner per dedicated private root.
 * Package plans must come only from the compiled approval manifest.
 * No document content, network synthesis, or automatic deletion.
 */
@RequiresApi(26)
internal class ReaderNeuralVoiceInstaller private constructor(
    private val root:File,
    private val voices:Map<String,List<String>>,
    private val packages:Map<String,List<ReaderNeuralCheckpoint.Pin>>,
    private val transport:ReaderNeuralInstallCoordinator.Transfer
) {
    enum class Outcome { NOT_APPROVED, INSTALLED, PAUSED, CANCELLED, RESTART_REQUIRED, CLEANUP_REQUIRED }
    private val owner=ReaderNeuralRemovalOwner.fixture(root,packages.mapValues{it.value.map{p->p.artifact}})
    companion object {
        // Deliberately empty until approved packages and runtime evidence exist.
        fun production(root:File):ReaderNeuralVoiceInstaller? {
            if(android.os.Build.VERSION.SDK_INT < 26)return null
            val manifest=ReaderNeuralApprovedManifest.production()
            return ReaderNeuralVoiceInstaller(root,manifest.voices,manifest.packages,
                ReaderNeuralInstallCoordinator.Transfer { p,d,r,s,g -> ReaderNeuralModelTransfer.transfer(p.source,p.artifact,d,r,s,g) })
        }
        fun fixture(root:File,voices:Map<String,List<String>>,packages:Map<String,List<ReaderNeuralCheckpoint.Pin>>,
                    transport:ReaderNeuralInstallCoordinator.Transfer) =
            ReaderNeuralVoiceInstaller(root,voices.mapValues{it.value.toList()},packages.mapValues{it.value.toList()},transport)
    }
    private fun packageRoot(id:String):File? {
        if(!id.matches(Regex("[a-f0-9]{64}")) || !Files.isDirectory(root.toPath(),LinkOption.NOFOLLOW_LINKS)) return null
        return try {
            val parent=File(root,"packages")
            if(!parent.exists() && !parent.mkdir()) return null
            if(!Files.isDirectory(parent.toPath(),LinkOption.NOFOLLOW_LINKS)) return null
            val dir=File(parent,id)
            if(!dir.exists() && !dir.mkdir()) return null
            dir.takeIf{Files.isDirectory(it.toPath(),LinkOption.NOFOLLOW_LINKS)}
        } catch (_:Exception){null}
    }
    @Synchronized
    fun install(voice:String,stop:()->ReaderNeuralInstallCoordinator.Stop,progress:(Long,Long)->Unit):Outcome {
        val ids=voices[voice] ?: return Outcome.NOT_APPROVED
        if(ids.isEmpty() || ids.distinct().size!=ids.size || !voice.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.:-]{0,255}"))) return Outcome.NOT_APPROVED
        val sizes=linkedMapOf<String,Long>()
        var total=0L
        for(id in ids) {
            val pins=packages[id] ?: return Outcome.NOT_APPROVED
            if(!id.matches(Regex("[a-f0-9]{64}")) || pins.any{it.version!=id || !ReaderNeuralTransferPolicy.validSource(it.source)})return Outcome.NOT_APPROVED
            val bytes=ReaderNeuralModelVerifier.requiredBytes(pins.map{it.artifact})?:return Outcome.NOT_APPROVED
            if(bytes>Long.MAX_VALUE-total)return Outcome.NOT_APPROVED
            total+=bytes;sizes[id]=bytes
        }
        val state=ReaderNeuralPackageRegistry.read(root)
        if(state==ReaderNeuralPackageRegistry.State.Invalid)return Outcome.CLEANUP_REQUIRED
        val lease=owner.reserve(ids.toSet())?:return Outcome.NOT_APPROVED
        try {
            var done=0L
            for(id in ids) {
                val dir=packageRoot(id)?:return Outcome.CLEANUP_REQUIRED
                val coordinator=ReaderNeuralInstallCoordinator.fixture(dir,packages.getValue(id),transport)
                val before=done
                val result=coordinator.run(id,stop){n,_ -> progress(before+n,total)}
                when(result) {
                    ReaderNeuralInstallCoordinator.Outcome.INSTALLED,ReaderNeuralInstallCoordinator.Outcome.ALREADY_INSTALLED -> {
                        done+=sizes.getValue(id);progress(done,total)
                    }
                    ReaderNeuralInstallCoordinator.Outcome.PAUSED -> return Outcome.PAUSED
                    ReaderNeuralInstallCoordinator.Outcome.CANCELLED -> return Outcome.CANCELLED
                    ReaderNeuralInstallCoordinator.Outcome.CLEANUP_REQUIRED -> return Outcome.CLEANUP_REQUIRED
                    else -> return Outcome.RESTART_REQUIRED
                }
            }
            if(stop()==ReaderNeuralInstallCoordinator.Stop.CANCEL)return Outcome.CANCELLED
            val refs=(state as? ReaderNeuralPackageRegistry.State.Ready)?.snapshot?.references.orEmpty()
            val next=ReaderNeuralPackageRegistry.Snapshot(refs+(voice to ids.toSet()))
            return if(ReaderNeuralPackageRegistry.write(root,state,next))Outcome.INSTALLED else Outcome.CLEANUP_REQUIRED
        } finally {owner.release(lease)}
    }
    @Synchronized
    fun remove(voice:String):ReaderNeuralRemovalOwner.Outcome = owner.removeVoice(voice)
    @Synchronized
    fun acquireForReading(voice:String):ReaderNeuralRemovalOwner.Lease? {
        val ids=voices[voice]?.toSet()?:return null
        val state=ReaderNeuralPackageRegistry.read(root) as? ReaderNeuralPackageRegistry.State.Ready?:return null
        if(state.snapshot.references[voice]!=ids)return null
        return owner.acquire(ids)
    }
    @Synchronized
    fun release(lease:ReaderNeuralRemovalOwner.Lease)=owner.release(lease)
}
