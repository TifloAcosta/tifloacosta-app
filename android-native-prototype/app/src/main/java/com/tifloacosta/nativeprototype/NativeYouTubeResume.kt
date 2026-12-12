package com.tifloacosta.nativeprototype

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val retention=30L*24*60*60*1000
internal data class NativeVideoResume(val id:String,val title:String,val seconds:Double,val duration:Double,val updated:Long,val metadataAt:Long=0) {
    fun media()=MediaItem(id,"video",title,"YouTube","https://www.youtube.com/","https://www.youtube.com/watch?v="+id,"","","","")
}
internal object NativeVideoResumePolicy {
    fun position(seconds:Double,duration:Double):Double? {
        if(!seconds.isFinite()||!duration.isFinite()||duration<=0||seconds<0||seconds>duration)return null
        return if(seconds<5||duration-seconds<=5)0.0 else seconds
    }
}
internal class NativeYouTubeResume(context:Context) {
    private val prefs=context.getSharedPreferences("native-youtube-resume-v1",Context.MODE_PRIVATE)
    private val file=AtomicFile(File(context.noBackupFilesDir,"native-youtube-resume-v1.json"))
    var enabled by mutableStateOf(prefs.getBoolean("enabled",false))
        private set
    var consentGeneration by mutableStateOf(0L)
        private set
    // Filter on read; rewrite the filtered list when the app next opens this feature.
    private var needsPrune = true
    var entries by mutableStateOf(if(enabled)load() else emptyList())
        private set
    private fun load():List<NativeVideoResume> = try {
        val array=file.openRead().use {
            require(file.baseFile.length()<=2_000_000L)
            JSONArray(it.bufferedReader(Charsets.UTF_8).readText())
        }
        val now=System.currentTimeMillis()
        (0 until minOf(array.length(),300)).mapNotNull{ index->
            val o=array.optJSONObject(index)?:return@mapNotNull null
            val id=o.optString("id");val title=o.optString("title").trim().take(500)
            val seconds=o.optDouble("seconds");val duration=o.optDouble("duration");val updated=o.optLong("updated")
            if(!id.matches(Regex("[A-Za-z0-9_-]{11}"))||title.isBlank()||updated !in (now-retention)..now||
                (NativeVideoResumePolicy.position(seconds,duration)?:0.0)<=0) null
            else {
                val stamp=o.optLong("metadataAt")
                val current=NativeYouTubeMetadata.current(stamp,now)
                NativeVideoResume(id,if(current)title else NativeYouTubeMetadata.videoLink(id),seconds,duration,updated,if(current)stamp else 0)
            }
        }.distinctBy{it.id}.sortedByDescending{it.updated}
    }catch(_:Exception){emptyList()}
    private fun persist(next:List<NativeVideoResume>):Boolean {
        val array=JSONArray()
        next.forEach{array.put(JSONObject().put("id",it.id).put("title",it.title).put("seconds",it.seconds).put("duration",it.duration).put("updated",it.updated).put("metadataAt",it.metadataAt))}
        val stream=try{file.startWrite()}catch(_:Exception){return false}
        return try{
            stream.write(array.toString().toByteArray(Charsets.UTF_8));file.finishWrite(stream);entries=next;true
        }catch(_:Exception){file.failWrite(stream);false}
    }
    fun setRecording(value:Boolean):Boolean {
        if(!value && !persist(emptyList()))return false
        if(!prefs.edit().putBoolean("enabled",value).commit())return false
        if(enabled!=value)consentGeneration++
        enabled=value
        if(value){entries=load();needsPrune=true;prune()}
        return true
    }
    fun prune(){
        if(!enabled)return
        val now=System.currentTimeMillis()
        val next=entries.filter{it.updated in (now-retention)..now}.map{if(NativeYouTubeMetadata.current(it.metadataAt,now))it else it.copy(title=NativeYouTubeMetadata.videoLink(it.id),metadataAt=0)}
        if(needsPrune || next!=entries){
            if(persist(next))needsPrune=false
        }
    }
    fun get(id:String):NativeVideoResume? {
        if(!enabled)return null
        val now=System.currentTimeMillis()
        return entries.firstOrNull{it.id==id && it.updated in (now-retention)..now}
    }
    fun remember(id:String,title:String,seconds:Double,duration:Double):Boolean {
        if(!enabled||!id.matches(Regex("[A-Za-z0-9_-]{11}"))||title.isBlank())return false
        val position=NativeVideoResumePolicy.position(seconds,duration)?:return false
        val now=System.currentTimeMillis()
        val existing=entries.filter{it.updated in (now-retention)..now}
        val rest=existing.filterNot{it.id==id}
        if(position==0.0)return if(rest==entries)true else persist(rest)
        val prior=existing.firstOrNull{it.id==id}
        val stamp=prior?.metadataAt?:now
        val current=NativeYouTubeMetadata.current(stamp,now)
        return persist((listOf(NativeVideoResume(id,if(current)title.trim().take(500)else NativeYouTubeMetadata.videoLink(id),position,duration,now,if(current)stamp else 0))+rest).take(300))
    }
    suspend fun refresh(id:String):Boolean {
        val old=entries.firstOrNull{it.id==id}?:return false
        val title=NativeYouTubeMetadata.title(id,false)
        if(!enabled || entries.none{it==old})return false
        return persist(entries.map{if(it.id==id)it.copy(title=title,metadataAt=System.currentTimeMillis())else it})
    }
    fun remove(id:String)=persist(entries.filterNot{it.id==id})
    fun clear()=persist(emptyList())
    companion object {
        private var instance:NativeYouTubeResume?=null
        fun get(context:Context)=instance?:NativeYouTubeResume(context.applicationContext).also{instance=it}
    }
}

internal fun resumeCopy(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Continuar viendo en TifloAcosta","Continue watching in TifloAcosta","Continuer à regarder dans TifloAcosta","In TifloAcosta weiterschauen","Continua a guardare in TifloAcosta","Continuar a ver no TifloAcosta"),
        listOf("Guardar posición de reproducción","Save playback position","Enregistrer la position de lecture","Wiedergabeposition speichern","Salva posizione di riproduzione","Guardar posição de reprodução"),
        listOf("Opcional. Solo en este dispositivo y sin cuenta de Google. Las posiciones caducan a los 30 días y se eliminan al volver a usar la función.","Optional. Only on this device and without a Google account. Positions expire after 30 days and are removed when the feature is used again.","Facultatif. Sur cet appareil uniquement, sans compte Google. Les positions expirent après 30 jours et sont supprimées à la prochaine utilisation.","Optional. Nur auf diesem Gerät und ohne Google-Konto. Positionen verfallen nach 30 Tagen und werden bei erneuter Nutzung gelöscht.","Facoltativo. Solo su questo dispositivo e senza account Google. Le posizioni scadono dopo 30 giorni e vengono eliminate al prossimo utilizzo.","Opcional. Apenas neste dispositivo e sem conta Google. As posições expiram após 30 dias e são eliminadas na próxima utilização."),
        listOf("No hay posiciones guardadas.","No saved positions.","Aucune position enregistrée.","Keine gespeicherten Positionen.","Nessuna posizione salvata.","Sem posições guardadas."),
        listOf("Eliminar posición","Remove position","Supprimer la position","Position löschen","Elimina posizione","Eliminar posição"),
        listOf("Reanudar desde","Resume from","Reprendre à","Fortsetzen ab","Riprendi da","Retomar a partir de"),
        listOf("Desactivar y borrar posiciones","Turn off and clear positions","Désactiver et effacer les positions","Deaktivieren und Positionen löschen","Disattiva e cancella posizioni","Desativar e limpar posições"),
        listOf("Cierra la sesión de Google para usar este historial local independiente.","Sign out of Google to use this separate local history.","Déconnectez-vous de Google pour utiliser cet historique local indépendant.","Melde dich bei Google ab, um diesen unabhängigen lokalen Verlauf zu nutzen.","Esci da Google per usare questa cronologia locale separata.","Termine a sessão Google para usar este histórico local independente."),
        listOf("¿Borrar todas las posiciones de reproducción?","Clear all playback positions?","Effacer toutes les positions de lecture ?","Alle Wiedergabepositionen löschen?","Cancellare tutte le posizioni di riproduzione?","Limpar todas as posições de reprodução?")
    )[key][index]
}
