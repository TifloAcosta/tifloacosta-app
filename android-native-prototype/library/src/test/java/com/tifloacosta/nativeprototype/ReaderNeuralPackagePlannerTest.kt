package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*

class ReaderNeuralPackagePlannerTest {
    private val engine = "a".repeat(64)
    private val voiceA = "b".repeat(64)
    private val voiceB = "c".repeat(64)
    private val v2 = "d".repeat(64)
    private val packages = listOf(ReaderNeuralPackagePlanner.Package(engine,1000),
        ReaderNeuralPackagePlanner.Package(voiceA,20),ReaderNeuralPackagePlanner.Package(voiceB,30),
        ReaderNeuralPackagePlanner.Package(v2,1100))
    private val voices = listOf(ReaderNeuralPackagePlanner.Voice("a",listOf(engine,voiceA)),
        ReaderNeuralPackagePlanner.Voice("b",listOf(engine,voiceB)),
        ReaderNeuralPackagePlanner.Voice("a-v2",listOf(v2,voiceA)))
    private fun plan(selected:Set<String>, installed:Set<String> = emptySet(),
                     leased:Set<String> = emptySet(), pending:Set<String> = emptySet()) =
        ReaderNeuralPackagePlanner.plan(packages,voices,selected,installed,leased,pending)
    @Test fun shareEngineAndCountOnlyMissingBytes() {
        assertEquals(1050L,plan(setOf("a","b"))?.additionalBytes)
        val p = requireNotNull(plan(setOf("a","b"),setOf(engine,voiceA)))
        assertEquals(setOf(voiceB),p.download)
        assertEquals(setOf(engine,voiceA),p.reuse)
        assertEquals(30L,p.additionalBytes)
    }
    @Test fun preserveSharedOrActivePackages() {
        val installed = setOf(engine,voiceA,voiceB)
        assertEquals(setOf(voiceA),plan(setOf("b"),installed)?.removable)
        assertEquals(setOf(voiceA,voiceB),plan(emptySet(),installed,setOf(engine))?.removable)
        assertEquals(setOf(voiceB),plan(emptySet(),installed,setOf(engine),setOf(voiceA))?.removable)
        assertEquals(installed,plan(emptySet(),installed)?.removable)
    }
    @Test fun versionIdentityAndInvalidInput() {
        val p = requireNotNull(plan(setOf("a-v2"),setOf(engine,voiceA),setOf(engine)))
        assertEquals(setOf(v2),p.download)
        assertEquals(1100L,p.additionalBytes)
        assertTrue(p.removable.isEmpty())
        assertNull(plan(setOf("unknown")))
        assertNull(plan(emptySet(),leased=setOf("unknown")))
        assertNull(ReaderNeuralPackagePlanner.plan(packages+packages[0],voices,emptySet(),emptySet(),emptySet(),emptySet()))
        assertNull(ReaderNeuralPackagePlanner.plan(packages,voices+ReaderNeuralPackagePlanner.Voice("broken",listOf("missing")),emptySet(),emptySet(),emptySet(),emptySet()))
        val overflow = listOf(ReaderNeuralPackagePlanner.Package(engine,Long.MAX_VALUE),ReaderNeuralPackagePlanner.Package(voiceA,1))
        assertNull(ReaderNeuralPackagePlanner.plan(overflow,listOf(voices[0]),setOf("a"),emptySet(),emptySet(),emptySet()))
    }
}
