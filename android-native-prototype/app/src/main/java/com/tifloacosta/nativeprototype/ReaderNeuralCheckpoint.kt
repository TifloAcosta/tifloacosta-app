package com.tifloacosta.nativeprototype

import androidx.annotation.RequiresApi
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/** One resumable partial artifact in the private model root. Metadata is not
 * approval. Revalidate against the current reviewed manifest on every restore.
 * Call with exclusive ownership of the root and a closed, synced data writer.
 */
@RequiresApi(26)
internal object ReaderNeuralCheckpoint {
    data class Pin(val version: String, val source: String, val artifact: ReaderNeuralModelVerifier.Artifact)
    data class Saved(val stageName: String, val pin: Pin, val resume: ReaderNeuralTransferPolicy.Resume)
    private const val name = ".transfer-checkpoint.json"
    private const val maxBytes = 16 * 1024L
    private val stagePattern = Regex("\\.stage-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
    private val versionPattern = Regex("[a-z0-9][a-z0-9_-]{0,95}")

    private fun valid(root: File, value: Saved, expected: Pin): Boolean {
        if (value.pin != expected || !versionPattern.matches(expected.version) ||
            !stagePattern.matches(value.stageName) || expected.source.length > 4096 ||
            !ReaderNeuralTransferPolicy.validSource(expected.source) ||
            ReaderNeuralModelVerifier.requiredBytes(listOf(expected.artifact)) == null ||
            value.resume.offset <= 0 || value.resume.offset >= expected.artifact.bytes ||
            value.resume.etag.length > 1024 ||
            ReaderNeuralTransferPolicy.strongETag(value.resume.etag) == null) return false
        val base = root.toPath()
        val stage = base.resolve(value.stageName)
        val file = stage.resolve(expected.artifact.name)
        return Files.isDirectory(base, LinkOption.NOFOLLOW_LINKS) &&
            Files.isDirectory(stage, LinkOption.NOFOLLOW_LINKS) &&
            Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) &&
            Files.size(file) == value.resume.offset
    }

    fun save(root: File, value: Saved, expected: Pin): Boolean = try {
        if (!valid(root, value, expected)) false else {
            val a = expected.artifact
            val data = JSONObject().put("schema",1).put("stage",value.stageName)
                .put("version",expected.version).put("source",expected.source)
                .put("name",a.name).put("bytes",a.bytes).put("sha256",a.sha256)
                .put("offset",value.resume.offset).put("etag",value.resume.etag)
                .toString().toByteArray(Charsets.UTF_8)
            if (data.size.toLong() > maxBytes) false else {
                val temp = Files.createTempFile(root.toPath(), ".checkpoint-", ".tmp")
                try {
                    FileOutputStream(temp.toFile()).use { it.write(data); it.fd.sync() }
                    Files.move(temp, root.toPath().resolve(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    true
                } finally { Files.deleteIfExists(temp) }
            }
        }
    } catch (_: Exception) { false }

    fun load(root: File, expected: Pin): Saved? = try {
        val path = root.toPath().resolve(name)
        if (!Files.isDirectory(root.toPath(), LinkOption.NOFOLLOW_LINKS) ||
            !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) ||
            Files.size(path) !in 1..maxBytes) null else {
            val data = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { it.readBytes() }
            val j = JSONObject(data.toString(Charsets.UTF_8))
            val saved = Saved(j.getString("stage"), Pin(j.getString("version"),j.getString("source"),
                ReaderNeuralModelVerifier.Artifact(j.getString("name"),j.getLong("bytes"),j.getString("sha256"))),
                ReaderNeuralTransferPolicy.Resume(j.getLong("offset"),j.getString("etag")))
            saved.takeIf { j.getInt("schema") == 1 && valid(root,it,expected) }
        }
    } catch (_: Exception) { null }

    fun clear(root: File): Boolean = try {
        if (!Files.isDirectory(root.toPath(), LinkOption.NOFOLLOW_LINKS)) false
        else { Files.deleteIfExists(root.toPath().resolve(name)); true }
    } catch (_: Exception) { false }
}
