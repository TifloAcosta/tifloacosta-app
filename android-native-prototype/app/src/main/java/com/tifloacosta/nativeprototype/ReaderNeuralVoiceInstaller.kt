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
    private val transport:ReaderNeuralInstallCoordinator.Transfer,
    private val availableBytes:()->Long = {root.usableSpace}
) {
    enum class Outcome { NOT_APPROVED, INSTALLED, PAUSED, CANCELLED, RESTART_REQUIRED, CLEANUP_REQUIRED, INSUFFICIENT_SPACE }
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
                    availableBytes:()->Long={root.usableSpace},transport:ReaderNeuralInstallCoordinator.Transfer) =
            ReaderNeuralVoiceInstaller(root,voices.mapValues{it.value.toList()},packages.mapValues{it.value.toList()},transport,availableBytes)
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
    // Conservative preflight. Credit only verified immutable data or a
    // checkpoint whose identity and staged file lengths were checked.
    // No directory creation or deletion occurs during this calculation.
    private fun needed(ids:List<String>,sizes:Map<String,Long>):Long? {
        return try {
            val parent=File(root,"packages")
            if(!Files.isDirectory(root.toPath(),LinkOption.NOFOLLOW_LINKS))return null
            if(Files.exists(parent.toPath(),LinkOption.NOFOLLOW_LINKS) &&
                !Files.isDirectory(parent.toPath(),LinkOption.NOFOLLOW_LINKS))return null
            var required=0L
            for(id in ids) {
                val dir=File(parent,id)
                val pins=packages.getValue(id)
                val artifacts=pins.map{it.artifact}
                val size=sizes.getValue(id)
                var present=0L
                if(Files.exists(dir.toPath(),LinkOption.NOFOLLOW_LINKS)){
                    if(!Files.isDirectory(dir.toPath(),LinkOption.NOFOLLOW_LINKS))return null
                    val installed=File(dir,"model-$id")
                    if(Files.exists(installed.toPath(),LinkOption.NOFOLLOW_LINKS)){
                        if(!ReaderNeuralModelVerifier.verify(installed,artifacts))return null
                        present=size
                    }else{
                        val store=ReaderNeuralModelStore(dir)
                        for(pin in pins){
                            val recovery=store.recover(pin,artifacts)?:continue
                            for(file in recovery.stage.directory.listFiles()?:return null){
                                val n=Files.size(file.toPath())
                                if(n<0||n>size-present)return null
                                present+=n
                            }
                            break
                        }
                    }
                }
                val extra=size-present
                if(extra>Long.MAX_VALUE-required)return null
                required+=extra
            }
            required
        } catch (_:Exception){null}
    }
    // Read-only estimate, calculated on the serialized worker, not the UI.
    @Synchronized
    fun storage(voice:String):ReaderNeuralInstallPresentation.Storage? {
        val ids=voices[voice]?:return null
        if(ids.isEmpty() || ids.distinct().size!=ids.size)return null
        val sizes=linkedMapOf<String,Long>()
        for(id in ids) {
            val pins=packages[id]?:return null
            if(!id.matches(Regex("[a-f0-9]{64}")) || pins.any{it.version!=id || !ReaderNeuralTransferPolicy.validSource(it.source)})return null
            sizes[id]=ReaderNeuralModelVerifier.requiredBytes(pins.map{it.artifact})?:return null
        }
        val required=needed(ids,sizes)?:return null
        val free=availableBytes()
        if(free<0)return null
        return ReaderNeuralInstallPresentation.Storage(required,free)
    }
    // Metadata is an intent, never an approval or proof of installation.
    @Synchronized
    fun pending():ReaderNeuralPackageRegistry.State {
        val record=ReaderNeuralPackageRegistry.readPending(root)
        if(record !is ReaderNeuralPackageRegistry.State.Ready)return record
        val entries=record.snapshot.references
        if(entries.size>1 || entries.any{(voice,ids)->voices[voice]?.toSet()!=ids})return ReaderNeuralPackageRegistry.State.Invalid
        return record
    }
    private fun clearPending():Boolean {
        val state=pending()
        return state!=ReaderNeuralPackageRegistry.State.Invalid &&
            ReaderNeuralPackageRegistry.writePending(root,state,ReaderNeuralPackageRegistry.Snapshot(emptyMap()))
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
        var state=ReaderNeuralPackageRegistry.read(root)
        if(state==ReaderNeuralPackageRegistry.State.Invalid)return Outcome.CLEANUP_REQUIRED
        val journal=pending()
        if(journal==ReaderNeuralPackageRegistry.State.Invalid)return Outcome.CLEANUP_REQUIRED
        val existing=(journal as? ReaderNeuralPackageRegistry.State.Ready)?.snapshot?.references.orEmpty()
        if(existing.isNotEmpty() && existing.keys!=setOf(voice))return Outcome.RESTART_REQUIRED
        val required=needed(ids,sizes)?:return Outcome.CLEANUP_REQUIRED
        if(availableBytes()<required)return Outcome.INSUFFICIENT_SPACE
        // Initialize an empty registry only when no package root exists.
        // Missing metadata with existing packages never implies ownership.
        if(state==ReaderNeuralPackageRegistry.State.Missing &&
            !Files.exists(File(root,"packages").toPath(),LinkOption.NOFOLLOW_LINKS)){
            val empty=ReaderNeuralPackageRegistry.Snapshot(emptyMap())
            if(!ReaderNeuralPackageRegistry.write(root,state,empty))return Outcome.CLEANUP_REQUIRED
            state=ReaderNeuralPackageRegistry.State.Ready(empty)
        }
        val intent=ReaderNeuralPackageRegistry.Snapshot(mapOf(voice to ids.toSet()))
        if(!ReaderNeuralPackageRegistry.writePending(root,journal,intent))return Outcome.CLEANUP_REQUIRED
        val lease=owner.reserve(ids.toSet())?:return Outcome.NOT_APPROVED
        try {
            var done=0L
            for(id in ids) {
                when(stop()){
                    ReaderNeuralInstallCoordinator.Stop.CANCEL -> return cancelPendingInternal(ids)
                    ReaderNeuralInstallCoordinator.Stop.PAUSE -> return Outcome.PAUSED
                    else -> Unit
                }
                val dir=packageRoot(id)?:return Outcome.CLEANUP_REQUIRED
                val coordinator=ReaderNeuralInstallCoordinator.fixture(dir,packages.getValue(id),transport)
                val before=done
                val result=coordinator.run(id,stop){n,_ -> progress(before+n,total)}
                when(result) {
                    ReaderNeuralInstallCoordinator.Outcome.INSTALLED,ReaderNeuralInstallCoordinator.Outcome.ALREADY_INSTALLED -> {
                        done+=sizes.getValue(id);progress(done,total)
                    }
                    ReaderNeuralInstallCoordinator.Outcome.PAUSED -> return Outcome.PAUSED
                    ReaderNeuralInstallCoordinator.Outcome.CANCELLED -> return cancelPendingInternal(ids)
                    ReaderNeuralInstallCoordinator.Outcome.CLEANUP_REQUIRED -> return Outcome.CLEANUP_REQUIRED
                    else -> return Outcome.RESTART_REQUIRED
                }
            }
            when(stop()){
                ReaderNeuralInstallCoordinator.Stop.CANCEL -> return cancelPendingInternal(ids)
                ReaderNeuralInstallCoordinator.Stop.PAUSE -> return Outcome.PAUSED
                else -> Unit
            }
            val refs=(state as? ReaderNeuralPackageRegistry.State.Ready)?.snapshot?.references.orEmpty()
            val next=ReaderNeuralPackageRegistry.Snapshot(refs+(voice to ids.toSet()))
            return if(ReaderNeuralPackageRegistry.write(root,state,next) && clearPending())Outcome.INSTALLED else Outcome.CLEANUP_REQUIRED
        } finally {owner.release(lease)}
    }
    // Only the serialized owner of this transaction may discard its staging.
    // Verified immutable packages are never deleted here, even if unreferenced.
    private fun cancelPendingInternal(ids:List<String>):Outcome {
        var ok=true
        for(id in ids) {
            val parent=File(root,"packages")
            if(!Files.exists(parent.toPath(),LinkOption.NOFOLLOW_LINKS))continue
            if(!Files.isDirectory(root.toPath(),LinkOption.NOFOLLOW_LINKS) ||
               !Files.isDirectory(parent.toPath(),LinkOption.NOFOLLOW_LINKS))return Outcome.CLEANUP_REQUIRED
            val dir=File(parent,id)
            if(!Files.exists(dir.toPath(),LinkOption.NOFOLLOW_LINKS))continue
            if(!id.matches(Regex("[a-f0-9]{64}")) || !Files.isDirectory(dir.toPath(),LinkOption.NOFOLLOW_LINKS))return Outcome.CLEANUP_REQUIRED
            if(!ReaderNeuralModelStore(dir).discardAbandonedStages() || !ReaderNeuralCheckpoint.clear(dir))ok=false
        }
        return if(ok && clearPending())Outcome.CANCELLED else Outcome.CLEANUP_REQUIRED
    }
    @Synchronized
    fun cancelPaused(voice:String):Outcome {
        val journal=pending()
        if(journal==ReaderNeuralPackageRegistry.State.Invalid)return Outcome.CLEANUP_REQUIRED
        val ids=voices[voice]?:return Outcome.NOT_APPROVED
        val entries=(journal as? ReaderNeuralPackageRegistry.State.Ready)?.snapshot?.references.orEmpty()
        if(entries[voice]!=ids.toSet())return Outcome.NOT_APPROVED
        return cancelPendingInternal(ids)
    }
    @Synchronized
    fun maintenance():ReaderNeuralRemovalOwner.Summary? {
        if(pending()==ReaderNeuralPackageRegistry.State.Invalid)return null
        return owner.summary()
    }
    @Synchronized
    fun cleanupUnused(expected:Set<String>):ReaderNeuralRemovalOwner.Outcome {
        if(pending()==ReaderNeuralPackageRegistry.State.Invalid)return ReaderNeuralRemovalOwner.Outcome.BLOCKED
        return owner.cleanupUnused(expected)
    }
    @Synchronized
    fun remove(voice:String):ReaderNeuralRemovalOwner.Outcome {
        val journal=pending()
        if(journal==ReaderNeuralPackageRegistry.State.Invalid ||
           (journal as? ReaderNeuralPackageRegistry.State.Ready)?.snapshot?.references?.isNotEmpty()==true)
            return ReaderNeuralRemovalOwner.Outcome.BLOCKED
        return owner.removeVoice(voice)
    }
    /** Only verified package directories; access remains valid while leased. */
    class ReadingAccess internal constructor(
        internal val lease:ReaderNeuralRemovalOwner.Lease,
        val directories:Map<String,File>
    )
    @Synchronized
    fun acquireReadingAccess(voice:String,expectedPackages:Set<String>):ReadingAccess? {
        val ids=expectedPackages.toSet()
        if(pending()==ReaderNeuralPackageRegistry.State.Invalid)return null
        val lease=acquireForReading(voice,ids)?:return null
        return ReadingAccess(lease,ids.associateWith{id->File(root,"packages/$id/model-$id")})
    }
    /** Release only after successful closure of all native handles. */
    @Synchronized
    fun releaseReadingAccess(access:ReadingAccess)=release(access.lease)
    /** Recheck persisted package identity under the same serialized owner. */
    @Synchronized
    fun acquireForReading(voice:String,expectedPackages:Set<String>):ReaderNeuralRemovalOwner.Lease? {
        if(expectedPackages.isEmpty() || voices[voice]?.toSet()!=expectedPackages)return null
        return acquireForReading(voice)
    }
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
