package com.tifloacosta.nativeprototype

/** One worker lease retained until actual completion, even after cancellation. */
internal class ReaderSynthesisWatchdog {
    enum class Action { NONE, CANCEL, BLOCKED }
    enum class Completion { STALE, NORMAL, CANCELLED, TIMED_OUT }
    private enum class State { IDLE, RENDERING, CANCELLING, BLOCKED }
    private var state=State.IDLE
    private var deadline=0L
    private var lastTime=0L
    private var timeout=false
    val busy get()=state!=State.IDLE
    val blocked get()=state==State.BLOCKED
    fun begin(now:Long):Boolean {
        if(busy||now<0)return false
        state=State.RENDERING;lastTime=now;deadline=now+60_000;timeout=false;return true
    }
    fun cancel(now:Long):Action {
        if(state!=State.RENDERING||now<lastTime)return Action.NONE
        state=State.CANCELLING;lastTime=now;deadline=now+10_000;return Action.CANCEL
    }
    fun poll(now:Long):Action {
        if(!busy||now<lastTime||now<deadline)return Action.NONE
        if(state==State.RENDERING){timeout=true;return cancel(now)}
        if(state==State.CANCELLING){state=State.BLOCKED;lastTime=now;return Action.BLOCKED}
        return Action.NONE
    }
    /** Matching worker only, after native work has ended. */
    fun finish(now:Long):Completion {
        if(!busy||now<lastTime)return Completion.STALE
        val result=if(timeout||(state==State.RENDERING&&now>=deadline))Completion.TIMED_OUT else if(state==State.RENDERING)Completion.NORMAL else Completion.CANCELLED
        state=State.IDLE;timeout=false;lastTime=now;return result
    }
}
