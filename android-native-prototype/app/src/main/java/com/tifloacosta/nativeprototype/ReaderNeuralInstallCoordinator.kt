package com.tifloacosta.nativeprototype

import androidx.annotation.RequiresApi
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** One serialized worker per app-private package root. The root must not be
 * shared with another package or writer. No production model is approved yet.
 * Activation and shared-package registry are deliberately separate.
 */
@RequiresApi(26)
internal class ReaderNeuralInstallCoordinator private constructor(
    private val root: File,
    private val approvals: Map<String,List<ReaderNeuralCheckpoint.Pin>>,
    private val transport: Transfer
) {
    enum class Stop { CONTINUE, PAUSE, CANCEL }
    enum class Outcome { NOT_APPROVED, ALREADY_INSTALLED, INSTALLED, PAUSED, CANCELLED, RESTART_REQUIRED, CLEANUP_REQUIRED }
    fun interface Transfer {
        fun run(pin: ReaderNeuralCheckpoint.Pin, directory: File, resume: ReaderNeuralTransferPolicy.Resume?,
                stop: () -> Boolean, progress: (Long,Long) -> Unit): ReaderNeuralModelTransfer.Result
    }
    companion object {
        // Only reviewed, bundled model approvals can be added here. Never use
        // the research catalog or a remote manifest as an authorization source.
        fun production(root: File): ReaderNeuralInstallCoordinator? =
            if (android.os.Build.VERSION.SDK_INT < 26) null else ReaderNeuralInstallCoordinator(root,emptyMap(),
            Transfer { p,d,r,s,g -> ReaderNeuralModelTransfer.transfer(p.source,p.artifact,d,r,s,g) })
        fun fixture(root: File, pins: List<ReaderNeuralCheckpoint.Pin>, transfer: Transfer) =
            ReaderNeuralInstallCoordinator(root,pins.groupBy { it.version },transfer)
    }
    @Synchronized
    fun run(version: String, stop: () -> Stop, progress: (Long,Long) -> Unit): Outcome {
        val pins = approvals[version] ?: return Outcome.NOT_APPROVED
        val artifacts = pins.map { it.artifact }
        val total = ReaderNeuralModelVerifier.requiredBytes(artifacts) ?: return Outcome.NOT_APPROVED
        if (!version.matches(Regex("[a-z0-9][a-z0-9_-]{0,95}")) ||
            pins.any { it.version != version || !ReaderNeuralTransferPolicy.validSource(it.source) }) return Outcome.NOT_APPROVED
        val installed = File(root,"model-$version")
        if (Files.exists(installed.toPath(),LinkOption.NOFOLLOW_LINKS)) {
            return if (ReaderNeuralModelVerifier.verify(installed,artifacts)) Outcome.ALREADY_INSTALLED
            else Outcome.RESTART_REQUIRED
        }
        val store = ReaderNeuralModelStore(root)
        var recovered: ReaderNeuralModelStore.Recovery? = null
        var recoveredPin: ReaderNeuralCheckpoint.Pin? = null
        for (pin in pins) {
            val r = store.recover(pin,artifacts)
            if (r != null) { recovered = r; recoveredPin = pin; break }
        }
        val stage = recovered?.stage ?: run {
            if (!store.discardAbandonedStages() || !ReaderNeuralCheckpoint.clear(root)) return Outcome.CLEANUP_REQUIRED
            if (stop() == Stop.CANCEL) return Outcome.CANCELLED
            if (stop() == Stop.PAUSE) return Outcome.RESTART_REQUIRED
            store.begin(version,artifacts) ?: return Outcome.RESTART_REQUIRED
        }
        fun discard(outcome: Outcome): Outcome {
            val removed = store.cancel(stage)
            val cleared = ReaderNeuralCheckpoint.clear(root)
            return if (removed && cleared) outcome else Outcome.CLEANUP_REQUIRED
        }
        var done = 0L
        for (pin in pins) {
            if (stop() == Stop.CANCEL) return discard(Outcome.CANCELLED)
            val file = File(stage.directory,pin.artifact.name)
            val resume = if (pin == recoveredPin) recovered?.resume else null
            if (resume == null && Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS) &&
                file.length() == pin.artifact.bytes) {
                done += pin.artifact.bytes
                progress(done,total)
                continue // Final commit checks every hash, including recovered files.
            }
            if (stop() == Stop.PAUSE && resume == null) return discard(Outcome.RESTART_REQUIRED)
            val before = done
            val result = transport.run(pin,stage.directory,resume,{ stop() != Stop.CONTINUE },
                { n,_ -> if (n in 0..pin.artifact.bytes) progress(before+n,total) })
            if (stop() == Stop.CANCEL) return discard(Outcome.CANCELLED)
            when (result) {
                ReaderNeuralModelTransfer.Result.Complete -> {
                    done += pin.artifact.bytes
                    if (!ReaderNeuralCheckpoint.clear(root)) return discard(Outcome.CLEANUP_REQUIRED)
                }
                is ReaderNeuralModelTransfer.Result.Interrupted -> {
                    val checkpoint = result.resume ?: return discard(Outcome.RESTART_REQUIRED)
                    val saved = ReaderNeuralCheckpoint.Saved(stage.directory.name,pin,checkpoint)
                    return if (ReaderNeuralCheckpoint.save(root,saved,pin)) Outcome.PAUSED
                    else discard(Outcome.RESTART_REQUIRED)
                }
                ReaderNeuralModelTransfer.Result.RestartRequired -> return discard(Outcome.RESTART_REQUIRED)
            }
        }
        if (stop() == Stop.CANCEL) return discard(Outcome.CANCELLED)
        if (store.commit(stage) == null) return discard(Outcome.RESTART_REQUIRED)
        return if (ReaderNeuralCheckpoint.clear(root)) Outcome.INSTALLED else Outcome.CLEANUP_REQUIRED
    }
}
