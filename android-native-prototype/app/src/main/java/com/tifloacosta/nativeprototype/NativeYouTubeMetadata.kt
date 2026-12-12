package com.tifloacosta.nativeprototype

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.net.HttpURLConnection
import java.net.URL
import android.net.Uri
import org.json.JSONObject

internal object NativeYouTubeMetadata {
    const val RETENTION=30L*24*60*60*1000
    fun current(stamp:Long,now:Long=System.currentTimeMillis()):Boolean =
        stamp>0 && stamp<=now && now-stamp<RETENTION
    fun videoLink(id:String)="https://youtu.be/"+id
    fun channelLink(id:String)="https://www.youtube.com/channel/"+id

    suspend fun title(id:String,channel:Boolean):String=withContext(Dispatchers.IO){
        require(if(channel)id.matches(Regex("UC[A-Za-z0-9_-]{22}"))else id.matches(Regex("[A-Za-z0-9_-]{11}")))
        val path=if(channel)"channel-details?channelId=" else "video-details?videoId="
        val connection=URL("https://youtube-auth.tifloacosta.com/"+path+Uri.encode(id)).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects=false
        connection.useCaches=false
        connection.connectTimeout=15000
        connection.readTimeout=20000
        connection.setRequestProperty("Origin","https://tifloacosta.com")
        connection.setRequestProperty("Accept","application/json")
        try{
            check(connection.responseCode==200)
            val bytes=connection.inputStream.use{NativeReaderFormats.readBounded(it,256*1024)}
            coroutineContext.ensureActive()
            val item=JSONObject(bytes.toString(Charsets.UTF_8))
            check(item.getString("id")==id)
            item.getString("title").trim().take(500).also{check(it.isNotBlank())}
        }finally{connection.disconnect()}
    }

    fun refreshCopy(language:String):String=when(language){
        "en"->"Refresh YouTube details"
        "fr"->"Actualiser les données YouTube"
        "de"->"YouTube-Daten aktualisieren"
        "it"->"Aggiorna dati YouTube"
        "pt"->"Atualizar dados do YouTube"
        else->"Actualizar datos de YouTube"
    }
}
