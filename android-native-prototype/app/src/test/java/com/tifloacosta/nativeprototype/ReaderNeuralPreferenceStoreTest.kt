package com.tifloacosta.nativeprototype

import java.util.UUID

class ReaderNeuralPreferenceStoreTest {
    @org.junit.Test fun contract(){
    val backing=mutableMapOf<String,Any>()
    var writable=true
    val read:(String)->Any?={backing[it]}
    val write:(String,String?)->Boolean={key,value->
        if(!writable)false else {if(value==null)backing.remove(key) else backing[key]=value;true}
    }
    val store=ReaderNeuralPreferenceStore(read,write)
    val book=UUID.randomUUID();val other=UUID.randomUUID();val pkg="a".repeat(64)
    val choice=ReaderNeuralReadingGate.Choice("fixture:voice",setOf(pkg))
    val selected=ReaderNeuralSelection.Stored.Neural(choice)
    fun resolve(id:UUID?)=store.resolve(id,ReaderNeuralReadingGate.Use.READING,mapOf(choice.voice to setOf(pkg)),setOf(pkg),
        listOf(ReaderNeuralReadingGate.Runtime(choice,setOf(ReaderNeuralReadingGate.Use.READING),true)))
    check(resolve(book)==ReaderNeuralReadingGate.Decision.ExistingEngine)
    check(store.save(selected,null)&&resolve(book)==ReaderNeuralReadingGate.Decision.Ready(choice))
    check(store.save(ReaderNeuralSelection.Stored.ExistingEngine,book)&&resolve(book)==ReaderNeuralReadingGate.Decision.ExistingEngine)
    check(resolve(other)==ReaderNeuralReadingGate.Decision.Ready(choice))
    check(!store.save(ReaderNeuralSelection.Stored.Invalid,book)&&resolve(book)==ReaderNeuralReadingGate.Decision.ExistingEngine)
    writable=false
    check(!store.save(ReaderNeuralSelection.Stored.Inherit,book)&&resolve(book)==ReaderNeuralReadingGate.Decision.ExistingEngine)
    writable=true
    check(store.save(ReaderNeuralSelection.Stored.Inherit,book)&&resolve(book)==ReaderNeuralReadingGate.Decision.Ready(choice))
    val key="native-reader-neural-selection-v1-$book"
    backing[key]=17
    check(resolve(book)==ReaderNeuralReadingGate.Decision.Denied&&resolve(other)==ReaderNeuralReadingGate.Decision.Ready(choice))
    backing[key]="v99|existing"
    check(resolve(book)==ReaderNeuralReadingGate.Decision.Denied)
    val reopened=ReaderNeuralPreferenceStore(read,write)
    check(reopened.effective(book)==ReaderNeuralSelection.Stored.Invalid&&reopened.effective(other)==selected)
    check(store.save(ReaderNeuralSelection.Stored.Inherit,book))
    check(store.resolve(book,ReaderNeuralReadingGate.Use.READING,emptyMap(),emptySet(),emptyList())==ReaderNeuralReadingGate.Decision.Denied)
    check(store.save(ReaderNeuralSelection.Stored.Inherit,null)&&resolve(book)==ReaderNeuralReadingGate.Decision.ExistingEngine)
    println("Neural preference store smoke passed")
}

}
