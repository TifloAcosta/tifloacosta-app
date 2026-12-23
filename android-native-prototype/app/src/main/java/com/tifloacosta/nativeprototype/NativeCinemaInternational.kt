package com.tifloacosta.nativeprototype

import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.time.OffsetDateTime
import java.text.Normalizer
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class NativeInternationalWork(val id:String,val title:String,val detail:String,val urls:List<String>,val external:Boolean=false,val kind:String?=null)
internal object NativeCinemaInternational {
    private fun safe(url:String,host:String?=null): URI? = runCatching {
        URI(url).also { require(it.scheme=="https" && !it.host.isNullOrBlank() && it.userInfo==null && it.port==-1 && it.fragment==null && (host==null || it.host==host)) }
    }.getOrNull()
    private suspend fun read(url:String,limit:Int):String=withContext(Dispatchers.IO){
        val c=URL(url).openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects=false;c.connectTimeout=15000;c.readTimeout=30000
            check(c.responseCode==200)
            c.inputStream.use { input ->
                val out=java.io.ByteArrayOutputStream(); val buf=ByteArray(16384)
                while(true){coroutineContext.ensureActive();val n=input.read(buf);if(n<0)break;require(out.size()+n<=limit);out.write(buf,0,n)}
                out.toString("UTF-8")
            }
        }finally{c.disconnect()}
    }
    fun tape(json:String):List<NativeInternationalWork>{
        val films=JSONObject(json).getJSONArray("films")
        val results=mutableListOf<NativeInternationalWork>();val seen=HashSet<String>()
        for(i in 0 until films.length()){
            val f=films.getJSONObject(i);val slug=f.optString("slug");val title=f.optString("title")
            if(!slug.matches(Regex("[a-z0-9-]+"))||title.isBlank()||slug in seen)continue
            val v=f.optJSONArray("versions")?:continue
            for(j in 0 until v.length()){
                val row=v.optJSONObject(j)?:continue
                val u=safe(row.optString("url"),"tapeterritory.com")?:continue
                if(row.optString("id")=="described"&&u.path=="/apple/$slug/described.m3u8"){
                    seen.add(slug);results.add(NativeInternationalWork(slug,title,listOf(f.optString("year"),f.optString("synopsis")).filter{it.isNotBlank()}.joinToString(" · "),listOf(u.toASCIIString()),kind="peliculas"));break
                }
            }
        }
        require(results.isNotEmpty());return results
    }
    /** Resolve the exact downloadable described soundtrack from the publisher's film page.
     * Do not infer the audio URL from the HLS manifest or reconstruct a media filename. */
    fun tapeSoundtrack(html:String):String? {
        val pattern=Regex("""(?is)<a\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>\s*Download the soundtrack\s*</a>""")
        val urls=pattern.findAll(html).mapNotNull{match->
            val href=match.groupValues[1].replace("&amp;","&")
            val resolved=runCatching{URI("https://tapeterritory.com/").resolve(href).toASCIIString()}.getOrNull()?:return@mapNotNull null
            val url=safe(resolved,"tapeterritory.com")?:return@mapNotNull null
            if(url.path.matches(Regex("/restored-audio/[A-Za-z0-9_.-]+[.]described[.]m4a")))url.toASCIIString() else null
        }.distinct().toList()
        return urls.singleOrNull()
    }

    suspend fun tapeSoundtrack(work:NativeInternationalWork):String? {
        require(work.id.matches(Regex("[a-z0-9-]+")) && work.urls==listOf("https://tapeterritory.com/apple/"+work.id+"/described.m3u8"))
        return tapeSoundtrack(read("https://tapeterritory.com/film/"+work.id,1_000_000))
    }

    fun arte(json:String,now:Long):List<NativeInternationalWork>{
        val programs=JSONObject(json).getJSONArray("programs");val seen=HashSet<String>();val out=mutableListOf<NativeInternationalWork>()
        for(i in 0 until programs.length()){
            val p=programs.getJSONObject(i);val id=p.optString("programId");val title=p.optString("title")
            val u=safe(p.optString("url"),"www.arte.tv")?:continue
            if(!u.path.startsWith("/fr/videos/")||id.isBlank()||title.isBlank())continue
            val begin=runCatching{OffsetDateTime.parse(p.optString("videoRightsBegin")).toInstant().toEpochMilli()}.getOrNull()?:continue
            val end=runCatching{OffsetDateTime.parse(p.optString("videoRightsEnd")).toInstant().toEpochMilli()}.getOrNull()?:continue
            if(now<begin||now>=end||!seen.add(id))continue
            out.add(NativeInternationalWork(id,title,p.optString("productionYear"),listOf(u.toASCIIString()),true,NativeCinemaSearchRules.arteKind(p.optString("genrePresse"))))
        }
        return out
    }
    fun movies(xml:String):List<NativeInternationalWork>{
        val parser=android.util.Xml.newPullParser()
        parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_DOCDECL,false)
        parser.setInput(java.io.StringReader(xml))
        data class Part(val n:Int,val total:Int,val title:String,val url:String)
        val grouped=linkedMapOf<String,MutableList<Part>>()
        var inItem=false;var title="";var url=""
        val pattern=Regex(",?\\s+part\\s+(\\d+)\\s+of\\s+(\\d+)\\s*$",RegexOption.IGNORE_CASE)
        while(parser.eventType!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT){
            when(parser.eventType){
                org.xmlpull.v1.XmlPullParser.START_TAG->when(parser.name){
                    "item"->{inItem=true;title="";url=""}
                    "title"->if(inItem)title=parser.nextText()
                    "enclosure"->if(inItem)url=parser.getAttributeValue(null,"url").orEmpty()
                }
                org.xmlpull.v1.XmlPullParser.END_TAG->if(parser.name=="item"&&inItem){
                    inItem=false
                    val address=safe(url)
                    var name=title.replace(Regex("^episode\\s+\\d+\\s*:\\s*",RegexOption.IGNORE_CASE),"").trim()
                    val match=pattern.find(name)
                    val n=match?.groupValues?.get(1)?.toIntOrNull()?:1
                    val total=match?.groupValues?.get(2)?.toIntOrNull()?:1
                    if(match!=null)name=name.substring(0,match.range.first).trim()
                    if(address!=null&&name.isNotBlank()&&n in 1..total&&total<=100)
                        grouped.getOrPut(norm(name)){mutableListOf()}.add(Part(n,total,name,address.toASCIIString()))
                }
            }
            parser.next()
        }
        val works=grouped.mapNotNull{(id,raw)->
            val parts=raw.distinctBy{it.url}.sortedBy{it.n};val total=parts.first().total
            if(parts.size!=total||parts.any{it.total!=total}||parts.map{it.n}!=(1..total).toList())null
            else NativeInternationalWork(id,parts.first().title,"",parts.map{it.url},kind="peliculas")
        }
        require(works.isNotEmpty());return works.sortedBy{norm(it.title)}
    }
    private fun norm(s:String)=Normalizer.normalize(s,Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"").lowercase(Locale.ROOT).trim()
    fun matches(work:NativeInternationalWork,query:String)=norm(work.title+" "+work.detail).contains(norm(query))
    suspend fun load(id:String):List<NativeInternationalWork> = when(id){
        "tape-territory"->tape(read("https://tapeterritory.com/api/apple/catalog",1000000))
        "movies-for-the-blind"->movies(read("https://media.rss.com/movies-for-the-blind/feed.xml",4000000))
        "arte"->arte(read("https://www.arte.tv/static/opa_static/audiodescription/fr.json",12000000),System.currentTimeMillis())
        else->error("Unsupported")
    }
}
