package com.tifloacosta.nativeprototype
class ReaderNeuralTextFragmentsTest {
    @org.junit.Test fun contract(){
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
    val long="Árbol 😀 e\u0301 中文. ".repeat(100_000)
    val stream=checkNotNull(ReaderNeuralTextFragments.Cursor.at(long))
    val reconstructed=StringBuilder()
    while(true){val f=stream.next(1200)?:break;reconstructed.append(f.text)}
    check(reconstructed.toString()==long&&stream.position==long.length)
    val resumed=checkNotNull(ReaderNeuralTextFragments.Cursor.at("ab😀cd",4))
    check(resumed.next(2)?.text=="cd"&&resumed.position==6)
    check(resumed.next(2)==null)
    check(ReaderNeuralTextFragments.Cursor.at("ab😀cd",3)==null)
    check(ReaderNeuralTextFragments.Cursor.at("")?.position==0)
    val export="Capítulo 1. 😀 Acción.\n"+"z".repeat(2500)+"  "
    for(limit in listOf(2,17,180,1200)){
        val parts=ReaderNeuralTextFragments.exportParts(export,limit)
        check(parts.all{it.isNotEmpty()&&it.length<=limit})
        check(parts.joinToString("")==export)
    }
    check(ReaderNeuralTextFragments.exportParts("    ",2).toList()==listOf("  ","  "))
    check(ReaderNeuralTextFragments.exportParts("",2).none())
    check(runCatching{ReaderNeuralTextFragments.exportParts(export,1)}.isFailure)
    check(runCatching{ReaderNeuralTextFragments.exportParts(export,1201)}.isFailure)
    println("Neural text fragments smoke passed")
}

}
