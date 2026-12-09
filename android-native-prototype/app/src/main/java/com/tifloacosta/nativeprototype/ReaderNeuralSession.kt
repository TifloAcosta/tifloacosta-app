package com.tifloacosta.nativeprototype

/** Run on the installer's serialized worker. Close all native resources before
 * releasing. Failed close deliberately retains the lease until successful retry. */
internal class ReaderNeuralSession<L:Any,H:Any>(
    private val acquire:(ReaderNeuralReadingGate.Choice)->L?,
    private val release:(L)->Unit
) {
    enum class Reason { DENIED, UNAVAILABLE, BUSY, CLOSE_FAILED }
    class Failure(val reason:Reason):Exception(reason.name)
    private var current:Pair<L,H>?=null
    private var transitioning=false
    private var closingFailed=false
    fun open(decision:ReaderNeuralReadingGate.Decision,factory:(L)->H) {
        if(current!=null||transitioning)throw Failure(Reason.BUSY)
        val choice=(decision as? ReaderNeuralReadingGate.Decision.Ready)?.choice?:throw Failure(Reason.DENIED)
        transitioning=true
        try {
            val lease=acquire(choice)?:throw Failure(Reason.UNAVAILABLE)
            try {current=lease to factory(lease);closingFailed=false}
            catch(e:Throwable){
                // Factory must close partially opened native resources before throwing.
                release(lease);throw e
            }
        }finally{transitioning=false}
    }
    fun <T> withHandle(body:(H)->T):T {
        val handle=current?.second?:throw Failure(Reason.UNAVAILABLE)
        if(transitioning||closingFailed)throw Failure(Reason.UNAVAILABLE)
        transitioning=true
        try{return body(handle)}finally{transitioning=false}
    }
    fun close(closeHandle:(H)->Unit) {
        if(transitioning)throw Failure(Reason.BUSY)
        val active=current?:return
        transitioning=true
        try {
            try{closeHandle(active.second)}catch(e:Throwable){closingFailed=true;throw Failure(Reason.CLOSE_FAILED)}
            current=null;closingFailed=false;release(active.first)
        }finally{transitioning=false}
    }
}
