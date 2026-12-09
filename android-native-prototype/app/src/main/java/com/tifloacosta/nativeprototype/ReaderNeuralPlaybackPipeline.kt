package com.tifloacosta.nativeprototype

import java.util.UUID

/** Player-side queue: one active clip and one prepared clip. Positions are UTF-16.
 * Pause retains the active player frame; stop/seek invalidate all tickets. */
internal class ReaderNeuralPlaybackPipeline private constructor(private val source:String,private val limit:Int,from:Int) {
    data class Request(val ticket:ReaderNeuralBuffer.Ticket,val text:String)
    sealed class Clip {
        data class Speech(val ticket:ReaderNeuralBuffer.Ticket,val wav:ByteArray):Clip()
        data class Whitespace(val ticket:ReaderNeuralBuffer.Ticket):Clip()
    }
    private val total=source.length
    private var cursor=checkNotNull(ReaderNeuralTextFragments.Cursor.at(source,from))
    private val buffer=ReaderNeuralBuffer(total,from)
    private val pending=mutableMapOf<UUID,Request>()
    private val ready=mutableMapOf<UUID,Clip>()
    var paused=false;private set
    val position:Int get()=buffer.position
    val finished:Boolean get()=position==total
    companion object {
        fun create(text:String,from:Int=0,limit:Int):ReaderNeuralPlaybackPipeline? {
            if(limit !in 2..1200||ReaderNeuralTextFragments.Cursor.at(text,from)==null)return null
            return ReaderNeuralPlaybackPipeline(text,limit,from)
        }
    }
    fun reserve():Request? {
        if(paused||!buffer.canReserve||cursor.position!=buffer.nextOffset)return null
        val fragment=cursor.next(limit)?:return null
        val ticket=buffer.reserve(fragment.start,fragment.end)?:return null
        val request=Request(ticket,fragment.text)
        if(fragment.text.isBlank()){
            check(buffer.generated(ticket));ready[ticket.id]=Clip.Whitespace(ticket)
        }else pending[ticket.id]=request
        return request
    }
    fun needsAudio(request:Request)=pending[request.ticket.id]?.ticket==request.ticket
    fun generated(ticket:ReaderNeuralBuffer.Ticket,wav:ByteArray):Boolean {
        if(pending[ticket.id]?.ticket!=ticket)return false
        if(ReaderNeuralAudioContract.validate(wav)==null){failed(ticket);return false}
        if(!buffer.generated(ticket))return false
        pending.remove(ticket.id);ready[ticket.id]=Clip.Speech(ticket,wav.copyOf());return true
    }
    fun beginPlayback():Clip? {
        if(paused)return null
        val ticket=buffer.beginPlayback()?:return null
        return ready.remove(ticket.id)
    }
    fun completed(ticket:ReaderNeuralBuffer.Ticket)=!paused&&buffer.completed(ticket)
    fun failed(ticket:ReaderNeuralBuffer.Ticket):Boolean {
        if(!buffer.failed(ticket))return false
        reset();return true
    }
    private fun reset(){pending.clear();ready.clear();cursor=checkNotNull(ReaderNeuralTextFragments.Cursor.at(source,position))}
    fun pause(){paused=true}
    fun resume(){paused=false}
    fun seek(target:Int):Boolean {
        val next=ReaderNeuralTextFragments.Cursor.at(source,target)?:return false
        buffer.seek(target);pending.clear();ready.clear();cursor=next;return true
    }
    fun stop(){buffer.cancel();reset();paused=true}
}
