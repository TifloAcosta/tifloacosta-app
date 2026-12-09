package com.tifloacosta.nativeprototype

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Main-thread player. The existing installer executor alone owns inference and leases.
 * Audio focus, service lifetime and persisted position are supplied by the reader service. */
@RequiresApi(26)
internal class ReaderNeuralNativePlayback(
    private val context:Context, private val attributes:AudioAttributes
) {
    private val main=Handler(Looper.getMainLooper())
    private val owner=ReaderNeuralInstallController.get(context)
    private data class Request(
        val text:String,val book:UUID,val offset:Int,val speed:Float,
        val progress:(Int)->Unit,val finish:()->Unit,val error:()->Unit
    )
    private var request:Request?=null
    private var generation=0L
    private var opening=false
    private var closing=false
    private var cleanupToken:UUID?=null
    private var openCancellation:AtomicBoolean?=null
    private var renderCancellation:AtomicBoolean?=null
    private var session:UUID?=null
    private var queue:ReaderNeuralPlaybackPipeline?=null
    private var player:MediaPlayer?=null
    private var file:File?=null
    private var activeTicket:ReaderNeuralBuffer.Ticket?=null
    private var completedWhilePaused=false
    private var paused=false
    val hasWork:Boolean get()=request!=null

    fun start(text:String,book:UUID,offset:Int,speed:Float,
              progress:(Int)->Unit,finish:()->Unit,error:()->Unit) {
        stop()
        request=Request(text,book,offset,speed,progress,finish,error)
        paused=false
        beginIfPossible()
    }
    private fun beginIfPossible(){
        val r=request?:return
        if(opening||closing||session!=null)return
        val controller=owner?:run{fail();return}
        cleanupToken?.let{closeSession(it);return}
        opening=true
        val token=generation
        val cancelled=AtomicBoolean(false);openCancellation=cancelled
        controller.startLocal(r.book,ReaderNeuralReadingGate.Use.READING,cancelled){result->
            opening=false;openCancellation=null
            if(token!=generation||cancelled.get()){
                when(result){
                    is ReaderNeuralRuntimeOwner.Start.Started->closeSession(result.id)
                    is ReaderNeuralRuntimeOwner.Start.CleanupRequired->closeSession(result.id)
                    else->beginIfPossible()
                }
                return@startLocal
            }
            when(result){
                is ReaderNeuralRuntimeOwner.Start.Started->{
                    session=result.id
                    queue=ReaderNeuralPlaybackPipeline.create(r.text,r.offset,result.limit)
                    if(queue==null){fail();return@startLocal}
                    if(paused)queue?.pause()
                    pump()
                }
                is ReaderNeuralRuntimeOwner.Start.CleanupRequired->{
                    cleanupToken=result.id;fail()
                }
                else->fail()
            }
        }
    }
    private fun closeSession(id:UUID){
        val controller=owner?:return
        closing=true
        controller.closeLocal(id){result->
            closing=false
            if(result.getOrDefault(false)){
                if(cleanupToken==id)cleanupToken=null
                beginIfPossible()
            }else{
                cleanupToken=id
                if(request!=null)fail()
            }
        }
    }
    private fun pump(){
        if(paused)return
        val r=request?:return
        val q=queue?:return
        val id=session?:return
        val controller=owner?:run{fail();return}
        repeat(4){
            if(player==null){
                when(val clip=q.beginPlayback()){
                    is ReaderNeuralPlaybackPipeline.Clip.Whitespace->{
                        if(!q.completed(clip.ticket)){fail();return}
                        r.progress(q.position)
                    }
                    is ReaderNeuralPlaybackPipeline.Clip.Speech->{
                        if(!playClip(clip,r.speed)){fail();return}
                    }
                    null->Unit
                }
            }
            if(q.finished){val done=r.finish;stop();done();return}
            if(renderCancellation==null){
                val next=q.reserve()
                if(next!=null){
                    if(!q.needsAudio(next))return@repeat
                    val token=generation
                    val cancelled=AtomicBoolean(false)
                    renderCancellation=cancelled
                    controller.renderLocal(id,next.text,cancelled){result->
                        if(token!=generation||cancelled.get())return@renderLocal
                        renderCancellation=null
                        val wav=result.getOrNull()
                        if(wav==null||!q.generated(next.ticket,wav)){fail();return@renderLocal}
                        pump()
                    }
                }
            }
            if(player!=null||renderCancellation!=null)return
        }
        val token=generation
        main.post{if(token==generation)pump()}
    }
    private fun playClip(clip:ReaderNeuralPlaybackPipeline.Clip.Speech,speed:Float):Boolean{
        return try{
            val target=File.createTempFile("tiflo-reader-local-",".wav",context.cacheDir)
            file=target;target.writeBytes(clip.wav)
            val media=MediaPlayer()
            player=media;activeTicket=clip.ticket
            media.setAudioAttributes(attributes)
            media.setDataSource(target.absolutePath)
            media.setOnCompletionListener{completed(it)}
            media.setOnErrorListener{m,_,_->if(m===player)fail();true}
            media.prepare()
            media.playbackParams=media.playbackParams.setSpeed(speed.coerceIn(.6f,2f))
            media.start()
            true
        }catch(_:Exception){releaseMedia();false}
    }
    private fun completed(media:MediaPlayer){
        if(player!==media)return
        val ticket=activeTicket?:return
        val q=queue?:return
        if(paused){completedWhilePaused=true;return}
        releaseMedia()
        if(!q.completed(ticket)){fail();return}
        request?.progress?.invoke(q.position)
        pump()
    }
    fun pause(){
        paused=true;queue?.pause()
        try{player?.pause()}catch(_:Exception){fail()}
    }
    fun resume(){
        paused=false;queue?.resume()
        if(completedWhilePaused){
            completedWhilePaused=false
            player?.let{completed(it);return}
        }
        try{player?.start()}catch(_:Exception){fail();return}
        pump()
    }
    private fun releaseMedia(){
        val old=player;player=null;activeTicket=null
        try{old?.setOnCompletionListener(null);old?.setOnErrorListener(null);old?.release()}catch(_:Exception){}
        file?.delete();file=null
        completedWhilePaused=false
    }
    private fun fail(){val error=request?.error;stop();error?.invoke()}
    fun stop(){
        generation++
        request=null;paused=true
        openCancellation?.set(true)
        renderCancellation?.set(true);renderCancellation=null
        queue?.stop();queue=null
        releaseMedia()
        val id=session;session=null
        if(id!=null)closeSession(id)
    }
}
