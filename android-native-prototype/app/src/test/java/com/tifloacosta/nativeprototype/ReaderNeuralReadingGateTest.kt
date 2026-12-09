package com.tifloacosta.nativeprototype

class ReaderNeuralReadingGateTest {
    @org.junit.Test fun contract() {
    val a=ReaderNeuralReadingGate.Choice("fixture:voice",setOf("p1","p2"))
    val old=a.copy(packages=setOf("p1"))
    val approved=mapOf(a.voice to a.packages)
    val uses=ReaderNeuralReadingGate.Use.entries
    val reading=uses[0]
    val runtime=ReaderNeuralReadingGate.Runtime(a,setOf(uses[0],uses[2],uses[3]),true)
    fun resolve(c:ReaderNeuralReadingGate.Choice?=a,use:ReaderNeuralReadingGate.Use=reading,
                manifest:Map<String,Set<String>> = approved,installed:Set<String> = a.packages,
                runtimes:List<ReaderNeuralReadingGate.Runtime> = listOf(runtime)) =
        ReaderNeuralReadingGate.resolve(c,use,manifest,installed,runtimes)
    check(resolve(null)==ReaderNeuralReadingGate.Decision.ExistingEngine)
    check(resolve(manifest=emptyMap())==ReaderNeuralReadingGate.Decision.Denied)
    check(resolve(old)==ReaderNeuralReadingGate.Decision.NeedsReselection)
    check(resolve(installed=setOf("p1"))==ReaderNeuralReadingGate.Decision.NeedsInstall)
    check(resolve(use=uses[1])==ReaderNeuralReadingGate.Decision.Unsupported)
    check(resolve(runtimes=emptyList())==ReaderNeuralReadingGate.Decision.Unsupported)
    check(resolve(runtimes=listOf(runtime,runtime))==ReaderNeuralReadingGate.Decision.Unsupported)
    check(resolve(runtimes=listOf(runtime.copy(offline=false)))==ReaderNeuralReadingGate.Decision.Unsupported)
    for(use in runtime.uses)check(resolve(use=use)==ReaderNeuralReadingGate.Decision.Ready(a))
    val playback=ReaderNeuralReadingGate.Playback(10)
    check(playback.begin(9)==null)
    val first=checkNotNull(playback.begin(20));check(playback.position==10)
    playback.stop();check(!playback.completed(first)&&playback.position==10)
    val second=checkNotNull(playback.begin(20));playback.seek(40)
    check(!playback.completed(second)&&playback.position==40)
    val third=checkNotNull(playback.begin(50));val fourth=checkNotNull(playback.begin(60))
    check(!playback.completed(third)&&playback.position==40)
    check(playback.completed(fourth)&&playback.position==60)
    check(!playback.completed(fourth))
    println("Reader neural reading gate: 18 checks passed")
}

}
