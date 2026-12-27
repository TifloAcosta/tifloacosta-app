package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.Collator
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext

internal enum class DownloadProblem { INVALID, FOLDER, YOUTUBE, GOOGLE, UNSAFE, DENIED, NOT_FOUND, WEB_PAGE, TOO_LARGE, EMPTY, HTTP, NETWORK }
internal class DownloadException(val problem: DownloadProblem) : IOException()
internal data class NativeLinkTarget(val original: URI, val transfer: URI, val driveId: String? = null,
    val google: Boolean = false, val suggestedName: String = "archivo")
internal data class NativeLinkAnalysis(val target: NativeLinkTarget, val name: String, val mime: String,
    val length: Long?, val problem: DownloadProblem? = null, val unverified: Boolean = false) {
    val downloadable get() = problem == null || unverified
}
internal data class NativeStoredDownload(val id: String, val file: File)
internal sealed interface NativeTransferResult {
    data class Saved(val entry: NativeStoredDownload) : NativeTransferResult
    data class Confirm(val uri: URI) : NativeTransferResult
}

internal object NativeLinkLogic {
    const val LIMIT = 100L * 1024 * 1024
    private fun fail(p: DownloadProblem): Nothing = throw DownloadException(p)

    fun typeKey(target: NativeLinkTarget): String = when {
        target.driveId != null -> "driveFile"
        target.google -> "googlePdf"
        else -> "https"
    }

    /** Alphabetical display only; never rename, merge or delete distinct downloads. */
    fun sortedDownloads(entries: List<NativeStoredDownload>, language: String): List<NativeStoredDownload> {
        val collator=Collator.getInstance(Locale.forLanguageTag(language))
        return entries.sortedWith { a,b ->
            collator.compare(a.file.name,b.file.name).takeIf { it!=0 } ?: a.id.compareTo(b.id)
        }
    }
    private fun decode(s: String) = URLDecoder.decode(s, "UTF-8")
    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8")
    fun query(uri: URI): Map<String,String> = uri.rawQuery.orEmpty().split('&').filter { it.isNotBlank() }
        .associate { decode(it.substringBefore('=')) to decode(it.substringAfter('=', "")) }
    private fun host(uri: URI) = uri.host.orEmpty().lowercase(Locale.ROOT).trimEnd('.')
    private fun hostIs(h: String, domain: String) = h == domain || h.endsWith("."+domain)
    fun secureUri(raw: String): URI {
        val uri = runCatching { URI(raw.trim().substringBefore('#')) }.getOrNull() ?: fail(DownloadProblem.INVALID)
        val h=host(uri)
        if (!uri.scheme.equals("https", true) || h.isBlank() || uri.userInfo != null ||
            uri.port !in setOf(-1,443)) fail(DownloadProblem.INVALID)
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || '.' !in h)
            fail(DownloadProblem.UNSAFE)
        if (hostIs(h,"youtube.com") || hostIs(h,"youtu.be") || hostIs(h,"youtube-nocookie.com"))
            fail(DownloadProblem.YOUTUBE)
        return uri
    }
    fun target(raw: String): NativeLinkTarget {
        val uri=secureUri(raw)
        val h=host(uri)
        val path=uri.path.orEmpty()
        val q=query(uri)
        if (h in setOf("drive.google.com","www.drive.google.com","drive.usercontent.google.com")) {
            if (path.contains("/folders/") || path.endsWith("/folders")) fail(DownloadProblem.FOLDER)
            val id=Regex("/file/d/([A-Za-z0-9_-]+)(?:/|$)").find(path)?.groupValues?.get(1)
                ?: q["id"]
            if (id.isNullOrBlank() || !id.matches(Regex("[A-Za-z0-9_-]{1,256}"))) fail(DownloadProblem.GOOGLE)
            val key=q["resourcekey"]?.let { "&resourcekey="+encode(it) }.orEmpty()
            return NativeLinkTarget(uri, URI("https://drive.google.com/uc?export=download&id="+encode(id)+key),
                id,true,"archivo")
        }
        if (h=="docs.google.com") {
            val m=Regex("^/(document|spreadsheets|presentation)/d/([A-Za-z0-9_-]+)(?:/|$)").find(path)
                ?: fail(DownloadProblem.GOOGLE)
            val kind=m.groupValues[1]
            val id=m.groupValues[2]
            val key=q["resourcekey"]?.let { "&resourcekey="+encode(it) }.orEmpty()
            return NativeLinkTarget(uri,URI("https://docs.google.com/$kind/d/$id/export?format=pdf"+key),
                google=true,suggestedName="$kind.pdf")
        }
        return NativeLinkTarget(uri,uri,suggestedName=path.substringAfterLast('/').ifBlank { "archivo" })
    }
    fun redirect(target: NativeLinkTarget, uri: URI): URI {
        val safe=secureUri(uri.toASCIIString())
        if (target.google) {
            val h=host(safe)
            if (h !in setOf("drive.google.com","drive.usercontent.google.com","docs.google.com") &&
                !hostIs(h,"googleusercontent.com")) fail(DownloadProblem.DENIED)
        }
        return safe
    }
    fun alternate(target: NativeLinkTarget): URI? = target.driveId?.let {
        URI("https://drive.usercontent.google.com/download?id="+encode(it)+"&export=download"+
            query(target.transfer)["resourcekey"]?.let { k -> "&resourcekey="+encode(k) }.orEmpty())
    }
    fun attachment(disposition: String) = disposition.substringBefore(';').trim().equals("attachment",true)
    fun html(mime: String) = mime.substringBefore(';').trim().lowercase(Locale.ROOT) in
        setOf("text/html","application/xhtml+xml")
    fun permitsHtml(target: NativeLinkTarget, disposition: String): Boolean =
        attachment(disposition) || (!target.google && target.suggestedName.substringAfterLast('.', "")
            .lowercase(Locale.ROOT) in setOf("html","htm","xhtml"))
    fun metadataProblem(target: NativeLinkTarget, code: Int, mime: String, disposition: String, length: Long?): DownloadProblem? =
        when {
            code==401 || code==403 -> DownloadProblem.DENIED
            code==404 || code==410 -> DownloadProblem.NOT_FOUND
            code !in 200..299 || code==206 -> DownloadProblem.HTTP
            length!=null && length>LIMIT -> DownloadProblem.TOO_LARGE
            length==0L || code==204 -> DownloadProblem.EMPTY
            html(mime) && !permitsHtml(target,disposition) -> DownloadProblem.WEB_PAGE
            else -> null
        }
    fun filename(raw: String, mime: String, disposition: String = ""): String {
        val encoded=Regex("filename\\*\\s*=\\s*UTF-8''([^;]+)",RegexOption.IGNORE_CASE).find(disposition)?.groupValues?.get(1)
        val ordinary=Regex("filename\\s*=\\s*(?:\"([^\"]*)\"|([^;]*))",RegexOption.IGNORE_CASE).find(disposition)
            ?.let { it.groupValues[1].ifBlank { it.groupValues[2] } }
        var name=(encoded?.let { runCatching { decode(it.replace("+","%2B")) }.getOrNull() } ?: ordinary ?: raw)
            .substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\p{Cntrl}\\p{Cf}<>:\"|?*]"),"_").trim('.', ' ')
        if (name.isBlank() || name in setOf("uc","download","export","part")) name="archivo"
        val extensions=mapOf("application/pdf" to "pdf","application/epub+zip" to "epub","text/plain" to "txt",
            "text/html" to "html","application/zip" to "zip","image/jpeg" to "jpg","image/png" to "png",
            "image/webp" to "webp","audio/mpeg" to "mp3","audio/mp4" to "m4a","video/mp4" to "mp4",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx")
        if ('.' !in name) extensions[mime.substringBefore(';').lowercase(Locale.ROOT)]?.let { name+="."+it }
        val suffix=name.substringAfterLast('.', "").takeIf { it.length in 1..12 && '.' in name }?.let { "."+it }.orEmpty()
        if (name.toByteArray().size>180) {
            var stem=name.removeSuffix(suffix)
            while ((stem+suffix).toByteArray().size>180) stem=stem.dropLast(1)
            name=stem+suffix
        }
        return name.ifBlank { "archivo" }
    }
    fun confirmation(target: NativeLinkTarget, page: URI, html: String): URI? {
        val id=target.driveId ?: return null
        val allowed=setOf("id","export","confirm","uuid","resourcekey")
        fun validated(uri: URI, values: Map<String,String>): URI? {
            val safe=runCatching { secureUri(uri.toASCIIString()) }.getOrNull() ?: return null
            if (host(safe) !in setOf("drive.google.com","drive.usercontent.google.com") ||
                safe.path !in setOf("/uc","/download") || values.keys.any { it !in allowed } ||
                values["id"]!=id || values["confirm"].isNullOrBlank()) return null
            val v=values.toMutableMap()
            query(target.transfer)["resourcekey"]?.let { v["resourcekey"]=it }
            return URI("https://"+host(safe)+safe.path+"?"+v.entries.joinToString("&") { encode(it.key)+"="+encode(it.value) })
        }
        val doc=Jsoup.parse(html)
        for (form in doc.select("form[action]")) {
            if (form.attr("method").ifBlank { "get" }.lowercase(Locale.ROOT)!="get") continue
            val action=runCatching { page.resolve(form.attr("action")) }.getOrNull() ?: continue
            val values=runCatching { query(action).toMutableMap() }.getOrNull() ?: continue
            for (input in form.select("input[type=hidden][name]")) values[input.attr("name")]=input.attr("value")
            validated(action,values)?.let { return it }
        }
        for (link in doc.select("a[href]")) {
            val uri=runCatching { page.resolve(link.attr("href")) }.getOrNull() ?: continue
            runCatching { validated(uri,query(uri)) }.getOrNull()?.let { return it }
        }
        return null
    }
}

internal class NativeLinkTransfer {
    private data class Response(val uri: URI, val connection: HttpURLConnection) : AutoCloseable {
        val code get()=connection.responseCode
        val mime get()=connection.contentType.orEmpty().substringBefore(';').trim()
        val disposition get()=connection.getHeaderField("Content-Disposition").orEmpty()
        val length get()=connection.getHeaderField("Content-Length")?.toLongOrNull()?.takeIf { it>=0 }
        override fun close()=connection.disconnect()
    }
    private fun connect(target: NativeLinkTarget, address: URI, method: String): Response {
        var uri=address
        repeat(6) {
            uri=NativeLinkLogic.redirect(target,uri)
            try { checkPublicNewsDestination(uri) }
            catch(_: NativeNewsUnsafeDestination) { throw DownloadException(DownloadProblem.UNSAFE) }
            val c=uri.toURL().openConnection() as HttpURLConnection
            c.instanceFollowRedirects=false
            c.connectTimeout=15000
            c.readTimeout=20000
            c.requestMethod=method
            c.setRequestProperty("Accept-Encoding","identity")
            try {
                if(c.responseCode !in setOf(301,302,303,307,308)) return Response(uri,c)
                val location=c.getHeaderField("Location") ?: throw DownloadException(DownloadProblem.HTTP)
                uri=uri.resolve(location)
            } catch(e: Exception) { c.disconnect(); throw e }
            c.disconnect()
        }
        throw DownloadException(DownloadProblem.HTTP)
    }
    suspend fun analyze(raw: String): NativeLinkAnalysis=withContext(Dispatchers.IO) {
        val t=NativeLinkLogic.target(raw)
        try {
            connect(t,t.transfer,"HEAD").use { r ->
                val problem=NativeLinkLogic.metadataProblem(t,r.code,r.mime,r.disposition,r.length)
                val unverified=r.code in setOf(405,501) || (t.driveId!=null && problem in
                    setOf(DownloadProblem.WEB_PAGE,DownloadProblem.DENIED))
                NativeLinkAnalysis(t,NativeLinkLogic.filename(t.suggestedName,r.mime,r.disposition),
                    r.mime,r.length,problem,unverified)
            }
        } catch(e: DownloadException) {
            NativeLinkAnalysis(t,NativeLinkLogic.filename(t.suggestedName,""),"",null,e.problem,
                t.driveId!=null && e.problem==DownloadProblem.DENIED)
        } catch(_: IOException) { NativeLinkAnalysis(t,NativeLinkLogic.filename(t.suggestedName,""),"",null,
            DownloadProblem.NETWORK,true) }
    }
    suspend fun download(t: NativeLinkTarget, store: NativeManagedDownloads, confirmation: URI? = null,
        progress: suspend (Long,Long?) -> Unit): NativeTransferResult=withContext(Dispatchers.IO) {
        val deadline=System.nanoTime()+600_000_000_000L
        var address=confirmation ?: t.transfer
        var triedAlternate=confirmation!=null
        while(true) {
            coroutineContext.ensureActive()
            val opened=try { connect(t,address,"GET") } catch(e: DownloadException) {
                val alternate=if(!triedAlternate && e.problem==DownloadProblem.DENIED) NativeLinkLogic.alternate(t) else null
                if(alternate==null) throw e
                address=alternate
                triedAlternate=true
                continue
            }
            opened.use response@ { r ->
                val problem=NativeLinkLogic.metadataProblem(t,r.code,r.mime,r.disposition,r.length)
                if(problem==DownloadProblem.DENIED && !triedAlternate) {
                    NativeLinkLogic.alternate(t)?.let { address=it; triedAlternate=true; return@response }
                }
                if(problem!=null && problem!=DownloadProblem.WEB_PAGE) throw DownloadException(problem)
                BufferedInputStream(r.connection.inputStream).use { input ->
                    input.mark(4096)
                    val head=ByteArray(4096)
                    val n=input.read(head)
                    input.reset()
                    val prefix=if(n>0) String(head,0,n,Charsets.UTF_8).trimStart('\uFEFF',' ','\r','\n','\t').lowercase(Locale.ROOT) else ""
                    val looksHtml=prefix.startsWith("<!doctype html") || prefix.startsWith("<html") ||
                        prefix.startsWith("<head") || prefix.startsWith("<body")
                    if(problem==DownloadProblem.WEB_PAGE || (looksHtml && !NativeLinkLogic.permitsHtml(t,r.disposition))) {
                        if(t.driveId!=null) {
                            val page=java.io.ByteArrayOutputStream()
                            val b=ByteArray(8192)
                            while(page.size()<1_048_576) {
                                coroutineContext.ensureActive()
                                if(System.nanoTime()>deadline) throw DownloadException(DownloadProblem.NETWORK)
                                val read=input.read(b,0,minOf(b.size,1_048_576-page.size()))
                                if(read<0) break
                                page.write(b,0,read)
                            }
                            NativeLinkLogic.confirmation(t,r.uri,page.toString("UTF-8"))?.let {
                                return@withContext NativeTransferResult.Confirm(it)
                            }
                            if(!triedAlternate) NativeLinkLogic.alternate(t)?.let {
                                address=it; triedAlternate=true; return@response
                            }
                            throw DownloadException(DownloadProblem.DENIED)
                        }
                        throw DownloadException(DownloadProblem.WEB_PAGE)
                    }
                    val name=NativeLinkLogic.filename(t.suggestedName,r.mime,r.disposition)
                    val dir=store.newDirectory()
                    val part=File(dir,".part")
                    val destination=File(dir,name)
                    var saved=false
                    try {
                        var total=0L
                        var last=0L
                        part.outputStream().use { out ->
                            val buffer=ByteArray(64*1024)
                            while(true) {
                                coroutineContext.ensureActive()
                                if(System.nanoTime()>deadline) throw DownloadException(DownloadProblem.NETWORK)
                                val read=input.read(buffer)
                                if(read<0) break
                                total+=read
                                if(total>NativeLinkLogic.LIMIT) throw DownloadException(DownloadProblem.TOO_LARGE)
                                out.write(buffer,0,read)
                                if(total-last>=1024*1024) { progress(total,r.length); last=total }
                            }
                        }
                        if(total==0L) throw DownloadException(DownloadProblem.EMPTY)
                        if(r.length!=null && total!=r.length) throw DownloadException(DownloadProblem.NETWORK)
                        coroutineContext.ensureActive()
                        if(!part.renameTo(destination)) throw IOException()
                        saved=true
                        return@withContext NativeTransferResult.Saved(NativeStoredDownload(dir.name,destination))
                    } finally {
                        if(!saved) { part.delete(); dir.delete() }
                    }
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        throw IOException()
    }
}

/** App-owned copies only. Never scans or deletes Android's public Downloads. */
internal class NativeManagedDownloads(private val context: Context) {
    private val root=File(context.filesDir,"link-downloads")
    private fun validDirectory(dir: File): Boolean = runCatching {
        UUID.fromString(dir.name).toString()==dir.name && dir.isDirectory &&
            dir.canonicalFile==dir.absoluteFile && dir.parentFile==root && root.canonicalFile==root.absoluteFile
    }.getOrDefault(false)
    fun newDirectory(): File {
        if(!root.exists() && !root.mkdirs()) throw IOException()
        if(root.canonicalFile!=root.absoluteFile) throw IOException()
        val dir=File(root,UUID.randomUUID().toString())
        if(!dir.mkdir()) throw IOException()
        return dir
    }
    fun list(): List<NativeStoredDownload> = root.listFiles().orEmpty().filter(::validDirectory).mapNotNull { dir ->
        val file=dir.listFiles()?.singleOrNull()?.takeIf {
            it.name!=".part" && it.isFile && it.canonicalFile==it.absoluteFile
        } ?: return@mapNotNull null
        NativeStoredDownload(dir.name,file)
    }.sortedByDescending { it.file.lastModified() }
    private fun existing(entry: NativeStoredDownload): File =
        list().firstOrNull { it==entry }?.file ?: throw IOException()
    fun uri(entry: NativeStoredDownload): Uri =
        FileProvider.getUriForFile(context,context.packageName+".readerprovider",existing(entry))
    fun remove(entry: NativeStoredDownload): Boolean {
        val file=existing(entry)
        if(!file.delete()) return false
        file.parentFile?.delete()
        return true
    }
}

