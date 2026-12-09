package com.tifloacosta.nativeprototype

import java.util.UUID

class ReaderNeuralRuntimeOwnerTest {
    @org.junit.Test fun contract(){
    val c=ReaderNeuralReadingGate.Choice("fixture:voice",setOf("p"))
    val stored=ReaderNeuralSelection.Stored.Neural(c)
    val events=mutableListOf<String>();var present=true;var partial=false;var closeFails=false
    val a=ReaderNeuralRuntimeOwner.Adapter<Int,String>(
        ReaderNeuralReadingGate.Runtime(c,setOf(ReaderNeuralReadingGate.Use.READING,ReaderNeuralReadingGate.Use.AUDIO,ReaderNeuralReadingGate.Use.DAISY),true),12,
        {events.add("open");if(partial)ReaderNeuralSession.OpenResult.FailedPartial("h") else ReaderNeuralSession.OpenResult.Opened("h")},
        {h,text,_->check(h=="h"&&text=="Hola 😀");events.add("render");val pcm=ReaderLocalPCM(100);pcm.append(floatArrayOf(.25f,-.25f)){false};pcm.finish{false}},
        {events.add("close");if(closeFails)error("close")})
    val o=ReaderNeuralRuntimeOwner(mapOf(c.voice to c.packages),listOf(a),{present},{events.add("acquire");1},{events.add("release")})
    val reading=ReaderNeuralReadingGate.Use.READING
    check(o.choices(ReaderNeuralReadingGate.Use.PREVIEW).isEmpty()&&o.choices(reading)==listOf(c))
    check(o.start(ReaderNeuralSelection.Stored.Invalid,reading)==ReaderNeuralRuntimeOwner.Start.Blocked(ReaderNeuralReadingGate.Decision.Denied))
    check(o.start(ReaderNeuralSelection.Stored.ExistingEngine,reading)==ReaderNeuralRuntimeOwner.Start.Blocked(ReaderNeuralReadingGate.Decision.ExistingEngine))
    check(o.start(stored,ReaderNeuralReadingGate.Use.PREVIEW)==ReaderNeuralRuntimeOwner.Start.Blocked(ReaderNeuralReadingGate.Decision.Unsupported))
    present=false;check(o.start(stored,reading)==ReaderNeuralRuntimeOwner.Start.Blocked(ReaderNeuralReadingGate.Decision.NeedsInstall));present=true
    check(events.isEmpty())
    for(use in listOf(reading,ReaderNeuralReadingGate.Use.AUDIO,ReaderNeuralReadingGate.Use.DAISY)){
        val started=o.start(stored,use) as ReaderNeuralRuntimeOwner.Start.Started
        check(started.limit==12&&o.start(stored,use)==ReaderNeuralRuntimeOwner.Start.Busy)
        check(runCatching{o.render(UUID.randomUUID(),"Hola 😀"){false}}.isFailure)
        check(runCatching{o.render(started.id,"a".repeat(13)){false}}.isFailure)
        check(ReaderNeuralAudioContract.validate(o.render(started.id,"Hola 😀"){false})?.frames==2)
        check(o.close(started.id)&&!o.close(started.id))
    }
    check(events==List(3){listOf("acquire","open","render","close","release")}.flatten())
    events.clear();partial=true;closeFails=true
    val pending=o.start(stored,reading) as ReaderNeuralRuntimeOwner.Start.CleanupRequired
    check(events==listOf("acquire","open","close")&&o.start(stored,reading)==ReaderNeuralRuntimeOwner.Start.Busy)
    check(runCatching{o.render(pending.id,"Hola 😀"){false}}.isFailure)
    closeFails=false;check(o.close(pending.id));check(events==listOf("acquire","open","close","close","release"))
    val duplicate=ReaderNeuralRuntimeOwner(mapOf(c.voice to c.packages),listOf(a,a),{true},{error("acquire")},{error("release")})
    check(duplicate.choices(reading).isEmpty()&&duplicate.start(stored,reading)==ReaderNeuralRuntimeOwner.Start.Blocked(ReaderNeuralReadingGate.Decision.Unsupported))
    println("Neural runtime owner smoke passed")
}

}
