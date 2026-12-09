package com.tifloacosta.nativeprototype

class ReaderNeuralPlaybackPipelineTest {
    @org.junit.Test fun contract(){
    val pcm=ReaderLocalPCM(100);pcm.append(floatArrayOf(.25f,-.25f)){false};val wav=pcm.finish{false}
    val source="Hola.    😀 Acción.\n"+"x".repeat(10000)
    val p=checkNotNull(ReaderNeuralPlaybackPipeline.create(source,limit=4))
    val a=checkNotNull(p.reserve());val b=checkNotNull(p.reserve())
    check(p.reserve()==null&&p.position==0)
    check(p.generated(b.ticket,wav)&&p.beginPlayback()==null)
    check(p.generated(a.ticket,wav))
    val active=(p.beginPlayback() as ReaderNeuralPlaybackPipeline.Clip.Speech).ticket
    p.pause();check(p.reserve()==null&&p.beginPlayback()==null&&!p.completed(active)&&p.position==0)
    p.resume();check(p.completed(active)&&p.position==a.ticket.end)
    p.stop();check(!p.generated(b.ticket,wav)&&!p.completed(b.ticket))
    p.resume();check(p.seek(0))
    val bad=checkNotNull(p.reserve());check(!p.generated(bad.ticket,byteArrayOf(0))&&p.position==0)
    val joined=StringBuilder();var count=0
    while(!p.finished){
        val request=checkNotNull(p.reserve());joined.append(request.text)
        if(p.needsAudio(request))check(p.generated(request.ticket,wav))
        val t=when(val clip=checkNotNull(p.beginPlayback())){
            is ReaderNeuralPlaybackPipeline.Clip.Speech->clip.ticket
            is ReaderNeuralPlaybackPipeline.Clip.Whitespace->clip.ticket
        }
        check(p.completed(t));count++
    }
    check(joined.toString()==source&&p.position==source.length&&count>2000)
    val e=checkNotNull(ReaderNeuralPlaybackPipeline.create("😀a",limit=2))
    check(!e.seek(1)&&e.position==0)
    println("Neural playback pipeline smoke passed")
}

}
