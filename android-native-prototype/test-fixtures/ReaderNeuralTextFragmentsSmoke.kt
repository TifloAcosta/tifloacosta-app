package com.tifloacosta.nativeprototype
fun main(){
    val source="  Hola, acción. Bonjour ! Grüße. Ciao, olá. 😀 e\u0301 中文\n"+"x".repeat(120_001)+"  "
    var position=0
    val joined=StringBuilder()
    while(position<source.length){
        val f=checkNotNull(ReaderNeuralTextFragments.next(source,position,1200))
        check(f.start==position&&f.end>position&&f.end-position==f.text.length&&f.end-position<=1200)
        joined.append(f.text);position=f.end
    }
    check(joined.toString()==source)
    check(ReaderNeuralTextFragments.next("😀a",1,2)==null)
    check(ReaderNeuralTextFragments.next("😀a",0,2)?.text=="😀")
    check(ReaderNeuralTextFragments.next("abc",0,1)==null)
    check(ReaderNeuralTextFragments.next("abc",3,2)==null)
    check(ReaderNeuralTextFragments.next("abc",-1,2)==null)
    check(ReaderNeuralTextFragments.next("ab cd ef",0,6)?.text=="ab cd ")
    println("Neural text fragments smoke passed")
}
