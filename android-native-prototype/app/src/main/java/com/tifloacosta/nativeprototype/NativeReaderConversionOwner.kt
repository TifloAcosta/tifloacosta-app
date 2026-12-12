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
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-owned job, never a Compose screen's scope. An interrupted conversion
 * is reported, not automatically repeated or charged again. */
internal object NativeReaderConversionOwner {
    data class State(val busy:Boolean=false,val title:String="",val status:String="",val result:ReaderBook?=null,val checkpoint:Boolean=false)
    data class Request(val book:ReaderBook,val engine:Int,val voice:String,val formatIndex:Int,
        val localNeural:Boolean,val phononLanguage:String,val language:String)
    data class QueuedJob(val id:String,val bookId:String,val title:String,val digest:String,val bookFormat:String,
        val engine:Int,val voice:String,val formatIndex:Int,val localNeural:Boolean,val phononLanguage:String,
        val language:String,val identity:String) {
        fun json()=JSONObject().put("id",id).put("bookId",bookId).put("title",title).put("digest",digest)
            .put("bookFormat",bookFormat).put("engine",engine).put("voice",voice).put("formatIndex",formatIndex)
            .put("localNeural",localNeural).put("phononLanguage",phononLanguage).put("language",language).put("identity",identity)
        companion object {
            fun parse(o:JSONObject)=QueuedJob(o.getString("id"),o.getString("bookId"),o.getString("title"),
                o.getString("digest"),o.getString("bookFormat"),o.getInt("engine"),o.getString("voice"),
                o.getInt("formatIndex"),o.getBoolean("localNeural"),o.getString("phononLanguage"),
                o.getString("language"),o.getString("identity")).also {
                    UUID.fromString(it.id);UUID.fromString(it.bookId)
                    require(it.formatIndex in 0..3 && it.engine in 0..3 && it.digest.matches(Regex("[a-f0-9]{64}")))
                }
        }
    }
    data class QueueState(val jobs:List<QueuedJob> = emptyList(),val activeId:String?=null,
        val preparing:Boolean=false,val message:String="")
    private val mutableQueue=MutableStateFlow(QueueState())
    val queue:StateFlow<QueueState> = mutableQueue.asStateFlow()

    private fun persistQueue(context:Context,jobs:List<QueuedJob>,activeId:String?):Boolean{
        val json=JSONArray()
        jobs.forEach{json.put(it.json())}
        val edit=prefs(context).edit().putString("queue",json.toString())
        if(activeId==null)edit.remove("queueActiveId") else edit.putString("queueActiveId",activeId)
        if(!edit.commit())return false
        mutableQueue.value=mutableQueue.value.copy(jobs=jobs,activeId=activeId)
        return true
    }
    private fun loadQueue(context:Context){
        val p=prefs(context)
        val jobs=runCatching{
            val rows=JSONArray(p.getString("queue","[]")?:"[]")
            (0 until rows.length()).mapNotNull{runCatching{QueuedJob.parse(rows.getJSONObject(it))}.getOrNull()}.distinctBy{it.id}
        }.getOrDefault(emptyList())
        val active=p.getString("queueActiveId",null)?.takeIf{id->jobs.any{it.id==id}}
        mutableQueue.value=QueueState(jobs,active)
    }
    private fun completeQueued(context:Context):Boolean{
        val snapshot=queue.value
        val id=snapshot.activeId?:return true
        return persistQueue(context,snapshot.jobs.filterNot{it.id==id},null)
    }
    fun canStartQueued(id:String):Boolean{
        val snapshot=queue.value
        return task==null && !snapshot.preparing && (snapshot.activeId==null || snapshot.activeId==id) &&
            (!state.value.checkpoint || snapshot.activeId==id)
    }
    fun removeQueued(context:Context,id:String){
        val snapshot=queue.value
        if(snapshot.preparing || snapshot.activeId==id && (task!=null || state.value.checkpoint))return
        if(!persistQueue(context,snapshot.jobs.filterNot{it.id==id},snapshot.activeId?.takeUnless{it==id}))
            mutableQueue.value=queue.value.copy(message=conversionQueueCopy("es",5))
    }
    fun enqueue(context:Context,r:Request){
        val app=context.applicationContext
        initialize(app,r.language)
        if(queue.value.preparing)return
        mutableQueue.value=queue.value.copy(preparing=true,message="")
        scope.launch {
            try{
                val digest=withContext(Dispatchers.IO){
                    val text=NativeReaderStore(app).read(r.book)
                    require(text.isNotBlank())
                    NativeGeminiConversionCheckpoint.hash(text)
                }
                val identity=when{
                    r.localNeural->requireNotNull(ReaderNeuralSelection.encode(neuralPreferences(app).effective(UUID.fromString(r.book.id))))
                    r.engine==0->withContext(Dispatchers.IO){withTimeout(10000L){NativeSystemAudioSynth(app).use{it.checkpointIdentity(r.voice)}}}
                    r.engine==1->NativeGeminiSpeech.MODEL
                    r.engine==2->withContext(Dispatchers.IO){phononConversionIdentity(app,r.phononLanguage)}
                    else->throw IOException("Invalid engine")
                }
                val job=QueuedJob(UUID.randomUUID().toString(),r.book.id,r.book.title,digest,r.book.format,r.engine,
                    r.voice,r.formatIndex,r.localNeural,r.phononLanguage,r.language,identity)
                val saved=persistQueue(app,queue.value.jobs+job,queue.value.activeId)
                mutableQueue.value=queue.value.copy(message=conversionQueueCopy(r.language,if(saved)4 else 5))
            }catch(e:CancellationException){throw e}
            catch(e:Exception){mutableQueue.value=queue.value.copy(message=conversionQueueCopy(r.language,5))}
            finally{mutableQueue.value=queue.value.copy(preparing=false)}
        }
    }
    private fun phononConversionIdentity(context:Context,language:String):String{
        val revision=NativePhononModelStore.resumeRevision(context)
            ?:throw IOException("Phonon model unavailable")
        return "phonon-v2:"+language+":"+revision
    }
    fun startQueued(context:Context,id:String,language:String){
        val app=context.applicationContext
        initialize(app,language)
        if(task!=null)return
        recoverResult(app,language)
        if(!canStartQueued(id))return
        val job=queue.value.jobs.firstOrNull{it.id==id}?:return
        mutableQueue.value=queue.value.copy(preparing=true,message="")
        scope.launch{
            try{
                val book=withContext(Dispatchers.IO){NativeReaderStore(app).list().firstOrNull{it.id==job.bookId}}
                    ?:throw IOException("Missing book")
                require(book.format==job.bookFormat)
                if(job.localNeural)require(ReaderNeuralSelection.encode(neuralPreferences(app).effective(UUID.fromString(book.id)))==job.identity)
                else if(job.engine==1)require(NativeVoiceCredentials(app).geminiReady()&&NativeGeminiSpeech.MODEL==job.identity)
                else if(job.engine==2)require(withContext(Dispatchers.IO){phononConversionIdentity(app,job.phononLanguage)}==job.identity)
                val request=Request(book,job.engine,job.voice,job.formatIndex,job.localNeural,job.phononLanguage,language)
                mutableQueue.value=queue.value.copy(preparing=false)
                start(app,request,queueId=id)
            }catch(e:CancellationException){throw e}
            catch(e:Exception){mutableQueue.value=queue.value.copy(message=conversionQueueCopy(language,5))}
            finally{mutableQueue.value=queue.value.copy(preparing=false)}
        }
    }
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
        loadQueue(context)
        val old=prefs(context).getString("state","")
        val recovered=recoverResult(context,language)
        if(recovered)return
        if(old=="running" || old=="interrupted" || old=="publishing"){
            state.value=State(status=conversionCopy(language,2))
            prefs(context).edit().putString("state","interrupted").commit()
        }else if(old=="complete"){
            state.value=State(status=conversionCopy(language,3))
        }
        state.value=state.value.copy(checkpoint=NativeGeminiConversionCheckpoint.exists(context))
    }
    private fun recoverResult(context:Context,language:String):Boolean{
        val p=prefs(context)
        val id=p.getString("resultId",null)?:return false
        val saved=runCatching{
            val store=NativeReaderStore(context)
            val book=store.list().firstOrNull{it.id==id}?:return@runCatching null
            val tracks=store.audioFiles(book)
            if(book.tracks.isEmpty() || tracks.size!=book.tracks.size ||
                tracks.any{it.length()<=0L} || store.originalFile(book)?.let{it.length()>0L}!=true)
                return@runCatching null
            book
        }.getOrNull()?:return false
        if(!p.edit().putString("state","complete").commit())return false
        if(!completeQueued(context))return false
        val discarded=runCatching{NativeGeminiConversionCheckpoint.discard(context)}.getOrDefault(false)
        state.value=State(title=saved.title,status=conversionCopy(language,3),result=saved,
            checkpoint=!discarded&&NativeGeminiConversionCheckpoint.exists(context))
        return true
    }
    fun cancel(){task?.cancel()}
    fun manageCheckpoint(context:Context,language:String,discard:Boolean){
        if(task!=null)return
        val app=context.applicationContext
        val success=runCatching{
            if(discard)NativeGeminiConversionCheckpoint.discard(app)
            else NativeGeminiConversionCheckpoint.authorizeRetry(app)
        }.getOrDefault(false)
        state.value=state.value.copy(status=checkpointCopy(language,if(success)if(discard)4 else 3 else 5),
            checkpoint=NativeGeminiConversionCheckpoint.exists(app))
    }

    fun start(context:Context,request:Request,queueId:String?=null){
        val app=context.applicationContext
        initialize(app,request.language)
        if(task!=null || queue.value.preparing || queue.value.activeId!=null && queue.value.activeId!=queueId)return
        if(queueId!=null && !canStartQueued(queueId))return
        val queuedJob=queue.value.jobs.firstOrNull{it.id==queueId}
        if(queueId!=null && queuedJob==null)return
        val r=request
        fun label(key:String)=NativeReaderToolsStrings.get(r.language,key)
        val store=NativeReaderStore(app)
        state.value=State(true,r.book.title,label("generating"))
        val record=prefs(app).edit().remove("resultId").putString("state","running")
        if(queueId!=null)record.putString("queueActiveId",queueId) else record.remove("queueActiveId")
        if(!record.commit()){
            state.value=State(status=conversionCopy(r.language,4));return
        }
        mutableQueue.value=queue.value.copy(activeId=queueId)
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
                if(queuedJob!=null){
                    require(NativeGeminiConversionCheckpoint.hash(text)==queuedJob.digest)
                    if(r.localNeural)require(ReaderNeuralSelection.encode(neuralPreferences(app).effective(UUID.fromString(r.book.id)))==queuedJob.identity)
                }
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
                    owner.exportLocal(UUID.fromString(r.book.id),text,r.book.title,localFormat,progress,checkpointBookId=r.book.id)
                }else if(r.engine==0 || r.engine==2){
                    withContext(Dispatchers.IO){
                        val generate:suspend(suspend(String,String)->ByteArray)->File={render->
                            if(wantsDaisy) NativeGeminiDaisyExport.generateToFile(app,text,r.book.title,r.voice,progress,render)
                            else if(format==NativeGeminiAudioExport.Format.MP3) NativeStreamingLocalMp3.generate(app,text,r.voice,progress,render)
                            else if(format==NativeGeminiAudioExport.Format.M4A) NativeStreamingLocalM4a.generate(app,text,r.voice,progress,render)
                            else NativeStreamingLocalWav.generate(app,text,r.voice,progress,render)
                        }
                        if(r.engine==0)NativeSystemAudioSynth(app).use{synth->
                            val identity=synth.checkpointIdentity(r.voice)
                            if(queuedJob!=null)require(identity==queuedJob.identity)
                            val checkpoint=NativeGeminiConversionCheckpoint.openLocal(app,r.book.id,text,r.voice,
                                r.formatIndex.toString(),identity)
                            generate{part,voice->checkpoint.render(part,voice){fragment,chosen->synth.render(fragment,chosen)}}
                        }else {
                            val identity=phononConversionIdentity(app,r.phononLanguage)
                            if(queuedJob!=null)require(identity==queuedJob.identity)
                            fun validateModel(){
                                if(phononConversionIdentity(app,r.phononLanguage)!=identity)
                                    throw NativeGeminiConversionCheckpoint.DifferentRequest()
                            }
                            NativePhononAudioSynth(app,r.phononLanguage).use{synth->
                                validateModel()
                                val actualVoice=r.voice.ifBlank{synth.voices.firstOrNull().orEmpty()}
                                require(actualVoice.isNotBlank() && actualVoice in synth.voices)
                                val checkpoint=NativeGeminiConversionCheckpoint.openLocal(app,r.book.id,text,actualVoice,
                                    r.formatIndex.toString(),identity)
                                val output=generate{part,voice->
                                    validateModel()
                                    val chosenVoice=voice.ifBlank{actualVoice}
                                    checkpoint.render(part,chosenVoice){fragment,chosen->
                                        synth.render(fragment,chosen).also{validateModel()}
                                    }
                                }
                                try{validateModel();output}catch(e:Exception){output.delete();throw e}
                            }
                        }
                    }
                }else {
                    withContext(Dispatchers.IO){
                        val checkpoint=NativeGeminiConversionCheckpoint.open(app,r.book.id,text,r.voice,r.formatIndex)
                        val render:suspend (String,String)->ByteArray={part,voice->
                            checkpoint.render(part,voice){fragment,chosen->NativeGeminiSpeech.generate(app,fragment,chosen)}
                        }
                        val bytes=if(wantsDaisy)NativeGeminiDaisyExport.generateWithSynthesizer(text,r.book.title,r.voice,progress,render)
                            else NativeGeminiAudioExport.generateWithSynthesizer(app,text,r.voice,format,progress,render)
                        ensureActive()
                        val file=File.createTempFile("reader-conversion-","."+extension,app.cacheDir)
                        try{file.writeBytes(bytes);file}catch(e:Exception){file.delete();throw e}
                    }
                }
                ensureActive()
                val file=requireNotNull(generated)
                val labelFormat=if(wantsDaisy)"DAISY" else extension.uppercase()
                val resultId=UUID.randomUUID().toString()
                if(!prefs(app).edit().putString("resultId",resultId).putString("state","publishing").commit())
                    throw IOException("Cannot record conversion result")
                val saved=withContext(Dispatchers.IO){
                    val job=currentCoroutineContext()[Job]
                    store.importGeneratedAudio(file,r.book.title+" - "+labelFormat,extension,resultId){job?.isActive!=false}
                }
                state.value=State(false,r.book.title,conversionCopy(r.language,3),saved)
                if(prefs(app).edit().putString("state","complete").commit() && completeQueued(app)){
                    withContext(Dispatchers.IO){NativeGeminiConversionCheckpoint.discard(app)}
                }
                notify(app,r.language,true,saved.id)
            }catch(e:CancellationException){
                state.value=State(status=if(interrupted)conversionCopy(r.language,2) else label("cancelled"))
                prefs(app).edit().putString("state",if(interrupted)"interrupted" else "cancelled").commit()
            }catch(e:NativeGeminiConversionCheckpoint.PendingRequest){
                state.value=State(status=checkpointCopy(r.language,6),checkpoint=true)
                prefs(app).edit().putString("state","interrupted").commit()
            }catch(e:NativeGeminiConversionCheckpoint.DifferentRequest){
                state.value=State(status=checkpointCopy(r.language,7),checkpoint=true)
                prefs(app).edit().putString("state","interrupted").commit()
            }catch(e:Exception){
                state.value=State(status=if(r.localNeural)ReaderNeuralSelectionCopy.text(3,r.language) else if(r.engine==1)NativeReaderGeminiStrings.failure(r.language,e) else conversionCopy(r.language,4))
                prefs(app).edit().putString("state","failed").commit()
                notify(app,r.language,false,null)
            }finally{
                generated?.delete()
                recoverResult(app,r.language)
                serviceToken=null
                serviceReady=null
                app.stopService(Intent(app,NativeReaderConversionService::class.java))
                task=null
                state.value=state.value.copy(busy=false,checkpoint=NativeGeminiConversionCheckpoint.exists(app))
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
    val context=androidx.compose.ui.platform.LocalContext.current
    var confirm by remember{mutableStateOf(0)}
    val queued by NativeReaderConversionOwner.queue.collectAsState()
    if(queued.jobs.isNotEmpty()){
        Text(conversionQueueCopy(language,0),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics{heading()})
        Text(conversionQueueCopy(language,6))
        queued.jobs.forEach{job->
            val format=listOf("MP3","M4A","WAV","DAISY").getOrElse(job.formatIndex){""}
            Text(job.title+" — "+format,modifier=Modifier.semantics{heading()})
            TextButton(enabled=NativeReaderConversionOwner.canStartQueued(job.id),onClick={
                NativeReaderConversionOwner.startQueued(context,job.id,language)
            }){Text(conversionQueueCopy(language,2)+": "+job.title)}
            TextButton(enabled=!queued.preparing && !(queued.activeId==job.id && (state.busy||state.checkpoint)),onClick={
                NativeReaderConversionOwner.removeQueued(context,job.id)
            }){Text(conversionQueueCopy(language,3)+": "+job.title)}
        }
    }
    if(queued.message.isNotBlank())Text(queued.message,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
    if(state.busy||state.status.isNotEmpty()||state.checkpoint){
        Text(conversionCopy(language,0),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics{heading()})
        if(state.title.isNotBlank())Text(state.title)
        Text(state.status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        if(!state.busy&&state.checkpoint){
            Text(checkpointCopy(language,0))
            TextButton(onClick={confirm=1}){Text(checkpointCopy(language,1))}
            TextButton(onClick={confirm=2}){Text(checkpointCopy(language,2))}
        }
        if(state.busy){
            Text(conversionCopy(language,1))
            TextButton(onClick={NativeReaderConversionOwner.cancel()}){Text(NativeReaderToolsStrings.get(language,"cancel"))}
        }
    }
    if(confirm!=0)AlertDialog(
        onDismissRequest={confirm=0},
        title={Text(checkpointCopy(language,if(confirm==1)8 else 2))},
        confirmButton={TextButton(onClick={
            NativeReaderConversionOwner.manageCheckpoint(context,language,confirm==2);confirm=0
        }){Text(checkpointCopy(language,confirm))}},
        dismissButton={TextButton(onClick={confirm=0}){Text(NativeReaderToolsStrings.get(language,"cancel"))}}
    )
}

private fun checkpointCopy(language:String,key:Int):String{
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Hay fragmentos de una conversión guardados. Vuelve a convertir el mismo libro con el mismo motor, voz y formato para recuperarlos.","Saved conversion fragments. Convert the same book with the same engine, voice and format to reuse them.","Fragments enregistrés. Relancez le même livre avec le même moteur, la même voix et le même format.","Fragmente gespeichert. Konvertiere dasselbe Buch mit demselben Motor, derselben Stimme und demselben Format.","Frammenti salvati. Converti lo stesso libro con lo stesso motore, voce e formato.","Fragmentos guardados. Converta o mesmo livro com o mesmo motor, voz e formato."),
        listOf("Autorizar repetir solicitud no confirmada","Allow retry of unconfirmed request","Autoriser la répétition de la requête non confirmée","Unbestätigte Anfrage erneut erlauben","Autorizza ripetizione richiesta non confermata","Autorizar repetir pedido não confirmado"),
        listOf("Descartar fragmentos guardados","Discard saved fragments","Supprimer les fragments enregistrés","Gespeicherte Fragmente verwerfen","Elimina frammenti salvati","Descartar fragmentos guardados"),
        listOf("Reintento autorizado. Inicia de nuevo la misma conversión.","Retry authorized. Start the same conversion again.","Nouvel essai autorisé. Relancez la même conversion.","Erneuter Versuch erlaubt. Starte dieselbe Konvertierung.","Ripetizione autorizzata. Riavvia la stessa conversione.","Nova tentativa autorizada. Inicie a mesma conversão."),
        listOf("Fragmentos descartados.","Fragments discarded.","Fragments supprimés.","Fragmente verworfen.","Frammenti eliminati.","Fragmentos descartados."),
        listOf("No se pudo completar la operación.","Operation could not be completed.","Impossible de terminer l’opération.","Vorgang fehlgeschlagen.","Operazione non riuscita.","Não foi possível concluir a operação."),
        listOf("Gemini pudo haber consumido cuota en una solicitud sin respuesta confirmada. Autoriza expresamente repetirla si quieres continuar.","Gemini may have used quota for an unconfirmed request. Explicitly allow a retry to continue.","Gemini a pu utiliser du quota pour une requête non confirmée. Autorisez sa répétition.","Gemini könnte Kontingent verbraucht haben. Erlaube ausdrücklich einen erneuten Versuch.","Gemini potrebbe aver consumato quota. Autorizza espressamente la ripetizione.","O Gemini pode ter consumido quota. Autorize expressamente a repetição."),
        listOf("Existe otra conversión guardada. Recupera esa conversión o descarta sus fragmentos.","Another conversion is saved. Resume it or discard its fragments.","Une autre conversion est enregistrée. Reprenez-la ou supprimez ses fragments.","Eine andere Konvertierung ist gespeichert. Setze sie fort oder verwirf ihre Fragmente.","Un’altra conversione è salvata. Riprendila o elimina i frammenti.","Existe outra conversão guardada. Retome-a ou descarte os fragmentos."),
        listOf("¿Autorizar una nueva solicitud que podría volver a consumir cuota?","Allow a new request that might use quota again?","Autoriser une requête pouvant consommer à nouveau du quota ?","Neue Anfrage erlauben, die erneut Kontingent verbrauchen kann?","Autorizzare una richiesta che potrebbe consumare altra quota?","Autorizar um pedido que pode consumir quota novamente?")
    )[key][i]
}


internal fun conversionQueueCopy(language:String,key:Int):String {
    val i=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Cola de conversiones","Conversion queue","File de conversions","Konvertierungswarteschlange","Coda conversioni","Fila de conversões"),
        listOf("Añadir a la cola","Add to queue","Ajouter à la file","Zur Warteschlange hinzufügen","Aggiungi alla coda","Adicionar à fila"),
        listOf("Iniciar conversión","Start conversion","Lancer la conversion","Konvertierung starten","Avvia conversione","Iniciar conversão"),
        listOf("Quitar de la cola","Remove from queue","Retirer de la file","Aus Warteschlange entfernen","Rimuovi dalla coda","Remover da fila"),
        listOf("Conversión añadida a la cola.","Conversion added to queue.","Conversion ajoutée à la file.","Konvertierung zur Warteschlange hinzugefügt.","Conversione aggiunta alla coda.","Conversão adicionada à fila."),
        listOf("No se pudo preparar la conversión. Comprueba el documento, la voz y los ajustes guardados.","Could not prepare conversion. Check the document, voice and saved settings.","Impossible de préparer la conversion. Vérifiez le document, la voix et les réglages.","Konvertierung konnte nicht vorbereitet werden. Prüfe Dokument, Stimme und Einstellungen.","Impossibile preparare la conversione. Controlla documento, voce e impostazioni.","Não foi possível preparar a conversão. Verifica o documento, a voz e as definições."),
        listOf("Los trabajos quedan guardados y se inician por separado. No se repiten solicitudes de pago automáticamente.","Jobs are saved and started individually. Paid requests are not repeated automatically.","Les tâches sont enregistrées et lancées séparément. Les requêtes payantes ne sont pas répétées automatiquement.","Aufträge werden gespeichert und einzeln gestartet. Kostenpflichtige Anfragen werden nicht automatisch wiederholt.","I lavori vengono salvati e avviati singolarmente. Le richieste a pagamento non vengono ripetute automaticamente.","Os trabalhos ficam guardados e iniciam-se separadamente. Os pedidos pagos não são repetidos automaticamente.")
    )[key][i]
}
