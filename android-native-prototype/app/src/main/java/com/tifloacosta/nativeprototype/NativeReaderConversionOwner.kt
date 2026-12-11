package com.tifloacosta.nativeprototype

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.IOException
import java.util.UUID

/** Process-owned job, never a Compose screen's scope. An interrupted conversion
 * is reported, not automatically repeated or charged again. */
internal object NativeReaderConversionOwner {
    data class State(val busy:Boolean=false,val title:String="",val status:String="",val result:ReaderBook?=null)
    data class Request(val book:ReaderBook,val engine:Int,val voice:String,val formatIndex:Int,
        val localNeural:Boolean,val phononLanguage:String,val language:String)
    val state=MutableStateFlow(State())
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var task:Job?=null
    private var serviceToken:String?=null
    private var serviceReady:CompletableDeferred<Boolean>?=null
    private var interrupted=false
    internal fun acceptsService(token:String)=serviceToken==token && task!=null
    internal fun serviceStarted(token:String,success:Boolean){
        if(acceptsService(token))serviceReady?.complete(success)
    }
    internal fun serviceInterrupted(token:String){
        if(acceptsService(token)){
            interrupted=true
            task?.cancel()
        }
    }

    private var initialized=false
    private fun prefs(context:Context)=context.getSharedPreferences("reader-conversion-state-v1",Context.MODE_PRIVATE)
    fun initialize(context:Context,language:String){
        if(initialized)return
        initialized=true
        val old=prefs(context).getString("state","")
        if(old=="running" || old=="interrupted"){
            state.value=State(status=conversionCopy(language,2))
            prefs(context).edit().putString("state","interrupted").commit()
        }else if(old=="complete"){
            state.value=State(status=conversionCopy(language,3))
        }
    }
    fun cancel(){task?.cancel()}
    fun start(context:Context,request:Request){
        val app=context.applicationContext
        initialize(app,request.language)
        if(task!=null)return
        val r=request
        fun label(key:String)=NativeReaderToolsStrings.get(r.language,key)
        val store=NativeReaderStore(app)
        state.value=State(true,r.book.title,label("generating"))
        if(!prefs(app).edit().putString("state","running").commit()){
            state.value=State(status=conversionCopy(r.language,4));return
        }
        val token=UUID.randomUUID().toString()
        val readiness=CompletableDeferred<Boolean>()
        serviceToken=token
        serviceReady=readiness
        interrupted=false
        task=scope.launch(start=CoroutineStart.LAZY){
            var generated:File?=null
            try {
                // Start only from a user action in the visible UI. If the OS
                // rejects the service, do not begin an unprotected conversion.
                val started=runCatching{
                    androidx.core.content.ContextCompat.startForegroundService(app,
                        Intent(app,NativeReaderConversionService::class.java)
                            .putExtra("token",token).putExtra("language",r.language))
                }.isSuccess
                if(!started || withTimeoutOrNull(8000){readiness.await()}!=true)
                    throw IOException("Conversion foreground service unavailable")
                val text=withContext(Dispatchers.IO){store.read(r.book)}
                val format=when(r.formatIndex){
                    0->NativeGeminiAudioExport.Format.MP3
                    1->NativeGeminiAudioExport.Format.M4A
                    else->NativeGeminiAudioExport.Format.WAV
                }
                val wantsDaisy=r.formatIndex==3
                val extension=when(r.formatIndex){0->"mp3";1->"m4a";2->"wav";else->"zip"}
                val progress:suspend (Int,Int)->Unit={n,total->
                    withContext(Dispatchers.Main){state.value=state.value.copy(status=label("generatingProgress")+" "+n+" / "+total)}
                }
                generated=if(r.localNeural){
                    val owner=ReaderNeuralInstallController.get(app)?:throw IOException(ReaderNeuralSelectionCopy.text(3,r.language))
                    if(NativeReaderPlaybackService.snapshot.value.bookId.isNotBlank()){
                        NativeReaderPlaybackService.send(app,NativeReaderPlaybackService.ACTION_STOP)
                        val stopped=withTimeoutOrNull(5000L){NativeReaderPlaybackService.snapshot.first{it.bookId.isBlank()}}
                        if(stopped==null)throw IOException(ReaderNeuralSelectionCopy.text(3,r.language))
                    }
                    val localFormat=when(r.formatIndex){
                        0->ReaderNeuralExport.Format.MP3
                        1->ReaderNeuralExport.Format.M4A
                        2->ReaderNeuralExport.Format.WAV
                        else->ReaderNeuralExport.Format.DAISY
                    }
                    owner.exportLocal(UUID.fromString(r.book.id),text,r.book.title,localFormat,progress)
                }else if(r.engine==0 || r.engine==2){
                    withContext(Dispatchers.IO){
                        val generate:suspend(suspend(String,String)->ByteArray)->File={render->
                            if(wantsDaisy) NativeGeminiDaisyExport.generateToFile(app,text,r.book.title,r.voice,progress,render)
                            else if(format==NativeGeminiAudioExport.Format.MP3) NativeStreamingLocalMp3.generate(app,text,r.voice,progress,render)
                            else if(format==NativeGeminiAudioExport.Format.M4A) NativeStreamingLocalM4a.generate(app,text,r.voice,progress,render)
                            else NativeStreamingLocalWav.generate(app,text,r.voice,progress,render)
                        }
                        if(r.engine==0)NativeSystemAudioSynth(app).use{synth->generate{part,voice->synth.render(part,voice)}}
                        else NativePhononAudioSynth(app,r.phononLanguage).use{synth->generate{part,voice->synth.render(part,voice)}}
                    }
                }else {
                    withContext(Dispatchers.IO){
                        val bytes=if(wantsDaisy)NativeGeminiDaisyExport.generate(app,text,r.book.title,r.voice,progress)
                            else NativeGeminiAudioExport.generate(app,text,r.voice,format,progress)
                        ensureActive()
                        val file=File.createTempFile("reader-conversion-","."+extension,app.cacheDir)
                        try{file.writeBytes(bytes);file}catch(e:Exception){file.delete();throw e}
                    }
                }
                ensureActive()
                val file=requireNotNull(generated)
                val labelFormat=if(wantsDaisy)"DAISY" else extension.uppercase()
                val saved=withContext(Dispatchers.IO){
                    val job=currentCoroutineContext()[Job]
                    store.importGeneratedAudio(file,r.book.title+" - "+labelFormat,extension){job?.isActive!=false}
                }
                state.value=State(false,r.book.title,conversionCopy(r.language,3),saved)
                prefs(app).edit().putString("state","complete").commit()
                notify(app,r.language,true,saved.id)
            }catch(e:CancellationException){
                state.value=State(status=if(interrupted)conversionCopy(r.language,2) else label("cancelled"))
                prefs(app).edit().putString("state",if(interrupted)"interrupted" else "cancelled").commit()
            }catch(e:Exception){
                state.value=State(status=if(r.localNeural)ReaderNeuralSelectionCopy.text(3,r.language) else if(r.engine==1)NativeReaderGeminiStrings.failure(r.language,e) else conversionCopy(r.language,4))
                prefs(app).edit().putString("state","failed").commit()
                notify(app,r.language,false,null)
            }finally{
                generated?.delete()
                serviceToken=null
                serviceReady=null
                app.stopService(Intent(app,NativeReaderConversionService::class.java))
                task=null
                state.value=state.value.copy(busy=false)
            }
        }
        task?.start()
    }

    private fun notify(app:Context,language:String,success:Boolean,bookId:String?){
        runCatching{
            val manager=app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if(!manager.areNotificationsEnabled())return
            if(Build.VERSION.SDK_INT>=33 && app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return
            manager.createNotificationChannel(NotificationChannel("tiflo-reader-conversions",conversionCopy(language,0),NotificationManager.IMPORTANCE_DEFAULT))
            val intent=Intent(app,NativePrototypeActivity::class.java).putExtra("tifloacosta-open-section","reader")
            if(bookId!=null)intent.putExtra("tiflolector-open-book",bookId)
            val open=PendingIntent.getActivity(app,530,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification=Notification.Builder(app,"tiflo-reader-conversions")
                .setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("TifloLector")
                .setContentText(conversionCopy(language,if(success)3 else 4)).setAutoCancel(true).setContentIntent(open).build()
            manager.notify(530,notification)
        }
    }
}

internal fun conversionCopy(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Conversiones de audio","Audio conversions","Conversions audio","Audiokonvertierungen","Conversioni audio","Conversões de áudio"),
        listOf("Puedes cerrar esta pantalla mientras se realiza la conversión.","You can close this screen while conversion runs.","Vous pouvez fermer cet écran pendant la conversion.","Du kannst diesen Bildschirm während der Konvertierung schließen.","Puoi chiudere questa schermata durante la conversione.","Podes fechar este ecrã durante a conversão."),
        listOf("La conversión anterior se interrumpió. No se reiniciará automáticamente.","The previous conversion was interrupted. It will not restart automatically.","La conversion précédente a été interrompue. Elle ne redémarrera pas automatiquement.","Die vorherige Konvertierung wurde unterbrochen und startet nicht automatisch neu.","La conversione precedente è stata interrotta. Non ripartirà automaticamente.","A conversão anterior foi interrompida. Não será reiniciada automaticamente."),
        listOf("Conversión completada. Consulta Mi biblioteca.","Conversion complete. Check My library.","Conversion terminée. Consultez Ma bibliothèque.","Konvertierung abgeschlossen. Öffne Meine Bibliothek.","Conversione completata. Consulta La mia biblioteca.","Conversão concluída. Consulta A minha biblioteca."),
        listOf("La conversión no se completó. Consulta TifloLector.","Conversion did not complete. Check TifloLector.","Conversion non terminée. Consultez TifloLector.","Konvertierung nicht abgeschlossen. Öffne TifloLector.","Conversione non completata. Consulta TifloLector.","Conversão não concluída. Consulta TifloLector.")
    )[key][index]
}

@Composable
internal fun NativeReaderConversionSummary(language:String,state:NativeReaderConversionOwner.State) {
    if(state.busy||state.status.isNotEmpty()){
        Text(conversionCopy(language,0),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics{heading()})
        if(state.title.isNotBlank())Text(state.title)
        Text(state.status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        if(state.busy){
            Text(conversionCopy(language,1))
            TextButton(onClick={NativeReaderConversionOwner.cancel()}){Text(NativeReaderToolsStrings.get(language,"cancel"))}
        }
    }
}
