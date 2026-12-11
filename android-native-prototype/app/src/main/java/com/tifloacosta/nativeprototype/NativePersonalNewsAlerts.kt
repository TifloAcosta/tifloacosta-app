package com.tifloacosta.nativeprototype

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

/** Device-only preferences. No feed addresses, account identifiers or
 * reading history are transmitted to TifloAcosta or a push service. */
internal class NativePersonalNewsAlerts(context: Context) {
    private val app=context.applicationContext
    private val prefs=app.getSharedPreferences("native-personal-news-alerts-v1",Context.MODE_PRIVATE)
    private val manager=app.getSystemService(NotificationManager::class.java)
    companion object {
        private val lock=Any()
        private const val JOB=58311
        private const val CHANNEL="personal-news-alerts-v1"
        internal fun hash(value:String)=MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
        internal fun newIDs(previous:Set<String>, current:List<String>):List<String> =
            current.distinct().filterNot{it in previous}
    }
    private fun key(url:String)="source-"+hash(url)
    private fun tag(url:String)="personal-news-"+hash(url)
    fun enabled(url:String)=prefs.contains(key(url))
    fun generation(url:String):String?=prefs.getString(key(url),null)?.substringBefore("|")
    fun grouped()=prefs.getBoolean("grouped",true)
    fun setGrouped(value:Boolean){prefs.edit().putBoolean("grouped",value).apply()}
    fun permitted()= (Build.VERSION.SDK_INT<33 || app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED) &&
        NotificationManagerCompat.from(app).areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE

    fun change(urls:List<String>,enable:Boolean):Boolean=synchronized(lock){
        if(enable && !permitted())return@synchronized false
        val editor=prefs.edit()
        val existing=NativePersonalNewsStore(app).sources().filter{it.enabled}.mapTo(hashSetOf()){it.url}
        for(url in urls.distinct()){
            if(enable && url !in existing)continue
            val key=key(url)
            if(enable && !prefs.contains(key))editor.putString(key,UUID.randomUUID().toString()+"|")
            else if(!enable)editor.remove(key)
        }
        if(!editor.commit())return@synchronized false
        if(!enable){
            val prefixes=urls.map{tag(it)}
            manager.activeNotifications.filter{item->prefixes.any{item.tag?.startsWith(it+":")==true}}.forEach{manager.cancel(it.tag,it.id)}
        }
        schedule()
    }
    fun resetBlockedBaselines()=synchronized(lock){
        if(permitted())return@synchronized
        val editor=prefs.edit()
        for((key,value) in prefs.all){
            if(key.startsWith("source-") && value is String)
                editor.putString(key,value.substringBefore("|")+"|")
        }
        editor.commit()
        Unit
    }
    fun schedule():Boolean{
        val scheduler=app.getSystemService(JobScheduler::class.java)
        val active=NativePersonalNewsStore(app).sources().any{it.enabled && enabled(it.url)}
        if(!active){scheduler.cancel(JOB);return true}
        if(scheduler.getPendingJob(JOB)!=null)return true
        return runCatching{
            scheduler.schedule(JobInfo.Builder(JOB,ComponentName(app,NativePersonalNewsAlertJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(6L*60*60*1000)
                .setPersisted(true).build())==JobScheduler.RESULT_SUCCESS
        }.getOrDefault(false)
    }

    /** Baseline on first successful refresh after explicit opt-in. */
    fun observe(source:NativeNewsSource,feed:NativePersonalFeed,expected:String?)=synchronized(lock){
        if(expected==null || expected!=generation(source.url))return@synchronized
        if(!NativePersonalNewsStore(app).sources().any{it.url==source.url && it.enabled})return@synchronized
        val key=key(source.url)
        val raw=prefs.getString(key,null)?:return@synchronized
        if(!permitted()){
            // A revoked permission must not generate a backlog on regrant.
            prefs.edit().putString(key,expected+"|").commit()
            return@synchronized
        }
        val suffix=raw.substringAfter("|","")
        val previous=runCatching{
            if(suffix.isEmpty())null else JSONArray(suffix).let{a->(0 until a.length()).map{a.getString(it)}.toSet()}
        }.getOrNull()
        val articles=feed.articles.distinctBy{it.id}.take(500)
        val ids=articles.map{hash(it.id)}
        val freshIDs=if(previous==null)emptySet() else newIDs(previous,ids).toSet()
        val fresh=articles.filter{hash(it.id) in freshIDs}
        val seen=(ids+(previous?:emptySet())).distinct().take(4000)
        if(fresh.isNotEmpty()){
            val language=NativeUiText.normalize(app.getSharedPreferences("native-app-settings-v1",Context.MODE_PRIVATE).getString("language",""))
            manager.createNotificationChannel(NotificationChannel(CHANNEL,newsAlertCopy(language,0),NotificationManager.IMPORTANCE_LOW))
            val groups=if(grouped()||fresh.size>20)listOf(fresh) else fresh.map{listOf(it)}
            for(batch in groups){
                val first=batch.first()
                val identity=hash(batch.joinToString("|"){it.id})
                val address=runCatching{Uri.parse(first.url)}.getOrNull()
                val open=if(address!=null && address.scheme in listOf("https","http") && !address.host.isNullOrBlank() && address.userInfo==null)
                    Intent(Intent.ACTION_VIEW,address) else app.packageManager.getLaunchIntentForPackage(app.packageName)
                val pending=open?.let{PendingIntent.getActivity(app,hash(source.url+identity).take(7).toInt(16),it,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)}
                val body=first.title.take(300)+(if(batch.size>1)" · "+newsAlertCopy(language,7).replace("%d",(batch.size-1).toString()) else "")
                val notification=Notification.Builder(app,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(source.title.take(200)).setContentText(body)
                    .setStyle(Notification.BigTextStyle().bigText(body)).setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setAutoCancel(true).apply{if(pending!=null)setContentIntent(pending)}.build()
                try{manager.notify(tag(source.url)+":"+identity,0,notification)}catch(_:SecurityException){return@synchronized}
            }
        }
        prefs.edit().putString(key,expected+"|"+JSONArray(seen).toString()).commit()
    }
}

class NativePersonalNewsAlertJob:JobService(){
    private var running:Job?=null
    override fun onStartJob(params:JobParameters):Boolean{
        running=CoroutineScope(SupervisorJob()+Dispatchers.Main).launch{
            try{
                val alerts=NativePersonalNewsAlerts(this@NativePersonalNewsAlertJob)
                val sources=NativePersonalNewsStore(this@NativePersonalNewsAlertJob).sources()
                    .filter{it.enabled && alerts.enabled(it.url)}
                if(!alerts.permitted())alerts.resetBlockedBaselines()
                if(alerts.permitted()){
                    // Rotate the starting point to avoid starving later feeds.
                    val prefs=getSharedPreferences("native-personal-news-job-v1",MODE_PRIVATE)
                    val start=if(sources.isEmpty())0 else prefs.getInt("cursor",0).coerceIn(0,sources.lastIndex)
                    val ordered=sources.drop(start)+sources.take(start)
                    for(source in ordered.take(8)){
                        ensureActive()
                        val generation=alerts.generation(source.url)?:continue
                        try{
                            val feed=withTimeout(25000){refreshNewsSource(source)}
                            withContext(Dispatchers.IO){alerts.observe(source,feed,generation)}
                        }catch(e:CancellationException){if(e !is TimeoutCancellationException)throw e}
                        catch(_:Exception){}
                        prefs.edit().putInt("cursor",(sources.indexOf(source)+1)%sources.size).apply()
                    }
                }
            }finally{
                if(isActive)jobFinished(params,false)
            }
        }
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean{running?.cancel();running=null;return false}
    override fun onDestroy(){running?.cancel();super.onDestroy()}
}

internal fun newsAlertCopy(language:String,key:Int):String{
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Avisos de Actualidad","News alerts","Alertes d’actualité","Nachrichtenhinweise","Avvisi notizie","Alertas de notícias"),
        listOf("Activar avisos de todas las fuentes","Enable alerts for all feeds","Activer les alertes de toutes les sources","Hinweise für alle Quellen aktivieren","Attiva avvisi per tutte le fonti","Ativar alertas de todas as fontes"),
        listOf("Desactivar todos los avisos","Turn off all alerts","Désactiver toutes les alertes","Alle Hinweise deaktivieren","Disattiva tutti gli avvisi","Desativar todos os alertas"),
        listOf("Avisos de esta fuente: ","Alerts for this feed: ","Alertes de cette source : ","Hinweise dieser Quelle: ","Avvisi di questa fonte: ","Alertas desta fonte: "),
        listOf("Un aviso por fuente","One alert per feed","Une alerte par source","Ein Hinweis pro Quelle","Un avviso per fonte","Um alerta por fonte"),
        listOf("Un aviso por noticia","One alert per story","Une alerte par article","Ein Hinweis pro Artikel","Un avviso per notizia","Um alerta por notícia"),
        listOf("Solo nuevas noticias tras la primera consulta. Las consultas automáticas dependen de Android; no son inmediatas. Los avisos agrupados abren la primera noticia.","Only new stories after the first check. Automatic checks depend on Android; delivery is not immediate. Grouped alerts open the first story.","Uniquement les nouvelles après la première consultation. Les vérifications dépendent d’Android. Les alertes groupées ouvrent le premier article.","Nur neue Artikel nach der ersten Abfrage. Automatische Abfragen hängen von Android ab. Gruppierte Hinweise öffnen den ersten Artikel.","Solo nuove notizie dopo il primo controllo. I controlli dipendono da Android. Gli avvisi raggruppati aprono la prima notizia.","Só novas notícias após a primeira consulta. As consultas dependem do Android. Alertas agrupados abrem a primeira notícia."),
        listOf("y %d más","and %d more","et %d autres","und %d weitere","e altre %d","e mais %d"),
        listOf("No se pudieron activar los avisos. Revisa los permisos de notificaciones.","Could not enable alerts. Check notification permissions.","Impossible d’activer les alertes. Vérifiez les autorisations.","Hinweise konnten nicht aktiviert werden. Prüfe die Berechtigungen.","Impossibile attivare gli avvisi. Controlla i permessi.","Não foi possível ativar alertas. Verifique as permissões.")
    )[key][i]
}
