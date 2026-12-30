package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

/** Only staged into the private debug worktree; no downloads or native audio repeat. */
class ReaderNeuralAndroid18OwnerQAPackageTest {
    @Test fun exactPrivateCatalogAndRuntimeRoutes() {
        val m=checkNotNull(ReaderNeuralAndroid18OwnerQARegistry.packagesForOwner())
        assertFalse(m.public18)
        assertTrue(m.ownerQA)
        assertEquals(86,m.voices.size)
        assertTrue(ReaderNeuralAndroid18Scope.exactIDs(m.voices.keys))
        assertEquals(6,m.packages.size)
        assertEquals(mapOf("kokoro" to 50,"kitten-pico-es" to 4,"supertonic3" to 19,"magpie" to 13),
            m.voices.keys.groupingBy { it.substringBefore(':') }.eachCount())
        val abi=setOf("arm64-v8a")
        val id=checkNotNull(ReaderNeuralKokoroPackageSpec.exactPackageID(m))
        val japanese=ReaderNeuralAndroid18JapaneseTokenizer()
        val routes=ReaderNeuralKokoroPreviewBindings.adapters(m.voices,id,35,abi,japanese::tokenize)+
            ReaderNeuralKittenPreviewBindings.adapters(m,35,abi)+
            ReaderNeuralSupertonicPreviewBindings.adapters(m,35,abi)+
            ReaderNeuralMagpiePreviewBindings.adapters(m,35,abi,diagnosticPreviewAllowed=true)
        assertEquals(86,routes.size)
        assertEquals(m.voices.keys,routes.map { it.runtime.choice.voice }.toSet())
        for (adapter in routes) {
            assertEquals(ReaderNeuralReadingGate.Use.entries.toSet(),ReaderNeuralAndroid18Scope.uses(m,adapter.runtime))
            // A bare package list must not authorize reading outside the owner QA scope.
            assertEquals(adapter.runtime.uses,ReaderNeuralAndroid18Scope.uses(m.copy(ownerQA=false),adapter.runtime))
        }
    }
}
