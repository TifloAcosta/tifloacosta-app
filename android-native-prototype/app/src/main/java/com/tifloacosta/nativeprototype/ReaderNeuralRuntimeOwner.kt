package com.tifloacosta.nativeprototype

import java.util.UUID

/** Owned by the installer's serialized worker. No separate disk owner or fallback. */
internal class ReaderNeuralRuntimeOwner<L:Any,H:Any>(
    private val approved:Map<String,Set<String>>,
    private val adapters:List<Adapter<L,H>>,
    private val installed:(ReaderNeuralReadingGate.Choice)->Boolean,
    private val acquire:(ReaderNeuralReadingGate.Choice)->L?,
    private val release:(L)->Unit
) {
    data class Adapter<L:Any,H:Any>(
        val runtime:ReaderNeuralReadingGate.Runtime,val fragmentLimit:Int,
        val open:(L)->ReaderNeuralSession.OpenResult<H>,
        val render:(H,String,()->Boolean)->ByteArray,val close:(H)->Unit
    )
    sealed class Start {
        data class Blocked(val decision:ReaderNeuralReadingGate.Decision):Start()
        data object Busy:Start()
        data class Started(val id:UUID,val limit:Int):Start()
        data object Failed:Start()
        data class CleanupRequired(val id:UUID):Start()
    }
    private data class Active<L:Any,H:Any>(val id:UUID,val limit:Int,val session:ReaderNeuralSynthesis<L,H>,var usable:Boolean=false)
    private var active:Active<L,H>?=null
    val hasSession:Boolean get()=active!=null
    private fun decision(stored:ReaderNeuralSelection.Stored,use:ReaderNeuralReadingGate.Use):ReaderNeuralReadingGate.Decision = when(stored){
        ReaderNeuralSelection.Stored.Inherit,ReaderNeuralSelection.Stored.ExistingEngine->ReaderNeuralReadingGate.Decision.ExistingEngine
        ReaderNeuralSelection.Stored.Invalid->ReaderNeuralReadingGate.Decision.Denied
        is ReaderNeuralSelection.Stored.Neural->{
            val choice=stored.choice
            val known=approved[choice.voice]==choice.packages&&choice.packages.isNotEmpty()
            val verified=if(known&&installed(choice))choice.packages else emptySet()
            ReaderNeuralReadingGate.resolve(choice,use,approved,verified,adapters.map{it.runtime})
        }
    }
    fun choices(use:ReaderNeuralReadingGate.Use):List<ReaderNeuralReadingGate.Choice> = adapters.mapNotNull{adapter->
        if(adapter.fragmentLimit !in 2..1200)null
        else (decision(ReaderNeuralSelection.Stored.Neural(adapter.runtime.choice),use) as? ReaderNeuralReadingGate.Decision.Ready)?.choice
    }.sortedBy{it.voice}
    fun start(stored:ReaderNeuralSelection.Stored,use:ReaderNeuralReadingGate.Use):Start {
        if(active!=null)return Start.Busy
        val route=decision(stored,use)
        val choice=(route as? ReaderNeuralReadingGate.Decision.Ready)?.choice?:return Start.Blocked(route)
        val adapter=adapters.firstOrNull{it.runtime.choice==choice&&it.fragmentLimit in 2..1200}
            ?:return Start.Blocked(ReaderNeuralReadingGate.Decision.Unsupported)
        val session=ReaderNeuralSynthesis(acquire,release,adapter.render,adapter.close)
        val id=UUID.randomUUID()
        val current=Active(id,adapter.fragmentLimit,session)
        active=current
        return try{session.openRecoverable(route,adapter.open);current.usable=true;Start.Started(id,current.limit)}
        catch(e:Exception){try{session.close();active=null;Start.Failed}catch(_:Exception){Start.CleanupRequired(id)}}
    }
    fun render(id:UUID,text:String,cancelled:()->Boolean):ByteArray {
        val current=checkNotNull(active?.takeIf{it.id==id&&it.usable}){"Stale session"}
        require(text.length<=current.limit){"Fragment too long"}
        return current.session.synthesize(text,cancelled).wav
    }
    fun close(id:UUID):Boolean {
        val current=active?.takeIf{it.id==id}?:return false
        current.usable=false;current.session.close();active=null;return true
    }
}
