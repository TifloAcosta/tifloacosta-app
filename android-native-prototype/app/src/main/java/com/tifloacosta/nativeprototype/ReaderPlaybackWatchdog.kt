package com.tifloacosta.nativeprototype

/** Pure monotonic-clock policy. A sample or timer never confirms EOF. */
internal class ReaderPlaybackWatchdog {
    sealed class Action { object None:Action();object ReleaseForRetry:Action();data class Restart(val frame:Int):Action();object GiveUp:Action() }
    private enum class State { IDLE,PREPARING,PLAYING,WAITING }
    private var state=State.IDLE
    private var lastTime=0L
    private var deadline=0L
    private var total=0
    var frame=0;private set
    private var retries=0
    val recovering get()=state==State.WAITING || (state==State.PREPARING && retries>0)
    fun begin(frame:Int,total:Int,now:Long){require(total>0&&frame in 0 until total);this.total=total;this.frame=frame;retries=0;state=State.PREPARING;lastTime=now;deadline=now+15_000}
    fun clear(){state=State.IDLE;total=0;frame=0;retries=0}
    fun started(now:Long){if(state!=State.PREPARING||now<lastTime)return;state=State.PLAYING;lastTime=now;deadline=now+8_000}
    fun sample(value:Int,now:Long):Boolean{if(state!=State.PLAYING||now<lastTime||value !in 0..total)return false;val safe=minOf(value,total-1);if(safe<=frame)return false;frame=safe;lastTime=now;deadline=now+8_000;return true}
    fun failure(now:Long):Action{if(state !in setOf(State.PREPARING,State.PLAYING)||now<lastTime)return Action.None;lastTime=now;if(retries>=2){state=State.IDLE;return Action.GiveUp};retries++;state=State.WAITING;deadline=now+retries*1000L;return Action.ReleaseForRetry}
    fun poll(now:Long):Action{if(state==State.IDLE||now<lastTime||now<deadline)return Action.None;if(state==State.WAITING){state=State.PREPARING;lastTime=now;deadline=now+15_000;return Action.Restart(frame)};return failure(now)}
}
