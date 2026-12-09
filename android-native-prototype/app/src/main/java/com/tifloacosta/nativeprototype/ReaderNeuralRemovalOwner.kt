package com.tifloacosta.nativeprototype

import androidx.annotation.RequiresApi
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.UUID

/** Serialized removal/lease owner for a dedicated private model root.
 * The application must have exactly one owner and route all readers and
 * install jobs through it. Only explicitly verified package directories
 * can be removed. Never scan/delete arbitrary orphan directories.
 */
@RequiresApi(26)
internal class ReaderNeuralRemovalOwner private constructor(
    private val root: File,
    private val known: Map<String,List<ReaderNeuralModelVerifier.Artifact>>
) {
    companion object {
        // Empty until the bundled production approval manifest exists.
        fun production(root:File) = ReaderNeuralRemovalOwner(root,emptyMap())
        fun fixture(root:File,known:Map<String,List<ReaderNeuralModelVerifier.Artifact>>) =
            ReaderNeuralRemovalOwner(root,known.mapValues { it.value.toList() })
    }
    data class Lease internal constructor(val token:UUID)
    enum class Outcome { REMOVED, RETAINED, BLOCKED, CLEANUP_REQUIRED }
    data class Summary(val occupied:Long,val reclaimable:Long,val candidates:Set<String>)
    private val leases = mutableMapOf<Lease,Set<String>>()
    private val digest = Regex("[a-f0-9]{64}")

    private fun directory(id:String): File? {
        if (!digest.matches(id) || id !in known ||
            !Files.isDirectory(root.toPath(),LinkOption.NOFOLLOW_LINKS)) return null
        val packages = File(root,"packages")
        val packageRoot = File(packages,id)
        if (!Files.isDirectory(packages.toPath(),LinkOption.NOFOLLOW_LINKS) ||
            !Files.isDirectory(packageRoot.toPath(),LinkOption.NOFOLLOW_LINKS)) return null
        return File(packageRoot,"model-$id")
    }
    private fun verified(id:String): Boolean {
        val dir = directory(id) ?: return false
        return ReaderNeuralModelVerifier.verify(dir,known.getValue(id))
    }
    /** Acquire before opening a package; release only after closing all handles.
     * Install jobs also acquire a reservation via reserve() before writing.
     */
    @Synchronized
    fun acquire(ids:Set<String>): Lease? {
        if (ids.isEmpty() || ids.any { !verified(it) }) return null
        return reserve(ids)
    }
    @Synchronized
    fun reserve(ids:Set<String>): Lease? {
        if (ids.isEmpty() || ids.any { !digest.matches(it) || it !in known }) return null
        return Lease(UUID.randomUUID()).also { leases[it]=ids.toSet() }
    }
    @Synchronized
    fun release(lease:Lease) { leases.remove(lease) }

    /** Count only known, verified data once, including shared packages. */
    @Synchronized
    fun summary():Summary? {
        if(!Files.isDirectory(root.toPath(),LinkOption.NOFOLLOW_LINKS))return null
        val sizes=linkedMapOf<String,Long>()
        var occupied=0L
        for(id in known.keys){
            if(!verified(id))continue
            val bytes=ReaderNeuralModelVerifier.requiredBytes(known.getValue(id))?:continue
            if(bytes>Long.MAX_VALUE-occupied)return null
            occupied+=bytes;sizes[id]=bytes
        }
        val state=ReaderNeuralPackageRegistry.read(root)
        val journal=ReaderNeuralPackageRegistry.readPending(root)
        if(state==ReaderNeuralPackageRegistry.State.Invalid || journal==ReaderNeuralPackageRegistry.State.Invalid)return null
        val pending=(journal as? ReaderNeuralPackageRegistry.State.Ready)?.snapshot?.references?.values?.flatten()?.toSet().orEmpty()
        val candidates=ReaderNeuralPackageRegistry.removable(state,sizes.keys,leases.values.flatten().toSet(),pending).orEmpty().toSet()
        return Summary(occupied,candidates.sumOf{sizes.getValue(it)},candidates)
    }
    /** Explicit confirmed maintenance; no automatic deletion after lease
     * release, with corrupt/missing metadata, or during an install intent. */
    @Synchronized
    fun cleanupUnused(expected:Set<String>):Outcome {
        val pending=ReaderNeuralPackageRegistry.readPending(root)
        if(pending==ReaderNeuralPackageRegistry.State.Invalid ||
           (pending as? ReaderNeuralPackageRegistry.State.Ready)?.snapshot?.references?.isNotEmpty()==true)return Outcome.BLOCKED
        if(expected.isEmpty() || summary()?.candidates!=expected)return Outcome.BLOCKED
        for(id in expected){
            val dir=directory(id)?:return Outcome.CLEANUP_REQUIRED
            if(!verified(id))return Outcome.CLEANUP_REQUIRED
            try {
                for(a in known.getValue(id))Files.delete(dir.toPath().resolve(a.name))
                Files.delete(dir.toPath())
            }catch(_:Exception){return Outcome.CLEANUP_REQUIRED}
        }
        return Outcome.REMOVED
    }
    /** Persist references first; if cleanup fails, retain files rather than
     * lose another voice's dependencies. No deletion from missing/corrupt state.
     */
    @Synchronized
    fun removeVoice(voice:String): Outcome {
        val state = ReaderNeuralPackageRegistry.read(root)
        val snapshot = (state as? ReaderNeuralPackageRegistry.State.Ready)?.snapshot ?: return Outcome.BLOCKED
        val ids = snapshot.references[voice] ?: return Outcome.BLOCKED
        val active = leases.values.flatten().toSet()
        val remaining = ReaderNeuralPackageRegistry.Snapshot(snapshot.references - voice)
        val candidates = ReaderNeuralPackageRegistry.removable(
            ReaderNeuralPackageRegistry.State.Ready(remaining),ids,active,emptySet()) ?: return Outcome.BLOCKED
        if (!ReaderNeuralPackageRegistry.write(root,state,remaining)) return Outcome.BLOCKED
        var retained = candidates.size != ids.size
        for (id in candidates) {
            // Unknown versions, damaged data and active leases are never removed.
            val dir = directory(id)
            if (dir == null || !verified(id)) { retained=true; continue }
            try {
                for (a in known.getValue(id)) Files.delete(dir.toPath().resolve(a.name))
                Files.delete(dir.toPath())
            } catch (_:Exception) { return Outcome.CLEANUP_REQUIRED }
        }
        return if (retained) Outcome.RETAINED else Outcome.REMOVED
    }
}
