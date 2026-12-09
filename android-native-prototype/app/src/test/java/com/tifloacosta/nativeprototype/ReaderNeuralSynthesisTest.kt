package com.tifloacosta.nativeprototype

class ReaderNeuralSynthesisTest {
    @org.junit.Test fun contract(){
    val choice=ReaderNeuralReadingGate.Choice("fixture",setOf("p"))
    val events=mutableListOf<String>()
    var cancelled=false;var invalid=false;var lateCancel=false
    val s=ReaderNeuralSynthesis<Int,String>(
        {c->check(c==choice);events.add("acquire");1}, {events.add("release")},
        {handle,text,_->
            check(handle=="fixture"&&text==" Hola. ");events.add("render")
            if(lateCancel)cancelled=true
            if(invalid)byteArrayOf(0) else {
                val pcm=ReaderLocalPCM(1_440_044);pcm.append(floatArrayOf(0.25f,-0.25f)){false};pcm.finish{false}
            }
        }, {events.add("close")})
    try{s.open(ReaderNeuralReadingGate.Decision.Denied){error("factory")};error("accepted")}catch(e:ReaderNeuralSession.Failure){check(e.reason==ReaderNeuralSession.Reason.DENIED)}
    check(events.isEmpty())
    s.open(ReaderNeuralReadingGate.Decision.Ready(choice)){events.add("open");"fixture"}
    fun fail(reason:ReaderNeuralSynthesis.Reason,body:()->Unit){try{body();error("accepted")}catch(e:ReaderNeuralSynthesis.Failure){check(e.reason==reason)}}
    fail(ReaderNeuralSynthesis.Reason.EMPTY_TEXT){s.synthesize("  "){false}}
    fail(ReaderNeuralSynthesis.Reason.CANCELLED){s.synthesize(" Hola. "){true}}
    check(events==listOf("acquire","open"))
    val audio=s.synthesize(" Hola. "){false};check(audio.frames==2&&audio.wav.size==48)
    invalid=true;fail(ReaderNeuralSynthesis.Reason.INVALID_AUDIO){s.synthesize(" Hola. "){false}}
    invalid=false;lateCancel=true;fail(ReaderNeuralSynthesis.Reason.CANCELLED){s.synthesize(" Hola. "){cancelled}}
    s.close();s.close()
    check(events==listOf("acquire","open","render","render","render","close","release"))
    println("Neural synthesis smoke passed")
}

}
