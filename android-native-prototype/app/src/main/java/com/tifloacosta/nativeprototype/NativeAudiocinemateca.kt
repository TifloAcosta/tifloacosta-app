package com.tifloacosta.nativeprototype

import android.util.Base64
import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class NativeCinemaAccountDenied : Exception()
internal data class NativeAudiocinematecaPart(val number: String, val season: String?, val title: String, val url: String) {
    override fun toString() = "Audiocinemateca part"
}
internal data class NativeAudiocinematecaWork(val id: String, val title: String, val category: String,
    val year: String, val genre: String, val language: String, val synopsis: String, val parts: List<NativeAudiocinematecaPart>)

internal object NativeAudiocinemateca {
    private val categories = listOf("peliculas","series","documentales","cortometrajes")
    fun mediaUrl(reference: String): String? {
        if (reference.isBlank() || reference.startsWith("//")) return null
        return runCatching {
            val uri = URI("https://audiocinemateca.com/").resolve(reference)
            require(uri.scheme == "https" && uri.host == "audiocinemateca.com" && uri.userInfo == null &&
                uri.port == -1 && uri.fragment == null)
            uri.toASCIIString()
        }.getOrNull()
    }
    fun decode(json: String): List<NativeAudiocinematecaWork> {
        val root = JSONObject(json)
        val seen = HashSet<String>()
        val works = ArrayList<NativeAudiocinematecaWork>()
        for (category in categories) {
            val rows = root.getJSONArray(category)
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                fun field(key: String) = if (row.isNull(key)) "" else row.optString(key)
                val title = field("titulo").ifBlank { field("Titulo") }
                val id = category + ":" + field("id")
                if (title.isBlank() || field("id").isBlank() || !seen.add(id)) continue
                val parts = ArrayList<NativeAudiocinematecaPart>()
                fun add(ref: String, number: String, season: String?, name: String) {
                    mediaUrl(ref)?.let { parts.add(NativeAudiocinematecaPart(number,season,name,it)) }
                }
                when(category) {
                    "peliculas" -> row.optJSONArray("enlaces")?.let { links ->
                        for (n in 0 until links.length()) add(links.optString(n), (n+1).toString(),null,"")
                    }
                    "series" -> row.optJSONObject("capitulos")?.let { seasons ->
                        for (season in seasons.keys().asSequence().toList().sortedWith(compareBy<String> { it.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it })) {
                            val episodes = seasons.optJSONArray(season) ?: continue
                            for (n in 0 until episodes.length()) {
                                val episode = episodes.optJSONObject(n) ?: continue
                                add(episode.optString("enlace"),episode.optString("capitulo"),season,episode.optString("titulo"))
                            }
                        }
                    }
                    else -> add(field("enlace"),"1",null,"")
                }
                works.add(NativeAudiocinematecaWork(id,title,category,field("anio"),field("genero"),field("idioma"),field("sinopsis"),parts))
            }
        }
        return works
    }
    suspend fun fetch(username: String,password: String): List<NativeAudiocinematecaWork> = withContext(Dispatchers.IO) {
        require(username.isNotBlank() && ':' !in username && password.isNotEmpty())
        val connection = URL("https://audiocinemateca.com/system/files/catalogo/catalogo.json.gz").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 15000
            connection.readTimeout = 45000
            connection.setRequestProperty("Accept-Encoding","identity")
            connection.setRequestProperty("Authorization","Basic " + Base64.encodeToString(("$username:$password").toByteArray(Charsets.UTF_8),Base64.NO_WRAP))
            val code = connection.responseCode
            if (code == 401 || code == 403) throw NativeCinemaAccountDenied()
            check(code == 200)
            val compressed = connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(32768)
                while(true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buffer)
                    if(n<0) break
                    require(out.size()+n <= 32*1024*1024)
                    out.write(buffer,0,n)
                }
                out.toByteArray()
            }
            val decoded = GZIPInputStream(compressed.inputStream()).use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(32768)
                while(true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buffer)
                    if(n<0) break
                    require(out.size()+n <= 128*1024*1024)
                    out.write(buffer,0,n)
                }
                out.toString("UTF-8")
            }
            decode(decoded)
        } finally { connection.disconnect() }
    }
    fun search(works: List<NativeAudiocinematecaWork>, query: String): List<NativeAudiocinematecaWork> {
        fun norm(s: String) = java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"),"").lowercase(java.util.Locale.ROOT).trim()
        val q = norm(query)
        if(q.isEmpty()) return emptyList()
        return works.filter { w -> q.split(Regex("\\s+")).all { it in norm(w.title) } }
            .sortedWith(compareBy<NativeAudiocinematecaWork> { if(norm(it.title)==q) 0 else if(norm(it.title).startsWith(q)) 1 else 2 }.thenBy { norm(it.title) }.thenBy { it.id })
    }
}
