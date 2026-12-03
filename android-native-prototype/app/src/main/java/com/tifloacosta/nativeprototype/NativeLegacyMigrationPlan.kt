package com.tifloacosta.nativeprototype

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/**
 * Preflight only: no writes to the old or native library. A successful plan
 * is not a completed migration. The old reader must remain available until
 * every record, position and attachment has been verified and committed.
 */
internal object NativeLegacyMigrationPlan {
    data class Source(val id: String, val sha256: String, val relativePath: String, val sizeBytes: Long)
    data class Verified(val source: Source, val file: File, val destinationId: String)

    private val hashPattern = Regex("[0-9a-fA-F]{64}")

    fun destinationId(sourceId: String, sha256: String): String {
        require(sourceId.isNotBlank() && hashPattern.matches(sha256))
        return UUID.nameUUIDFromBytes(
            ("tiflolector-legacy-v1:" + sourceId.length + ":" + sourceId + ":" +
                sha256.lowercase(java.util.Locale.ROOT)).toByteArray(Charsets.UTF_8)
        ).toString()
    }

    /** Reject absolute paths, traversal and symlinks escaping the old root. */
    fun resolve(root: File, relativePath: String): File {
        if (relativePath.isBlank() || File(relativePath).isAbsolute ||
            relativePath.contains('\\') || relativePath.split('/').any { it == ".." || it == "." || it.isEmpty() })
            throw IOException("Invalid legacy relative path")
        val canonicalRoot = root.canonicalFile
        val candidate = File(canonicalRoot, relativePath).canonicalFile
        if (!candidate.path.startsWith(canonicalRoot.path + File.separator) || !candidate.isFile)
            throw IOException("Legacy file missing or outside library")
        return candidate
    }

    /** Stream verification so a large audiobook is not loaded into memory. */
    fun verify(root: File, source: Source): Verified {
        if (!hashPattern.matches(source.sha256) || source.sizeBytes < 0 || source.id.isBlank())
            throw IOException("Invalid legacy source metadata")
        val file = resolve(root, source.relativePath)
        if (file.length() != source.sizeBytes) throw IOException("Legacy size mismatch")
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        file.inputStream().buffered().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                count += n
                if (count > source.sizeBytes) throw IOException("Legacy source changed")
                digest.update(buffer, 0, n)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        if (count != source.sizeBytes || !actual.equals(source.sha256, ignoreCase = true))
            throw IOException("Legacy checksum mismatch")
        return Verified(source, file, destinationId(source.id, actual))
    }
}
