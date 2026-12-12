package com.tifloacosta.nativeprototype

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Explicit device-local bookmarks; never derived from account history or sent to Google. */
internal data class NativeLocalVideo(val id:String,val title:String,val savedAt:Long,val metadataAt:Long=0) {
    fun media():MediaItem = MediaItem(id,"video",title,"YouTube","https://www.youtube.com/",
        "https://www.youtube.com/watch?v="+id,"","","","")
}
internal class NativeYouTubeLocalLibrary(context:Context) {
    private val file=AtomicFile(File(context.noBackupFilesDir,"native-youtube-local-saved-v1.json"))
    var entries by mutableStateOf(load())
        private set
    init { prune() }
    private fun sanitized(item:NativeLocalVideo)=if(NativeYouTubeMetadata.current(item.metadataAt))item
        else item.copy(title=NativeYouTubeMetadata.videoLink(item.id),metadataAt=0)
    fun prune()=persist(entries.map(::sanitized))
    private fun load():List<NativeLocalVideo> = try {
        val array=file.openRead().use { input ->
            require(file.baseFile.length()<=2_000_000L)
            JSONArray(input.bufferedReader(Charsets.UTF_8).readText())
        }
        (0 until minOf(array.length(),500)).mapNotNull { i ->
            val row=array.optJSONObject(i)?:return@mapNotNull null
            val id=row.optString("id")
            val title=row.optString("title").trim().take(500)
            if(!id.matches(Regex("[A-Za-z0-9_-]{11}"))||title.isEmpty())null
            else sanitized(NativeLocalVideo(id,title,row.optLong("savedAt"),row.optLong("metadataAt")))
        }.distinctBy{it.id}
    } catch(_:Exception){emptyList()}
    private fun persist(next:List<NativeLocalVideo>):Boolean {
        val array=JSONArray()
        next.forEach { array.put(JSONObject().put("id",it.id).put("title",it.title).put("savedAt",it.savedAt).put("metadataAt",it.metadataAt)) }
        val output=try{file.startWrite()}catch(_:Exception){return false}
        return try{
            output.write(array.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
            entries=next
            true
        } catch(_:Exception){file.failWrite(output);false}
    }
    fun contains(id:String)=entries.any{it.id==id}
    fun toggle(id:String,title:String):Boolean {
        if(!id.matches(Regex("[A-Za-z0-9_-]{11}")))return false
        if(contains(id))return persist(entries.filterNot{it.id==id})
        if(entries.size>=500||title.isBlank())return false
        val now=System.currentTimeMillis()
        return persist(listOf(NativeLocalVideo(id,title.trim().take(500),now,now))+entries.map(::sanitized))
    }
    suspend fun refresh(id:String):Boolean {
        val old=entries.firstOrNull{it.id==id}?:return false
        val title=NativeYouTubeMetadata.title(id,false)
        if(entries.none{it==old})return false
        return persist(entries.map{if(it.id==id)it.copy(title=title,metadataAt=System.currentTimeMillis()) else sanitized(it)})
    }
    fun remove(id:String)=persist(entries.filterNot{it.id==id})
    fun clear()=persist(emptyList())
    companion object {
        private var instance:NativeYouTubeLocalLibrary?=null
        fun get(context:Context):NativeYouTubeLocalLibrary =
            instance?:NativeYouTubeLocalLibrary(context.applicationContext).also{instance=it}
    }
}
internal fun localVideoCopy(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Ver después en TifloAcosta","Watch later in TifloAcosta","À regarder plus tard dans TifloAcosta","Später in TifloAcosta ansehen","Guarda più tardi in TifloAcosta","Ver mais tarde no TifloAcosta"),
        listOf("Guardar para ver después","Save for later","Enregistrer pour plus tard","Für später speichern","Salva per dopo","Guardar para mais tarde"),
        listOf("Quitar de Ver después","Remove from Watch later","Retirer de la liste à regarder","Aus Später ansehen entfernen","Rimuovi da Guarda più tardi","Remover de Ver mais tarde"),
        listOf("Lista guardada solo en este dispositivo, independiente de la cuenta de YouTube.","List saved only on this device, independent of the YouTube account.","Liste enregistrée sur cet appareil, indépendante du compte YouTube.","Nur auf diesem Gerät gespeicherte Liste, unabhängig vom YouTube-Konto.","Elenco salvato solo su questo dispositivo, indipendente dall’account YouTube.","Lista guardada apenas neste dispositivo, independente da conta YouTube."),
        listOf("No hay vídeos guardados.","No saved videos.","Aucune vidéo enregistrée.","Keine gespeicherten Videos.","Nessun video salvato.","Sem vídeos guardados."),
        listOf("No se pudo guardar el cambio.","Could not save the change.","Impossible d’enregistrer la modification.","Änderung konnte nicht gespeichert werden.","Impossibile salvare la modifica.","Não foi possível guardar a alteração."),
        listOf("Borrar lista","Clear list","Effacer la liste","Liste löschen","Cancella elenco","Limpar lista"),
        listOf("¿Borrar todos los vídeos guardados en este dispositivo?","Clear all videos saved on this device?","Effacer toutes les vidéos enregistrées sur cet appareil ?","Alle auf diesem Gerät gespeicherten Videos löschen?","Cancellare tutti i video salvati su questo dispositivo?","Limpar todos os vídeos guardados neste dispositivo?"),
        listOf("Cancelar","Cancel","Annuler","Abbrechen","Annulla","Cancelar"),
        listOf("Volver","Back","Retour","Zurück","Indietro","Voltar")
    )[key][index]
}
