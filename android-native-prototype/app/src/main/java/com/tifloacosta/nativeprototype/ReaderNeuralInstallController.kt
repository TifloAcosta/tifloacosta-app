package com.tifloacosta.nativeprototype

import android.content.Context
import androidx.annotation.RequiresApi
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.UUID
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive

/** Process-wide owner; every disk operation is serialized on one worker.
 * UI only sees approved voices and immutable snapshots. No automatic download.
 * No runtime activation: the eventual reader must acquire through this owner.
 */
@RequiresApi(26)
internal class ReaderNeuralInstallController private constructor(context:Context) {
    companion object {
        @Volatile private var instance:ReaderNeuralInstallController?=null
        fun get(context:Context):ReaderNeuralInstallController? {
            if(android.os.Build.VERSION.SDK_INT<26)return null
            return instance ?: synchronized(this){
                instance ?: ReaderNeuralInstallController(context.applicationContext).also{instance=it}
            }
        }
    }
    private val appContext=context.applicationContext
    private val worker=Executors.newSingleThreadExecutor()
    private val localDispatcher=worker.asCoroutineDispatcher()
    private val main=Handler(Looper.getMainLooper())
    private val approvedManifest=ReaderNeuralApprovedManifest.production()
    private val runtimeBindings=ReaderNeuralNativeAdapters.production()
    private val approved=approvedManifest.let { manifest ->
        if(!manifest.public18)manifest.voices.keys.toSet()
        else runtimeBindings.map { it.runtime.choice.voice }.toSet().intersect(manifest.voices.keys)
    }
    private val previewable=runtimeBindings.filter { adapter ->
        val route=adapter.runtime
        route.offline && ReaderNeuralReadingGate.Use.PREVIEW in route.uses &&
            approvedManifest.voices[route.choice.voice]?.toSet()==route.choice.packages &&
            route.choice.packages.isNotEmpty() &&
            ReaderNeuralPreviewText.forVoice(route.choice.voice)!=null
    }.groupBy { it.runtime.choice.voice }.filterValues { it.size==1 }.keys
    // Device-local assent, tied to the precise, verified bundled agreement.
    // Never infer assent from an installed voice, preview or restored selection.
    private val termsData=MutableStateFlow(ReaderNeuralSupertonicTermsPolicy.State(null,false,loading=true))
    val supertonicTerms=termsData.asStateFlow()
    private val termsReceipt=android.util.AtomicFile(File(appContext.noBackupFilesDir,"reader-supertonic-license-receipt"))
    private fun loadSupertonicTerms():ReaderNeuralSupertonicTermsPolicy.State {
        val bytes=runCatching{appContext.assets.open("supertonic-openrail-m.txt").use{it.readBytes()}}.getOrNull()
        val receipt=runCatching{termsReceipt.openRead().use{it.readBytes().toString(Charsets.UTF_8)}}.getOrNull()
        return ReaderNeuralSupertonicTermsPolicy.review(bytes,receipt)
    }
    init { worker.execute{termsData.value=loadSupertonicTerms()} }
    fun acceptSupertonicTerms(done:(Boolean)->Unit) {
        worker.execute{
            val ok=runCatching{
                if(approved.none(ReaderNeuralSupertonicTermsPolicy::requires))return@runCatching false
                val current=loadSupertonicTerms()
                if(!current.available)return@runCatching false
                if(!current.acknowledged){
                    val stream=termsReceipt.startWrite()
                    try{stream.write(ReaderNeuralSupertonicSpec.licenseSHA256.toByteArray(Charsets.UTF_8));termsReceipt.finishWrite(stream)}
                    catch(e:Exception){termsReceipt.failWrite(stream);throw e}
                }
                termsData.value=loadSupertonicTerms()
                termsData.value.acknowledged
            }.getOrDefault(false)
            if(!ok)termsData.value=loadSupertonicTerms()
            main.post{done(ok)}
        }
    }
    private fun useAllowed(voice:String)=ReaderNeuralSupertonicTermsPolicy.permits(voice,termsData.value)
    private fun installActionAllowed(voice:String,action:ReaderNeuralInstallPresentation.Action)=
        ReaderNeuralSupertonicTermsPolicy.permitsAction(voice,action,termsData.value)
    private val previewOperation=ReaderNeuralLocalPreview()
    private val root=File(context.noBackupFilesDir,"reader-neural-models-v1")
    private var service:ReaderNeuralVoiceInstaller?=null // worker only
    private var localRuntime:ReaderNeuralRuntimeOwner<ReaderNeuralVoiceInstaller.ReadingAccess,Any>?=null
    private fun ensureService():ReaderNeuralVoiceInstaller? {
        service?.let{return it}
        if(approved.isEmpty())return null
        if(!root.exists() && !root.mkdir())return null
        return ReaderNeuralVoiceInstaller.production(root)?.also{service=it}
    }
    private fun runtime():ReaderNeuralRuntimeOwner<ReaderNeuralVoiceInstaller.ReadingAccess,Any>? {
        localRuntime?.let{return it.takeIf{owner->previewOperation.recover(owner)}}
        val s=ensureService()?:return null
        val owner=ReaderNeuralRuntimeOwner(
            approvedManifest.voices.mapValues{it.value.toSet()},runtimeBindings,
            {choice->useAllowed(choice.voice) && (s.acquireForReading(choice.voice,choice.packages)?.let{s.release(it);true}?:false)},
            {choice->if(useAllowed(choice.voice))s.acquireReadingAccess(choice.voice,choice.packages) else null},{s.releaseReadingAccess(it)})
        localRuntime=owner
        return owner
    }
    // Callbacks run on the main thread. The caller must close any delivered
    // session UUID (including cleanupRequired), even if its screen disappears.
    fun localChoices(use:ReaderNeuralReadingGate.Use,done:(List<ReaderNeuralReadingGate.Choice>)->Unit){
        worker.execute{val result=runCatching{runtime()?.choices(use).orEmpty()}.getOrDefault(emptyList());main.post{done(result)}}
    }
    fun canPreview(voice:String):Boolean = voice in approved && voice in previewable && useAllowed(voice)
    /** One exact installed voice, independent of global or book preferences.
     * Synthesis and full lease cleanup stay on the same worker as reading. */
    fun previewLocal(voice:String,cancelled:AtomicBoolean,done:(ReaderNeuralLocalPreview.Audio?)->Unit){
        worker.execute{
            val audio=runCatching {
                if(cancelled.get()||!canPreview(voice))return@runCatching null
                val packages=approvedManifest.voices[voice]?.toSet()?.takeIf{it.isNotEmpty()}?:return@runCatching null
                val owner=runtime()?:return@runCatching null
                previewOperation.render(owner,ReaderNeuralReadingGate.Choice(voice,packages),cancelled::get)
            }.getOrNull()
            main.post{done(audio?.takeUnless{cancelled.get()})}
        }
    }
    fun saveLocalChoice(book:UUID?,stored:ReaderNeuralSelection.Stored,done:(Boolean)->Unit){
        worker.execute{
            val ok=runCatching{
                if(stored is ReaderNeuralSelection.Stored.Neural &&
                    stored.choice !in (runtime()?.choices(ReaderNeuralReadingGate.Use.READING).orEmpty()))false
                else neuralPreferences(appContext).save(stored,book)
            }.getOrDefault(false)
            main.post{done(ok)}
        }
    }
    fun startLocal(book:UUID?,use:ReaderNeuralReadingGate.Use,cancelled:AtomicBoolean,
                   done:(ReaderNeuralRuntimeOwner.Start)->Unit){
        worker.execute{
            val result=runCatching {
                val stored=neuralPreferences(appContext).effective(book)
                when(stored){
                    ReaderNeuralSelection.Stored.Inherit,ReaderNeuralSelection.Stored.ExistingEngine ->
                        ReaderNeuralRuntimeOwner.Start.Blocked(ReaderNeuralReadingGate.Decision.ExistingEngine)
                    ReaderNeuralSelection.Stored.Invalid -> ReaderNeuralRuntimeOwner.Start.Blocked(ReaderNeuralReadingGate.Decision.Denied)
                    is ReaderNeuralSelection.Stored.Neural -> if(cancelled.get())ReaderNeuralRuntimeOwner.Start.Failed else
                        runtime()?.start(stored,use)?:ReaderNeuralRuntimeOwner.Start.Blocked(ReaderNeuralReadingGate.Decision.Denied)
                }
            }.getOrElse{ReaderNeuralRuntimeOwner.Start.Failed}
            val delivered=if(cancelled.get()&&result is ReaderNeuralRuntimeOwner.Start.Started){
                try{localRuntime?.close(result.id);ReaderNeuralRuntimeOwner.Start.Failed}
                catch(_:Exception){ReaderNeuralRuntimeOwner.Start.CleanupRequired(result.id)}
            }else result
            main.post{done(delivered)}
        }
    }
    fun renderLocal(id:UUID,text:String,cancelled:AtomicBoolean,done:(Result<ByteArray>)->Unit){
        worker.execute{
            val result=runCatching{checkNotNull(localRuntime).render(id,text,cancelled::get)}
            main.post{done(result)}
        }
    }
    fun closeLocal(id:UUID,done:(Result<Boolean>)->Unit){
        worker.execute{val result=runCatching{localRuntime?.close(id)?:false};main.post{done(result)}}
    }
    class LocalExportFailure(val reason:String,val cleanupToken:UUID?=null):Exception(reason)

    /** Runs the entire operation on the same executor as package maintenance.
     * Cancellation still closes the lease; a failed native close exposes a
     * recovery token, not a successful output file. Progress runs on worker. */
    suspend fun exportLocal(book:UUID?,text:String,title:String,format:ReaderNeuralExport.Format,
                            progress:suspend (Int,Int)->Unit,checkpointBookId:String?=null):File {
        var generated:File?=null
        try {
            return withContext(localDispatcher) {
                val stored=neuralPreferences(appContext).effective(book) as? ReaderNeuralSelection.Stored.Neural
                    ?:throw LocalExportFailure("denied")
                val owner=runtime()?:throw LocalExportFailure("denied")
                val use=if(format==ReaderNeuralExport.Format.DAISY)ReaderNeuralReadingGate.Use.DAISY else ReaderNeuralReadingGate.Use.AUDIO
                currentCoroutineContext().ensureActive()
                val opened=when(val value=owner.start(stored,use)){
                    is ReaderNeuralRuntimeOwner.Start.Started->value
                    is ReaderNeuralRuntimeOwner.Start.CleanupRequired->throw LocalExportFailure("cleanupRequired",value.id)
                    is ReaderNeuralRuntimeOwner.Start.Blocked->throw LocalExportFailure("blocked")
                    ReaderNeuralRuntimeOwner.Start.Busy->throw LocalExportFailure("busy")
                    ReaderNeuralRuntimeOwner.Start.Failed->throw LocalExportFailure("failed")
                }
                try {
                    val checkpoint=checkpointBookId?.let{
                        val identity=ReaderNeuralSelection.encode(stored) ?: throw LocalExportFailure("denied")
                        NativeGeminiConversionCheckpoint.openLocal(appContext,it,text,stored.choice.voice,format.name,
                            identity+":"+opened.limit)
                    }
                    val result=ReaderNeuralExport.generate(appContext,text,title,stored.choice.voice,format,opened.limit,progress){part->
                        val context=currentCoroutineContext()
                        context.ensureActive()
                        if(checkpoint!=null)checkpoint.render(part,stored.choice.voice){fragment,_->
                            val wav=owner.render(opened.id,fragment){!context.isActive}
                            if(ReaderNeuralAudioContract.validate(wav)==null)throw LocalExportFailure("failed")
                            wav
                        }else owner.render(opened.id,part){!context.isActive}
                    }
                    generated=result
                    currentCoroutineContext().ensureActive()
                    result
                } finally {
                    try { check(owner.close(opened.id)) }
                    catch(_:Exception){throw LocalExportFailure("cleanupRequired",opened.id)}
                }
            }
        } catch(failure:Throwable){
            generated?.delete()
            throw failure
        }
    }
    private val control=AtomicReference(ReaderNeuralInstallCoordinator.Stop.CONTINUE)
    private val data=MutableStateFlow<Map<String,ReaderNeuralInstallPresentation.State>>(emptyMap())
    val states=data.asStateFlow()
    private val selection=MutableStateFlow<String?>(null)
    val selectedVoice=selection.asStateFlow()
    private val maintenanceData=MutableStateFlow<ReaderNeuralRemovalOwner.Summary?>(null)
    val maintenance=maintenanceData.asStateFlow()
    private val maintenanceWorking=MutableStateFlow(false)
    val maintenanceBusy=maintenanceWorking.asStateFlow()
    private val maintenanceStatus=MutableStateFlow<Int?>(null)
    val maintenanceMessage=maintenanceStatus.asStateFlow()
    private var selected:String?
        get()=selection.value
        set(value){selection.value=value}
    private var busy=false
    private var epoch=0L
    private var initialized=false
    fun approved(voice:String)=voice in approved
    fun hasApprovals()=approved.isNotEmpty()
    private fun set(voice:String,phase:ReaderNeuralInstallPresentation.Phase,done:Long=0,total:Long=0,storage:ReaderNeuralInstallPresentation.Storage?=null){
        data.value=data.value+(voice to ReaderNeuralInstallPresentation.State(phase,done,total,storage))
    }
    fun refresh(){
        if(initialized || approved.isEmpty())return
        initialized=true
        worker.execute {
            val result=runCatching {
                val s=ensureService()?:error("unsupported")
                val journal=s.pending()
                if(journal==ReaderNeuralPackageRegistry.State.Invalid)error("invalid pending")
                val pending=(journal as? ReaderNeuralPackageRegistry.State.Ready)?.snapshot?.references?.keys?.singleOrNull()
                pending to approved.associateWith {voice->
                    if(voice==pending)return@associateWith ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.PAUSED,storage=s.storage(voice))
                    val lease=s.acquireForReading(voice)
                    if(lease!=null){s.release(lease);ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.INSTALLED,storage=s.storage(voice))}
                    else ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.AVAILABLE,storage=s.storage(voice))
                }
            }
            val summary=runCatching{service?.maintenance()}.getOrNull()
            main.post{
                maintenanceData.value=summary
                val snapshot=result.getOrElse{null to approved.associateWith{ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.BLOCKED)}}
                selected=snapshot.first
                data.value=snapshot.second
            }
        }
    }
    fun cleanupUnused(expected:Set<String>){
        if(busy || selected!=null || expected.isEmpty() || maintenanceData.value?.candidates!=expected)return
        busy=true;maintenanceWorking.value=true;maintenanceStatus.value=null
        worker.execute{
            val result=runCatching{service?.cleanupUnused(expected)}.getOrNull()
            val summary=runCatching{service?.maintenance()}.getOrNull()
            val spaces=approved.associateWith{voice->runCatching{service?.storage(voice)}.getOrNull()}
            main.post{
                maintenanceData.value=summary
                data.value=data.value.mapValues{(voice,state)->state.copy(storage=spaces[voice])}
                maintenanceStatus.value=if(result==ReaderNeuralRemovalOwner.Outcome.REMOVED)7 else 6
                busy=false;maintenanceWorking.value=false
            }
        }
    }
    fun perform(voice:String,action:ReaderNeuralInstallPresentation.Action){
        if(maintenanceWorking.value || !approved(voice) || !installActionAllowed(voice,action))return
        val current=data.value[voice]?:return
        if(action !in current.actions)return
        if(selected!=null && selected!=voice)return
        when(action){
            ReaderNeuralInstallPresentation.Action.PAUSE -> {if(busy)control.compareAndSet(ReaderNeuralInstallCoordinator.Stop.CONTINUE,ReaderNeuralInstallCoordinator.Stop.PAUSE);return}
            ReaderNeuralInstallPresentation.Action.CANCEL -> {
                if(busy){control.set(ReaderNeuralInstallCoordinator.Stop.CANCEL);return}
                selected=voice;busy=true;set(voice,ReaderNeuralInstallPresentation.Phase.REMOVING)
                worker.execute{
                    val result=runCatching{service?.cancelPaused(voice)}.getOrNull()
                    val lease=if(result==ReaderNeuralVoiceInstaller.Outcome.CANCELLED || result==ReaderNeuralVoiceInstaller.Outcome.NOT_APPROVED)service?.acquireForReading(voice) else null
                    if(lease!=null)service?.release(lease)
                    val space=runCatching{service?.storage(voice)}.getOrNull()
                    val summary=runCatching{service?.maintenance()}.getOrNull()
                    main.post{
                        maintenanceData.value=summary
                        busy=false
                        when(result){
                            ReaderNeuralVoiceInstaller.Outcome.CANCELLED,ReaderNeuralVoiceInstaller.Outcome.NOT_APPROVED -> {
                                selected=null
                                set(voice,if(lease!=null)ReaderNeuralInstallPresentation.Phase.INSTALLED else ReaderNeuralInstallPresentation.Phase.AVAILABLE,storage=space)
                            }
                            else -> set(voice,ReaderNeuralInstallPresentation.Phase.FAILED,storage=space)
                        }
                    }
                }
                return
            }
            ReaderNeuralInstallPresentation.Action.REMOVE -> {
                if(busy)return
                selected=voice;busy=true;set(voice,ReaderNeuralInstallPresentation.Phase.REMOVING)
                worker.execute{
                    val result=runCatching{service?.remove(voice)}.getOrNull()
                    val space=runCatching{service?.storage(voice)}.getOrNull()
                    val summary=runCatching{service?.maintenance()}.getOrNull()
                    main.post{
                        maintenanceData.value=summary
                        busy=false;selected=null;set(voice,when(result){
                        ReaderNeuralRemovalOwner.Outcome.REMOVED,ReaderNeuralRemovalOwner.Outcome.RETAINED -> ReaderNeuralInstallPresentation.Phase.AVAILABLE
                        else -> ReaderNeuralInstallPresentation.Phase.FAILED
                    },storage=space)}
                }
                return
            }
            else -> Unit
        }
        if(busy)return
        selected=voice;busy=true
        val token=++epoch
        control.set(ReaderNeuralInstallCoordinator.Stop.CONTINUE)
        set(voice,ReaderNeuralInstallPresentation.Phase.DOWNLOADING)
        worker.execute {
            var last=-1
            val result=runCatching {
                if(!installActionAllowed(voice,action))ReaderNeuralVoiceInstaller.Outcome.NOT_APPROVED
                else if(localRuntime?.hasSession==true)ReaderNeuralVoiceInstaller.Outcome.RESTART_REQUIRED
                else service?.install(voice,{control.get()}){n,t->
                    val percent=if(t>0 && n in 0..t)((n.toDouble()/t)*100).toInt() else -1
                    if(percent!=last){last=percent;main.post{
                        if(epoch==token && busy)set(voice,ReaderNeuralInstallPresentation.Phase.DOWNLOADING,n,t)
                    }}
                }
            }.getOrNull()
            val lease=if(result==ReaderNeuralVoiceInstaller.Outcome.CANCELLED)service?.acquireForReading(voice) else null
            if(lease!=null)service?.release(lease)
            val space=runCatching{service?.storage(voice)}.getOrNull()
            val summary=runCatching{service?.maintenance()}.getOrNull()
            main.post{
                if(epoch!=token)return@post
                maintenanceData.value=summary
                busy=false
                val phase=when(result){
                    ReaderNeuralVoiceInstaller.Outcome.INSTALLED -> ReaderNeuralInstallPresentation.Phase.INSTALLED
                    ReaderNeuralVoiceInstaller.Outcome.PAUSED -> ReaderNeuralInstallPresentation.Phase.PAUSED
                    ReaderNeuralVoiceInstaller.Outcome.CANCELLED -> if(lease!=null)ReaderNeuralInstallPresentation.Phase.INSTALLED else ReaderNeuralInstallPresentation.Phase.AVAILABLE
                    ReaderNeuralVoiceInstaller.Outcome.NOT_APPROVED -> ReaderNeuralInstallPresentation.Phase.BLOCKED
                    ReaderNeuralVoiceInstaller.Outcome.INSUFFICIENT_SPACE -> ReaderNeuralInstallPresentation.Phase.INSUFFICIENT_SPACE
                    else -> ReaderNeuralInstallPresentation.Phase.FAILED
                }
                if(phase!=ReaderNeuralInstallPresentation.Phase.PAUSED && phase!=ReaderNeuralInstallPresentation.Phase.FAILED && phase!=ReaderNeuralInstallPresentation.Phase.INSUFFICIENT_SPACE)selected=null
                val before=data.value[voice]
                set(voice,phase,before?.completed?:0,before?.total?:0,space)
            }
        }
    }
    fun pauseOnExit(){if(busy && selected!=null)control.compareAndSet(ReaderNeuralInstallCoordinator.Stop.CONTINUE,ReaderNeuralInstallCoordinator.Stop.PAUSE)}
}
