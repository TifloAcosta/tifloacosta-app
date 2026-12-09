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
