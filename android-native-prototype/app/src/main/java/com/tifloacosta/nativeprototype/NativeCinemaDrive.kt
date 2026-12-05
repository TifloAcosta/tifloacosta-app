package com.tifloacosta.nativeprototype

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Public Drive access only. No account tokens, redirects or embedded fallback key. */
internal object NativeCinemaDrive {
    private val idPattern = Regex("[A-Za-z0-9_-]{10,200}")
    private val keyPattern = Regex("AIza[A-Za-z0-9_-]{26,196}")
    internal data class Config(val key: String, val packageName: String, val certificate: String) {
        override fun toString() = "Cinema Drive configuration"
    }
    fun config(context: Context): Config? {
        val key = context.getString(R.string.tiflo_cinema_drive_key)
        if (!keyPattern.matches(key)) return null
        @Suppress("DEPRECATION")
        val info = if (Build.VERSION.SDK_INT >= 28) context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            else context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        @Suppress("DEPRECATION")
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        val signature = signatures?.singleOrNull() ?: return null
        val sha = MessageDigest.getInstance("SHA-1").digest(signature.toByteArray()).joinToString("") { "%02X".format(it.toInt() and 255) }
        return Config(key,context.packageName,sha)
    }
    fun approvedRoot(context: Context, source: String): String? {
        val resource = when(source) {
            "audesc-es" -> R.string.tiflo_cinema_root_es
            "audesc-latino" -> R.string.tiflo_cinema_root_latino
            else -> return null
        }
        return context.getString(resource).takeIf(::validId)
    }
    fun validId(id: String) = idPattern.matches(id)
    fun connection(config: Config, id: String, media: Boolean): HttpsURLConnection {
        require(validId(id) && keyPattern.matches(config.key))
        val query = if(media) "alt=media" else "fields=id,name,mimeType,parents,trashed,size,capabilities(canDownload),resourceKey"
        return (URL("https://www.googleapis.com/drive/v3/files/$id?$query&supportsAllDrives=true").openConnection() as HttpsURLConnection).apply {
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 10000
            readTimeout = 15000
            setRequestProperty("X-Goog-Api-Key",config.key)
            setRequestProperty("X-Android-Package",config.packageName)
            setRequestProperty("X-Android-Cert",config.certificate)
            setRequestProperty("Accept-Encoding","identity")
        }
    }
    /** Reject missing parent evidence, changed media, shortcuts and resource-key items.
     * Approved shortcut traversal needs a separate explicit policy, not a bypass. */
    fun validateNode(id: String, parent: String?, folder: Boolean, meta: JSONObject): Long {
        require(meta.getString("id") == id && !meta.optBoolean("trashed",true) && meta.isNull("resourceKey"))
        val mime = meta.getString("mimeType")
        if (parent != null) {
            val parents = meta.getJSONArray("parents")
            require((0 until parents.length()).any { parents.getString(it) == parent })
        }
        if (folder) { require(mime == "application/vnd.google-apps.folder"); return 0 }
        require(mime.startsWith("audio/") || mime.startsWith("video/") || mime == "application/octet-stream")
        require(meta.getJSONObject("capabilities").getBoolean("canDownload"))
        return meta.getString("size").toLong().also { require(it in 1..2_000_000_000L) }
    }
    suspend fun revalidate(config: Config, hit: NativeCinemaHit, approvedRoot: String): Long = withContext(Dispatchers.IO) {
        require(hit.folderIds.firstOrNull() == approvedRoot && hit.folderIds.size in 1..100)
        require(hit.source in setOf("audesc-es","audesc-latino") && validId(approvedRoot))
        val chain = hit.folderIds + hit.id
        require(chain.distinct().size == chain.size && chain.all(::validId))
        var size = 0L
        chain.forEachIndexed { index,id ->
            coroutineContext.ensureActive()
            val c = connection(config,id,false)
            try {
                check(c.responseCode == 200)
                val data = c.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        require(out.size()+n <= 2_000_000)
                        out.write(buffer,0,n)
                    }
                    out.toString("UTF-8")
                }
                size = validateNode(id,chain.getOrNull(index-1),index < chain.lastIndex,JSONObject(data))
            } finally { c.disconnect() }
        }
        size
    }
}
