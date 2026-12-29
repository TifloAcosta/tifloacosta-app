package com.tifloacosta.nativeprototype

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.MutableStateFlow
import java.security.MessageDigest

internal data class NativeCinemaSavedEntry(val key:String,val source:String,val title:String,val position:Int,val duration:Int,val updated:Long,val drive:NativeCinemaHit?=null)
internal fun cinemaResumePosition(saved:Int?, legacy:Int, cleared:Boolean):Int =
    (saved ?: if (cleared) 0 else legacy).coerceAtLeast(0)

internal object NativeCinemaSaved {
    private const val LIMIT=300
    private fun prefs(context:Context)=context.getSharedPreferences("native-cinema-saved-v1",Context.MODE_PRIVATE)
    val revision=MutableStateFlow(0)
    fun key(reference:String)=MessageDigest.getInstance("SHA-256").digest(reference.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
    fun driveKey(hit:NativeCinemaHit)=key("drive-cinema:"+hit.source+":"+hit.id)
    private fun encode(e:NativeCinemaSavedEntry)=JSONObject().apply{
        put("key",e.key);put("source",e.source);put("title",e.title);put("position",e.position);put("duration",e.duration);put("updated",e.updated)
        e.drive?.let { h -> put("drive",JSONObject().put("source",h.source).put("id",h.id).put("name",h.name).put("video",h.video).put("folders",JSONArray(h.folders)).put("folderIds",JSONArray(h.folderIds))) }
    }
    private fun decode(j:JSONObject):NativeCinemaSavedEntry {
        val hash=j.getString("key");require(hash.matches(Regex("[a-f0-9]{64}")))
        val drive=j.optJSONObject("drive")?.let { h ->
            fun list(k:String):List<String>{val a=h.getJSONArray(k);require(a.length() in 1..100);return (0 until a.length()).map{a.getString(it)}}
            NativeCinemaHit(h.getString("source"),h.getString("id"),h.getString("name"),list("folders"),h.getBoolean("video"),list("folderIds")).also {
                require(it.source in setOf("audesc-es","audesc-latino")&&NativeCinemaDrive.validId(it.id)&&it.folderIds.all(NativeCinemaDrive::validId)&&driveKey(it)==hash)
            }
        }
        val duration=j.optInt("duration").coerceAtLeast(0)
        return NativeCinemaSavedEntry(hash,j.getString("source").take(100),j.getString("title").take(250),j.optInt("position").coerceIn(0,duration),duration,j.optLong("updated"),drive)
    }
    @Synchronized fun entries(context:Context,favorites:Boolean):List<NativeCinemaSavedEntry> {
        val raw=prefs(context).getString(if(favorites)"favorites" else "history","[]") ?: "[]"
        return runCatching { val a=JSONArray(raw);(0 until minOf(a.length(),LIMIT)).mapNotNull{runCatching{decode(a.getJSONObject(it))}.getOrNull()} }.getOrDefault(emptyList())
    }
    private fun save(context:Context,favorites:Boolean,items:List<NativeCinemaSavedEntry>){
        val a=JSONArray();items.take(LIMIT).forEach{a.put(encode(it))}
        prefs(context).edit().putString(if(favorites)"favorites" else "history",a.toString()).apply()
        revision.value++
    }
    private val suppressed=hashSetOf<String>()
    @Synchronized fun resume(context:Context, reference:String, legacy:Int):Int {
        val id = key(reference)
        val store = prefs(context)
        return cinemaResumePosition(entries(context,false).firstOrNull { it.key == id }?.position,
            legacy, store.getBoolean("historyReset",false) || store.getBoolean("removed:$id",false))
    }

    @Synchronized fun clearHistory(context:Context):Boolean {
        val store = prefs(context)
        val old = store.getString("history","[]") ?: "[]"
        val reset = store.getBoolean("historyReset",false)
        val active = NativeStreamPlaybackService.state.value
        val ids = entries(context,false).map { it.key }.toMutableSet()
        if (active.cinema && active.url.isNotBlank()) ids.add(key(active.url))
        if (!store.edit().putString("history","[]").putBoolean("historyReset",true).commit()) {
            store.edit().putString("history",old).putBoolean("historyReset",reset).apply()
            return false
        }
        suppressed.addAll(ids)
        revision.value++
        return true
    }

    @Synchronized fun allow(reference:String){suppressed.remove(key(reference))}
    @Synchronized fun record(context:Context,reference:String,title:String,position:Int,duration:Int,drive:NativeCinemaHit?){
        if(reference.isBlank()||title.isBlank()||duration<=0)return
        val id=key(reference)
        if(id in suppressed)return
        val source=drive?.source ?: when {
            NativeCinemaPersonalHistory.isReference(reference) -> NativeCinemaPersonalHistory.SOURCE
            reference.startsWith("https://audiocinemateca.com/")->"audiocinemateca"
            else->"external"
        }
        val old=entries(context,false)
        save(context,false,listOf(NativeCinemaSavedEntry(id,source,title.take(250),position.coerceIn(0,duration),duration,System.currentTimeMillis(),drive))+old.filterNot{it.key==id})
    }
    @Synchronized fun toggle(context:Context,hit:NativeCinemaHit){
        val id=driveKey(hit);val old=entries(context,true)
        save(context,true,if(old.any{it.key==id})old.filterNot{it.key==id}else listOf(NativeCinemaSavedEntry(id,hit.source,hit.name,0,0,System.currentTimeMillis(),hit))+old)
    }
    /** Favourite a playable catalogue part without storing its URL, account,
     * or credentials. Opening it always resolves the hash against the current
     * authorized/provider catalogue, just like history. */
    @Synchronized fun togglePart(context: Context, source: String, title: String, reference: String) {
        require(source in setOf("audiocinemateca", "tape-territory", "movies-for-the-blind"))
        require(title.isNotBlank())
        require(if (source == "audiocinemateca") NativeAudiocinemateca.mediaUrl(reference) == reference
            else runCatching {
                val uri = java.net.URI(reference)
                uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null &&
                    uri.port == -1 && uri.fragment == null &&
                    (source != "tape-territory" || uri.host == "tapeterritory.com")
            }.getOrDefault(false))
        val id = key(reference)
        val old = entries(context, true)
        save(context, true, if (old.any { it.key == id }) old.filterNot { it.key == id }
            else listOf(NativeCinemaSavedEntry(id, source, title.take(250), 0, 0, System.currentTimeMillis())) + old)
    }

    @Synchronized fun remove(context:Context,favorites:Boolean,id:String){
        if(!favorites) {
            suppressed.add(id)
            prefs(context).edit().putBoolean("removed:$id",true).apply()
        }
        save(context,favorites,entries(context,favorites).filterNot{it.key==id})
    }
}
