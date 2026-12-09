package com.tifloacosta.nativeprototype

class ReaderNeuralSelectionTest {
    @org.junit.Test fun contract() {
    val a="a".repeat(64);val b="b".repeat(64)
    val stored=ReaderNeuralSelection.Stored.Neural(ReaderNeuralReadingGate.Choice("kokoro:ef_dora",setOf(b,a)))
    val canonical="v1|neural|kokoro:ef_dora|$a,$b"
    val s=ReaderNeuralSelection
    check(s.encode(stored)==canonical && s.decode(canonical)==stored)
    check(s.effective(null,null)==ReaderNeuralSelection.Stored.ExistingEngine)
    check(s.effective(canonical,null)==stored)
    check(s.effective(canonical,"v1|existing")==ReaderNeuralSelection.Stored.ExistingEngine)
    check(s.effective("broken",canonical)==stored)
    check(s.effective(canonical,"")==ReaderNeuralSelection.Stored.Invalid)
    check(s.effective("broken",null)==ReaderNeuralSelection.Stored.Invalid)
    for(bad in listOf("v2|neural|kokoro:ef_dora|$a,$b","v1|neural|kokoro:ef_dora|$b,$a","v1|neural|kokoro:ef_dora|$a,$a","v1|neural|../voice|$a","v1|neural|voice|${a.uppercase()}","v1|neural|voice|","v1|existing|","v1|neural|voice|$a\n"))check(s.decode(bad)==ReaderNeuralSelection.Stored.Invalid)
    check(s.encode(ReaderNeuralSelection.Stored.Neural(ReaderNeuralReadingGate.Choice("voice",emptySet())))==null)
    println("Neural selection persistence smoke passed")
}

}
