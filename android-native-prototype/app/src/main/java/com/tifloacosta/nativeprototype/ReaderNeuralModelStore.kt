package com.tifloacosta.nativeprototype

import androidx.annotation.RequiresApi
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Private, versioned data store. One owner per private root; no other writer.
 * Staging writers must finish and close files before commit/cancel.
 * No catalog approval, network, activation or installed-version deletion here.
 */
@RequiresApi(26)
internal class ReaderNeuralModelStore(private val root: File) {
    class Stage internal constructor(val directory: File, internal val version: String)
    private val active = mutableMapOf<Stage, List<ReaderNeuralModelVerifier.Artifact>>()
    private val validKey = Regex("[a-z0-9][a-z0-9_-]{0,95}")
    private val stagePattern = Regex("\\.stage-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
    private fun rootValid() = Files.isDirectory(root.toPath(), LinkOption.NOFOLLOW_LINKS)
    private fun destination(version: String) = root.toPath().resolve("model-" + version)

    @Synchronized
    fun begin(version: String, artifacts: List<ReaderNeuralModelVerifier.Artifact>): Stage? {
        val bytes = ReaderNeuralModelVerifier.requiredBytes(artifacts) ?: return null
        if (active.isNotEmpty() || !validKey.matches(version) || !rootValid() || root.usableSpace < bytes ||
            Files.exists(destination(version), LinkOption.NOFOLLOW_LINKS)) return null
        return try {
            val directory = Files.createDirectory(root.toPath().resolve(".stage-" + UUID.randomUUID())).toFile()
            Stage(directory, version).also { active[it] = artifacts.toList() }
        } catch (_: Exception) { null }
    }

    data class Recovery(val stage: Stage, val resume: ReaderNeuralTransferPolicy.Resume)

    /** Restore before abandoned-stage cleanup. Pin and full artifact list must
     * come from the current approved manifest, never persisted metadata.
     * Other files may be complete; all are hash-checked again before commit.
     */
    @Synchronized
    fun recover(pin: ReaderNeuralCheckpoint.Pin,
                artifacts: List<ReaderNeuralModelVerifier.Artifact>): Recovery? {
        val total = ReaderNeuralModelVerifier.requiredBytes(artifacts) ?: return null
        if (active.isNotEmpty() || !rootValid() || pin.artifact !in artifacts ||
            !validKey.matches(pin.version) ||
            Files.exists(destination(pin.version), LinkOption.NOFOLLOW_LINKS)) return null
        return try {
            val saved = ReaderNeuralCheckpoint.load(root,pin) ?: return null
            val dir = File(root,saved.stageName)
            val expected = artifacts.associateBy { it.name }
            var present = 0L
            for (file in dir.listFiles() ?: return null) {
                val a = expected[file.name] ?: return null
                val size = if (a == pin.artifact) saved.resume.offset else a.bytes
                if (!Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS) ||
                    Files.size(file.toPath()) != size || size > total - present) return null
                present += size
            }
            if (root.usableSpace < total - present) return null
            val stage = Stage(dir,pin.version)
            active[stage] = artifacts.toList()
            Recovery(stage,saved.resume)
        } catch (_: Exception) { null }
    }

    /** Publish only verified immutable version data, never overwrite another version. */
    @Synchronized
    fun commit(stage: Stage): File? {
        val artifacts = active[stage] ?: return null
        if (!rootValid()) return null
        val target = destination(stage.version)
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS) ||
            !ReaderNeuralModelVerifier.verify(stage.directory, artifacts)) return null
        return try {
            Files.move(stage.directory.toPath(), target, StandardCopyOption.ATOMIC_MOVE)
            active.remove(stage)
            target.toFile()
        } catch (_: Exception) { null } // Do not fall back to a partial copy.
    }

    @Synchronized
    fun cancel(stage: Stage): Boolean {
        if (stage !in active || !rootValid()) return false
        if (!removeStage(stage.directory)) return false
        active.remove(stage)
        return true
    }

    /** At startup only, before beginning any transfer. Interrupted versions are
     * not visible as installed. Discard abandoned staging; never touch model-*.
     */
    @Synchronized
    fun discardAbandonedStages(): Boolean {
        if (active.isNotEmpty() || !rootValid()) return false
        val entries = root.listFiles() ?: return false
        var success = true
        for (entry in entries.filter { stagePattern.matches(it.name) }) {
            if (!removeStage(entry)) success = false
        }
        return success
    }

    private fun removeStage(file: File): Boolean {
        if (file.parentFile != root || !stagePattern.matches(file.name)) return false
        return try {
            val path = file.toPath()
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return true
            // Files.walk does not follow symbolic links by default.
            Files.walk(path).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
            true
        } catch (_: Exception) { false }
    }
}
