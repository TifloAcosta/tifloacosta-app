package com.tifloacosta.nativeprototype

import androidx.annotation.RequiresApi
import java.io.File
import java.io.RandomAccessFile
import java.net.URL
import java.net.CookieHandler
import java.nio.file.Files
import java.nio.file.LinkOption
import javax.net.ssl.HttpsURLConnection

/** Blocking transport for a single artifact in an exclusively owned private stage.
 * Call on a worker thread. Only reviewed bundled pins may reach this transport.
 * Complete means byte count matched, NOT hash verification or installation.
 */
@RequiresApi(26)
internal object ReaderNeuralModelTransfer {
    sealed class Result {
        data object Complete : Result()
        data class Interrupted(val resume: ReaderNeuralTransferPolicy.Resume?) : Result()
        data object RestartRequired : Result()
    }
    fun transfer(source: String, artifact: ReaderNeuralModelVerifier.Artifact,
                 stage: File, resume: ReaderNeuralTransferPolicy.Resume?,
                 shouldPause: () -> Boolean, progress: (Long, Long) -> Unit): Result =
        transferWith(source,artifact,stage,resume,shouldPause,progress) { URL(it).openConnection() as HttpsURLConnection }

    // Injectable only for deterministic tests; production always opens HTTPS.
    internal fun transferWith(source:String,artifact:ReaderNeuralModelVerifier.Artifact,
        stage:File,resume:ReaderNeuralTransferPolicy.Resume?,shouldPause:()->Boolean,
        progress:(Long,Long)->Unit,connect:(String)->HttpsURLConnection):Result {
        // Match preview transport: do not use an application-wide cookie store.
        if (CookieHandler.getDefault() != null || !ReaderNeuralTransferPolicy.validSource(source) ||
            !ReaderNeuralMagpieRange.validPin(source,artifact.name,artifact.bytes,artifact.sha256) ||
            ReaderNeuralModelVerifier.requiredBytes(listOf(artifact)) == null ||
            !Files.isDirectory(stage.toPath(), LinkOption.NOFOLLOW_LINKS)) return Result.RestartRequired
        val member = ReaderNeuralMagpieRange.member(source,artifact.name,artifact.bytes,artifact.sha256)
        val file = File(stage, artifact.name)
        val offset = resume?.offset ?: 0L
        if (resume != null && (offset <= 0 || offset >= artifact.bytes ||
                ReaderNeuralTransferPolicy.strongETag(resume.etag) == null ||
                !Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) ||
                file.length() != offset)) return Result.RestartRequired
        if (resume == null && Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return Result.RestartRequired
        if (shouldPause()) return Result.Interrupted(resume)
        var conn: HttpsURLConnection? = null
        var output: RandomAccessFile? = null
        var tag: String? = resume?.etag
        var count = offset
        fun interrupted(): Result {
            try { output?.fd?.sync() } catch (_: Exception) { return Result.RestartRequired }
            val savedTag = tag
            return Result.Interrupted(if (savedTag != null && count > 0 && count < artifact.bytes)
                ReaderNeuralTransferPolicy.Resume(count, savedTag) else null)
        }
        try {
            var current = source
            val visited = mutableSetOf(source)
            var hops = 0
            var connection: HttpsURLConnection
            var status: Int
            while (true) {
                if (shouldPause()) return interrupted()
                connection = connect(current)
                conn = connection
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.setRequestProperty("Accept-Encoding", "identity")
                if (member != null) {
                    connection.setRequestProperty("Range", "bytes=${member.start+offset}-${member.end}")
                } else if (resume != null) {
                    connection.setRequestProperty("Range", "bytes=$offset-")
                }
                if (resume != null) connection.setRequestProperty("If-Range", resume.etag)
                status = connection.responseCode
                if (connection.url.toExternalForm() != current) return Result.RestartRequired
                if (status !in 300..399) break
                val next = ReaderNeuralPinnedRedirectPolicy.next(source,current,
                    connection.getHeaderField("Location"),status,hops) ?: return Result.RestartRequired
                if (!visited.add(next)) return Result.RestartRequired
                connection.disconnect()
                conn = null
                current = next
                hops++
            }
            val rawLength = connection.getHeaderField("Content-Length")
            val length = rawLength?.toLongOrNull()
            if (rawLength != null && length == null) return Result.RestartRequired
            val contentRange=connection.getHeaderField("Content-Range")
            val responseTag=connection.getHeaderField("ETag")
            val encoding=connection.getHeaderField("Content-Encoding")
            val accepted = (if(member!=null) ReaderNeuralMagpieRange.accept(member,resume,status,length,contentRange,responseTag,encoding)
                else ReaderNeuralTransferPolicy.accept(artifact.bytes,resume,status,length,contentRange,responseTag,encoding))
                ?: return Result.RestartRequired
            tag = accepted.strongETag
            if (resume == null && !file.createNewFile()) return Result.RestartRequired
            val writer = RandomAccessFile(file, "rw")
            output = writer
            if (writer.length() != offset) return Result.RestartRequired
            writer.seek(offset)
            progress(count, artifact.bytes)
            connection.inputStream.use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (shouldPause()) return interrupted()
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n.toLong() > artifact.bytes - count) return Result.RestartRequired
                    writer.write(buffer, 0, n)
                    count += n
                    progress(count, artifact.bytes)
                }
            }
            if (count != artifact.bytes) return interrupted()
            writer.fd.sync()
            return Result.Complete
        } catch (_: Exception) { return interrupted() }
        finally { runCatching { output?.close() }; conn?.disconnect() }
    }
}
