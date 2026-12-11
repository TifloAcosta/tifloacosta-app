package com.tifloacosta.nativeprototype

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** User-selected public channels, not Google subscriptions. */
internal class NativeYouTubeLocalChannels(context:Context) {
    private val file=AtomicFile(File(context.noBackupFilesDir,"native-youtube-local-channels-v1.json"))
    var entries by mutableStateOf(load())
        private set
    private fun load():List<Pair<String,String>> = try {
        val array=file.openRead().use {
            require(file.baseFile.length()<=1_000_000L)
            JSONArray(it.bufferedReader(Charsets.UTF_8).readText())
        }
        (0 until minOf(array.length(),300)).mapNotNull{ index->
            val row=array.optJSONObject(index)?:return@mapNotNull null
            val id=row.optString("id")
            val title=row.optString("title").trim().take(500)
            if(!id.matches(Regex("UC[A-Za-z0-9_-]{22}"))||title.isBlank())null else id to title
        }.distinctBy{it.first}
    }catch(_:Exception){emptyList()}
    private fun persist(next:List<Pair<String,String>>):Boolean{
        val array=JSONArray()
        next.forEach{(id,title)->array.put(JSONObject().put("id",id).put("title",title))}
        val stream=try{file.startWrite()}catch(_:Exception){return false}
        return try{
            stream.write(array.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream);entries=next;true
        }catch(_:Exception){file.failWrite(stream);false}
    }
    fun contains(id:String)=entries.any{it.first==id}
    fun toggle(channel:Pair<String,String>):Boolean{
        if(!channel.first.matches(Regex("UC[A-Za-z0-9_-]{22}")))return false
        if(contains(channel.first))return persist(entries.filterNot{it.first==channel.first})
        if(entries.size>=300||channel.second.isBlank())return false
        return persist(entries+(channel.first to channel.second.trim().take(500)))
    }
    fun clear()=persist(emptyList())
    companion object{
        private var instance:NativeYouTubeLocalChannels?=null
        fun get(context:Context)=instance?:NativeYouTubeLocalChannels(context.applicationContext).also{instance=it}
    }
}

internal fun localChannelCopy(language:String,key:Int):String{
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Canales seguidos sin cuenta Google","Channels followed without a Google account","Chaînes suivies sans compte Google","Verfolgte Kanäle ohne Google-Konto","Canali seguiti senza account Google","Canais seguidos sem conta Google"),
        listOf("Seguir canal en TifloAcosta","Follow channel in TifloAcosta","Suivre la chaîne dans TifloAcosta","Kanal in TifloAcosta folgen","Segui canale in TifloAcosta","Seguir canal no TifloAcosta"),
        listOf("Dejar de seguir en TifloAcosta","Unfollow in TifloAcosta","Ne plus suivre dans TifloAcosta","In TifloAcosta nicht mehr folgen","Non seguire più in TifloAcosta","Deixar de seguir no TifloAcosta"),
        listOf("Novedades de mis canales seguidos","Updates from followed channels","Nouveautés des chaînes suivies","Neuigkeiten verfolgter Kanäle","Novità dei canali seguiti","Novidades dos canais seguidos"),
        listOf("Lista local, independiente de las suscripciones de YouTube.","Local list, separate from YouTube subscriptions.","Liste locale, distincte des abonnements YouTube.","Lokale Liste, unabhängig von YouTube-Abos.","Elenco locale, separato dalle iscrizioni YouTube.","Lista local, independente das subscrições YouTube."),
        listOf("Busca un canal y ábrelo para seguirlo.","Search for a channel and open it to follow it.","Recherchez une chaîne et ouvrez-la pour la suivre.","Suche einen Kanal und öffne ihn, um ihm zu folgen.","Cerca un canale e aprilo per seguirlo.","Procure um canal e abra-o para o seguir."),
        listOf("¿Borrar todos los canales seguidos localmente?","Clear all locally followed channels?","Effacer toutes les chaînes suivies localement ?","Alle lokal verfolgten Kanäle löschen?","Cancellare tutti i canali seguiti localmente?","Limpar todos os canais seguidos localmente?")
    )[key][index]
}
