package com.tifloacosta.nativeprototype

import java.net.URI

/** Pure HTTP response policy, for a URL pinned in a reviewed bundled manifest.
 * No I/O or authorization: callers must never pass research-catalog URLs here.
 */
internal object ReaderNeuralTransferPolicy {
    data class Resume(val offset: Long, val etag: String)
    data class Accepted(val remaining: Long, val strongETag: String?)
    private val etagPattern = Regex("\"[!#-~]+\"")
    fun strongETag(value: String?): String? = value?.takeIf { etagPattern.matches(it) }
    fun validSource(source: String): Boolean = try {
        val u = URI(source)
        u.scheme == "https" && !u.host.isNullOrEmpty() && u.userInfo == null &&
            u.port == -1 && u.rawQuery == null && u.rawFragment == null &&
            !u.rawPath.isNullOrBlank() && u.rawPath != "/" && u.normalize() == u &&
            u.rawPath.matches(Regex("/[A-Za-z0-9_/-]+(?:\\.[A-Za-z0-9_-]+)*")) &&
            !u.rawPath.contains("//")
    } catch (_: Exception) { false }

    fun accept(total: Long, resume: Resume?, status: Int, length: Long?,
               range: String?, etag: String?, encoding: String?): Accepted? {
        if (total <= 0 || (encoding != null && !encoding.equals("identity", true))) return null
        val tag = strongETag(etag)
        if (resume == null) {
            if (status != 200 || range != null || (length != null && length != total)) return null
            return Accepted(total, tag)
        }
        if (resume.offset <= 0 || resume.offset >= total || strongETag(resume.etag) == null ||
            tag != resume.etag || status != 206) return null
        val remaining = total - resume.offset
        if (range != "bytes ${resume.offset}-${total - 1}/$total" ||
            (length != null && length != remaining)) return null
        return Accepted(remaining, tag)
    }
}
