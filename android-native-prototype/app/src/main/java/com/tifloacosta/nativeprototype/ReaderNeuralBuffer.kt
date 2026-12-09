package com.tifloacosta.nativeprototype

import java.util.UUID

/** Serialized state machine. Audio stays with player, keyed by ticket.
 * Cancel, seek and failure invalidate all outstanding tickets. */
internal class ReaderNeuralBuffer(total:Int, position:Int=0) {
    data class Ticket(val id:UUID,val start:Int,val end:Int)
    private enum class Phase { GENERATING, READY, PLAYING }
    private data class Entry(val ticket:Ticket,var phase:Phase)
    private val entries=mutableListOf<Entry>()
    private val total=total.coerceAtLeast(0)
    var position=position.coerceIn(0,this.total);private set
    val nextOffset:Int get()=entries.lastOrNull()?.ticket?.end?:position
    val canReserve:Boolean get()=entries.size<2 && nextOffset<total
    fun reserve(start:Int,end:Int):Ticket? {
        if(!canReserve||start!=nextOffset||end<=start||end>total)return null
        return Ticket(UUID.randomUUID(),start,end).also{entries.add(Entry(it,Phase.GENERATING))}
    }
    // Call only after validating the audio. Never changes saved position.
    fun generated(ticket:Ticket):Boolean {
        val entry=entries.firstOrNull{it.ticket==ticket&&it.phase==Phase.GENERATING}?:return false
        entry.phase=Phase.READY;return true
    }
    fun beginPlayback():Ticket? {
        val entry=entries.firstOrNull()?.takeIf{it.phase==Phase.READY}?:return null
        entry.phase=Phase.PLAYING;return entry.ticket
    }
    fun completed(ticket:Ticket):Boolean {
        val entry=entries.firstOrNull()?:return false
        if(entry.ticket!=ticket||entry.phase!=Phase.PLAYING)return false
        position=ticket.end;entries.removeAt(0);return true
    }
    // Caller cancels work and discards audio for all invalidated tickets.
    fun failed(ticket:Ticket):Boolean {
        if(entries.none{it.ticket==ticket})return false
        cancel();return true
    }
    fun cancel(){entries.clear()}
    fun seek(target:Int){cancel();position=target.coerceIn(0,total)}
}
