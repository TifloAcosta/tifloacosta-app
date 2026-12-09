package com.tifloacosta.nativeprototype

class ReaderNeuralSessionTest {
    @org.junit.Test fun contract(){
    val c=ReaderNeuralReadingGate.Choice("fixture",setOf("p"))
    val events=mutableListOf<String>()
    var allowed=true
    val s=ReaderNeuralSession<Int,String>({choice->
        check(choice==c);events.add("acquire");if(allowed)1 else null
    },{n->check(n==1);events.add("release")})
    fun fail(reason:ReaderNeuralSession.Reason,body:()->Unit){
        try{body();error("unexpected success")}catch(e:ReaderNeuralSession.Failure){check(e.reason==reason)}
    }
    val ready=ReaderNeuralReadingGate.Decision.Ready(c)
    fail(ReaderNeuralSession.Reason.DENIED){s.open(ReaderNeuralReadingGate.Decision.Denied){error("unexpected factory")}}
    check(events.isEmpty())
    allowed=false
    fail(ReaderNeuralSession.Reason.UNAVAILABLE){s.open(ready){error("unexpected factory")}}
    check(events==listOf("acquire"));allowed=true;events.clear()
    try{s.open(ready){events.add("open");throw IllegalArgumentException()};error("unexpected success")}catch(_:IllegalArgumentException){}
    check(events==listOf("acquire","open","release"));events.clear()
    s.open(ready){events.add("open");"handle"}
    fail(ReaderNeuralSession.Reason.BUSY){s.open(ready){error("unexpected factory")}}
    check(s.withHandle{it}=="handle")
    fail(ReaderNeuralSession.Reason.CLOSE_FAILED){s.close{events.add("closeFail");throw IllegalArgumentException()}}
    check(events==listOf("acquire","open","closeFail"))
    fail(ReaderNeuralSession.Reason.UNAVAILABLE){s.withHandle{error("unexpected handle")}}
    s.close{events.add("close")}
    s.close{error("duplicate close")}
    check(events==listOf("acquire","open","closeFail","close","release"))
    fail(ReaderNeuralSession.Reason.UNAVAILABLE){s.withHandle{error("unexpected handle")}}
    events.clear()
    fail(ReaderNeuralSession.Reason.PARTIAL_OPEN){s.openRecoverable(ready){events.add("partial");ReaderNeuralSession.OpenResult.FailedPartial("partial")}}
    check(events==listOf("acquire","partial"))
    fail(ReaderNeuralSession.Reason.UNAVAILABLE){s.withHandle{error("unexpected handle")}}
    fail(ReaderNeuralSession.Reason.BUSY){s.openRecoverable(ready){error("unexpected factory")}}
    fail(ReaderNeuralSession.Reason.CLOSE_FAILED){s.close{check(it=="partial");events.add("retryFail");throw IllegalArgumentException()}}
    check(events==listOf("acquire","partial","retryFail"))
    s.close{check(it=="partial");events.add("retryOK")}
    check(events==listOf("acquire","partial","retryFail","retryOK","release"))
    events.clear()
    try{s.openRecoverable(ready){ReaderNeuralSession.OpenResult.FailedClean(IllegalArgumentException())};error("unexpected success")}catch(_:IllegalArgumentException){}
    check(events==listOf("acquire","release"))
    println("Neural session smoke passed")
}

}
