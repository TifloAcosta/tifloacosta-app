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
    internal enum class Failure { LIMITED, CONFIGURATION, PERMISSION, REMOVED, UNAVAILABLE }
    internal class HttpFailure(val kind: Failure): java.io.IOException("Public Drive request failed")
    internal fun classify(status: Int, body: ByteArray = ByteArray(0)): Failure? {
        if (status in 200..299) return null
        if (status == 404 || status == 410) return Failure.REMOVED
        if (status == 429) return Failure.LIMITED
        if (status == 401) return Failure.CONFIGURATION
        val reasons = mutableSetOf<String>()
        if (body.size <= 64 * 1024) {
            val error = runCatching { JSONObject(body.toString(Charsets.UTF_8)).optJSONObject("error") }.getOrNull()
            for (field in listOf("errors", "details")) {
                val entries = error?.optJSONArray(field) ?: continue
                for (i in 0 until entries.length()) {
                    entries.optJSONObject(i)?.optString("reason")?.lowercase(java.util.Locale.ROOT)?.let(reasons::add)
                }
            }
        }
        if (reasons.any { it in setOf("ratelimitexceeded","userratelimitexceeded","dailylimitexceeded",
                "downloadquotaexceeded","quotaexceeded","sharingratelimitexceeded","rate_limit_exceeded",
                "resource_exhausted","quota_exceeded") }) return Failure.LIMITED
        if (reasons.any { it in setOf("keyinvalid","accessnotconfigured","iprefererblocked","billingnotactive",
                "api_key_invalid","api_key_service_blocked","api_key_android_app_blocked",
                "api_key_http_referrer_blocked","api_key_ip_address_blocked","service_disabled") }) return Failure.CONFIGURATION
        if (status == 403 && reasons.any { it in setOf("insufficientfilepermissions","appnotauthorizedtofile",
                "cannotdownloadfile","filenotdownloadable","downloadrestrictedforrevision") }) return Failure.PERMISSION
        return Failure.UNAVAILABLE
    }
    internal fun httpFailure(connection: HttpsURLConnection, status: Int): HttpFailure {
        val body = runCatching {
            connection.errorStream?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (out.size() <= 64 * 1024) {
                    val n = input.read(buffer, 0, minOf(buffer.size, 64 * 1024 + 1 - out.size()))
                    if (n <= 0) break
                    out.write(buffer,0,n)
                }
                out.toByteArray()
            } ?: ByteArray(0)
        }.getOrDefault(ByteArray(0))
        return HttpFailure(classify(status,body) ?: Failure.UNAVAILABLE)
    }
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
    private data class Alias(val parent: String, val id: String, val folder: Boolean, val binding: String)
    private val latinoAliases = listOf(
        Alias("1DEmHUN-xBHxhTlfyYVFGvPW9SThjpSiZ","17GZZao6FwH587yIJyUWO5exe0Z73RdEr",true,"888a17cc67457a75ad26b719be1b3cffca7a88c71ed612a91541d0b32ad00632"),
        Alias("174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO","1VbQc07vPHPZQuy7wzzlK5lUnXOZFCXyX",true,"3f0a11412c85b289bac1236347a6a7d28fee5c3fedda2e643e8a0704f870041c"),
        Alias("174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO","1ys-vyz4idwHMElbpeADiwyJPRXqz3egN",true,"204fa37a6fc55315814cddabf79ea126beee37b16a210736613cb7f172d13995"),
        Alias("1Of68gI_DTRW_qnZk2ANEbu5xtV4FlU8Q","1_O-8s6awur8s3-QdjAmFGQiTA5B89oTS",true,"807db62bacbebd8930044218b9a8279a895ab8078a4d6cb0f55444f397daa329"),
        Alias("1jy2k1_LbEXbyikNpe_lRzABhOj4nqbUP","1EYiOXwRPZSTPNKf0Qj2fKvDTavH_x6Lx",true,"7cdb2974b9c67b92b5bc6db487861a1f911136a6effc3f61c91f877c56c260e0"),
        Alias("1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7","1Fws7_AkPIxLlYVn759ncwTRZFl9o39RR",false,"1ee5bddd75d4a8fcb0782ab1db3b9111d97894bac9840d1091d5adf301012fd1"),
        Alias("1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7","1hDRCaBccXcm1sHjb7GeySjRo5w4ANK92",false,"e79ec320cac57af7eb4a4ce65b8a99af3b904117e7500a7f25dc051e39b10041"),
        Alias("1SipnhsAP4k91valcRGFjsNoZRBXMS62a","1AzxSTd8iyL7RWcbG_1Qr7IKo9waq3c15",true,"cb45e00cf5dda0334dac947c6265d54a4c9a3b344fbd5fe2ef5086182c396f3b"),
        Alias("1SipnhsAP4k91valcRGFjsNoZRBXMS62a","1Iy0gyvt5tHGdcKhZHJ45e5NAgRSFunW7",true,"e0ca48ce59d80073e18b1445ad3ebb857c21b340691973c4af6a16e3deb9cbba")
    )
    private fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
    internal fun approvedAlias(source: String, root: String, approvedRoot: String, parent: String, target: String, folder: Boolean): String? {
        if(source != "audesc-latino" || root != approvedRoot || !validId(root) || !validId(target)) return null
        return latinoAliases.singleOrNull { it.parent == parent && it.folder == folder && digest(it.id+"\n"+target)==it.binding }?.id
    }
    fun validId(id: String) = idPattern.matches(id)
    internal data class ValidatedMedia(val size: Long, val resourceKeys: Map<String,String>) {
        override fun toString() = "Validated Drive media"
    }
    internal fun resourceHeader(keys: Map<String,String>): String {
        require(keys.size <= 201 && keys.all { (id,key) -> validId(id) && validId(key) })
        return keys.entries.joinToString(",") { (id,key) -> "$id/$key" }
    }
    private fun readKey(meta: JSONObject, field: String): String? =
        if(meta.isNull(field)) null else meta.getString(field).also { require(validId(it)) }

    fun connection(config: Config, id: String, media: Boolean, keys: Map<String,String> = emptyMap()): HttpsURLConnection {
        require(validId(id) && keyPattern.matches(config.key))
        val query = if(media) "alt=media" else "fields=id,name,mimeType,parents,trashed,size,capabilities(canDownload),resourceKey,shortcutDetails(targetId,targetMimeType,targetResourceKey)"
        return (URL("https://www.googleapis.com/drive/v3/files/$id?$query&supportsAllDrives=true").openConnection() as HttpsURLConnection).apply {
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 10000
            readTimeout = 15000
            setRequestProperty("X-Goog-Api-Key",config.key)
            setRequestProperty("X-Android-Package",config.packageName)
            setRequestProperty("X-Android-Cert",config.certificate)
            setRequestProperty("Accept-Encoding","identity")
            if(keys.isNotEmpty()) setRequestProperty("X-Goog-Drive-Resource-Keys",resourceHeader(keys))
        }
    }
    /** Validate live metadata; a nonphysical edge must first prove an approved alias.
     * Resource keys are accepted only from validated live metadata. */
    fun validateNode(id: String, parent: String?, folder: Boolean, meta: JSONObject): Long {
        require(meta.getString("id") == id && !meta.optBoolean("trashed",true))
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
    private suspend fun metadata(config: Config, id: String, keys: Map<String,String>): JSONObject = withContext(Dispatchers.IO) {
        val c = connection(config,id,false,keys)
        try {
            val status = c.responseCode
            if (status != 200) throw httpFailure(c,status)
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
            JSONObject(data)
        } finally { c.disconnect() }
    }
    // Drive may omit parents for link-shared files. A live listing scoped to
    // the already verified parent is positive membership evidence; absence
    // of both forms of evidence remains a hard rejection.
    private suspend fun listedChild(config: Config, parent: String, id: String, keys: Map<String,String>): Boolean = withContext(Dispatchers.IO) {
        require(validId(parent) && validId(id))
        val q = java.net.URLEncoder.encode("'$parent' in parents and trashed = false","UTF-8")
        var cursor: String? = null
        val seen = hashSetOf<String>()
        repeat(200) {
            coroutineContext.ensureActive()
            val suffix = cursor?.let { "&pageToken="+java.net.URLEncoder.encode(it,"UTF-8") }.orEmpty()
            val c = (URL("https://www.googleapis.com/drive/v3/files?q=$q&fields=nextPageToken,incompleteSearch,files(id)&pageSize=1000&supportsAllDrives=true&includeItemsFromAllDrives=true$suffix").openConnection() as HttpsURLConnection)
            try {
                c.instanceFollowRedirects=false
                c.connectTimeout=10000
                c.readTimeout=15000
                c.setRequestProperty("X-Goog-Api-Key",config.key)
                c.setRequestProperty("X-Android-Package",config.packageName)
                c.setRequestProperty("X-Android-Cert",config.certificate)
                if(keys.isNotEmpty()) c.setRequestProperty("X-Goog-Drive-Resource-Keys",resourceHeader(keys))
                val status = c.responseCode
                if (status != 200) throw httpFailure(c,status)
                val response = c.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val buffer = CharArray(4096)
                    val out = StringBuilder()
                    while(true) {
                        coroutineContext.ensureActive()
                        val n = reader.read(buffer)
                        if(n<0) break
                        require(out.length+n <= 2_000_000)
                        out.append(buffer,0,n)
                    }
                    JSONObject(out.toString())
                }
                check(!response.optBoolean("incompleteSearch",false))
                val files=response.getJSONArray("files")
                if((0 until files.length()).any { files.getJSONObject(it).getString("id")==id }) return@withContext true
                cursor=response.optString("nextPageToken","").takeIf { it.isNotBlank() }
                if(cursor==null) return@withContext false
                require(cursor!!.length<2048 && seen.add(cursor!!))
            } finally { c.disconnect() }
        }
        false
    }
    internal data class LiveFolderPage(
        val listing: NativeCinemaFolderListing,
        val nextCursor: String?,
        val incomplete: Boolean
    )

    /** Only physical children of an independently validated public folder are listed.
     * Shortcuts are deliberately not followed in this browser; the index route still
     * resolves individually approved aliases through revalidate(). */
    suspend fun listPublicFolder(
        context: Context, source: String, path: List<NativeCinemaIndexedFolder>, cursor: String? = null
    ): LiveFolderPage = withContext(Dispatchers.IO) {
        val config = config(context) ?: throw HttpFailure(Failure.CONFIGURATION)
        val root = approvedRoot(context,source) ?: throw HttpFailure(Failure.CONFIGURATION)
        require(path.size < 100 && (cursor == null || cursor.length in 1..2047))
        val chain = listOf(root) + path.map { it.id }
        require(chain.all(::validId) && chain.distinct().size == chain.size)
        val keys = linkedMapOf<String,String>()
        val names = mutableListOf<String>()
        chain.forEachIndexed { index,id ->
            coroutineContext.ensureActive()
            val parent = chain.getOrNull(index-1)
            val meta = metadata(config,id,keys)
            if(parent != null) {
                val direct = meta.optJSONArray("parents")?.let { p ->
                    (0 until p.length()).any { p.getString(it)==parent }
                } == true
                require(direct || listedChild(config,parent,id,keys))
            }
            validateNode(id,null,true,meta)
            val name = meta.getString("name")
            require(name.length in 1..499)
            names.add(name)
            readKey(meta,"resourceKey")?.let { keys[id]=it }
        }
        val parent = chain.last()
        val q = java.net.URLEncoder.encode("'$parent' in parents and trashed = false","UTF-8")
        val suffix = cursor?.let { "&pageToken="+java.net.URLEncoder.encode(it,"UTF-8") }.orEmpty()
        val c = URL("https://www.googleapis.com/drive/v3/files?q=$q&fields=nextPageToken,incompleteSearch,files(id,name,mimeType,trashed)&pageSize=100&orderBy=folder,name_natural&supportsAllDrives=true&includeItemsFromAllDrives=true$suffix").openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("X-Goog-Api-Key",config.key)
            c.setRequestProperty("X-Android-Package",config.packageName)
            c.setRequestProperty("X-Android-Cert",config.certificate)
            if(keys.isNotEmpty()) c.setRequestProperty("X-Goog-Drive-Resource-Keys",resourceHeader(keys))
            val status = c.responseCode
            if(status != 200) throw httpFailure(c,status)
            val response = c.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(4096)
                val out = StringBuilder()
                while(true) {
                    coroutineContext.ensureActive()
                    val n = reader.read(buffer)
                    if(n<0) break
                    require(out.length+n <= 2_000_000)
                    out.append(buffer,0,n)
                }
                JSONObject(out.toString())
            }
            decodePublicFolderPage(source,chain,names,response,cursor)
        } finally { c.disconnect() }
    }

    internal fun decodePublicFolderPage(
        source: String, chain: List<String>, names: List<String>, response: JSONObject, cursor: String?
    ): LiveFolderPage {
        require(source in setOf("audesc-es","audesc-latino"))
        require(chain.size in 1..100 && chain.size == names.size &&
            chain.all(::validId) && chain.distinct().size == chain.size)
        val folders = mutableListOf<NativeCinemaIndexedFolder>()
        val titles = mutableListOf<NativeCinemaHit>()
        val seen = hashSetOf<String>()
        var incomplete = response.optBoolean("incompleteSearch",false)
        val files = response.getJSONArray("files")
        require(files.length() <= 100)
        val audio = setOf("mp3","m4a","m4b","aac","wav","aif","aiff","caf","flac")
        val video = setOf("mp4","m4v","mov")
        for(i in 0 until files.length()) {
            val item = files.getJSONObject(i)
            val id = item.getString("id")
            val name = item.getString("name")
            val mime = item.getString("mimeType")
            if(!validId(id) || id in chain || !seen.add(id) ||
                name.length !in 1..499 || item.optBoolean("trashed",true)) {
                incomplete = true
                continue
            }
            if(mime == "application/vnd.google-apps.shortcut") {
                incomplete = true
                continue
            }
            if(mime == "application/vnd.google-apps.folder") {
                folders.add(NativeCinemaIndexedFolder(id,name))
                continue
            }
            val ext = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
            if(ext in audio + video && (mime.startsWith("audio/") || mime.startsWith("video/") || mime == "application/octet-stream")) {
                titles.add(NativeCinemaHit(source,id,name,names,ext in video,chain))
            }
        }
        val next = response.optString("nextPageToken","").takeIf { it.isNotBlank() }
        require(next == null || (next.length < 2048 && next != cursor))
        return LiveFolderPage(NativeCinemaFolderListing(folders,titles),next,incomplete)
    }

    suspend fun revalidate(config: Config, hit: NativeCinemaHit, approvedRoot: String): ValidatedMedia = withContext(Dispatchers.IO) {
        require(hit.folderIds.firstOrNull() == approvedRoot && hit.folderIds.size in 1..100)
        require(hit.source in setOf("audesc-es","audesc-latino") && validId(approvedRoot))
        val chain = hit.folderIds + hit.id
        require(chain.distinct().size == chain.size && chain.all(::validId))
        val keys = linkedMapOf<String,String>()
        var size = 0L
        chain.forEachIndexed { index,id ->
            coroutineContext.ensureActive()
            val parent = chain.getOrNull(index-1)
            val folder = index < chain.lastIndex
            val alias = parent?.let { approvedAlias(hit.source,chain.first(),approvedRoot,it,id,folder) }
            // An approved shortcut can provide its target resource key before the target lookup.
            var aliasMime: String? = null
            if(alias != null) {
                val a = metadata(config,alias,keys)
                require(a.getString("id")==alias && !a.optBoolean("trashed",true))
                require(a.getString("mimeType")=="application/vnd.google-apps.shortcut")
                val parents = a.optJSONArray("parents")
                require(parents?.let { p -> (0 until p.length()).any { p.getString(it)==parent } } == true || listedChild(config,parent ?: error("Missing parent"),alias,keys))
                val detail = a.getJSONObject("shortcutDetails")
                require(detail.getString("targetId")==id)
                aliasMime=detail.getString("targetMimeType")
                readKey(a,"resourceKey")?.let { keys[alias]=it }
                readKey(detail,"targetResourceKey")?.let { keys[id]=it }
            }
            val meta = metadata(config,id,keys)
            if(aliasMime!=null) require(aliasMime==meta.getString("mimeType"))
            if(aliasMime==null && parent!=null) {
                val direct=meta.optJSONArray("parents")?.let { p -> (0 until p.length()).any { p.getString(it)==parent } } == true
                require(direct || listedChild(config,parent,id,keys))
            }
            size = validateNode(id,null,folder,meta)
            readKey(meta,"resourceKey")?.let { key ->
                require(keys[id]==null || keys[id]==key)
                keys[id]=key
            }
        }
        ValidatedMedia(size,keys.toMap())
    }
}
