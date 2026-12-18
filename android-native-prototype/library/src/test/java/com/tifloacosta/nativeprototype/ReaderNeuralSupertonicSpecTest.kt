package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class ReaderNeuralSupertonicSpecTest {
    @Test fun immutableSevenFilePackageAndNineteenVariants() {
        val spec = ReaderNeuralSupertonicSpec
        assertEquals(7, spec.files.size)
        assertNotNull(ReaderNeuralModelVerifier.requiredBytes(spec.files.map { it.artifact }))
        assertEquals(spec.files.size, spec.files.map { it.name }.toSet().size)
        assertEquals(19, spec.variants.size)
        assertEquals(19, spec.variants.map { it.id }.toSet().size)
        assertEquals(10, spec.variants.count { it.language == "es" })
        assertEquals(0, spec.variants.first { it.id == "supertonic3:F1:es" }.speaker)
        assertEquals(9, spec.variants.first { it.id == "supertonic3:M5:ar" }.speaker)
        assertEquals("OpenRAIL-M", spec.licenseName)
        assertEquals(64, spec.licenseSHA256.length)
    }

    @Test fun diagnosticSpecCannotActivateSupertonicInProduction() {
        assertTrue(ReaderNeuralApprovedManifest.production().voices.keys.none { it.startsWith("supertonic3:") })
        assertTrue(ReaderNeuralNativeAdapters.production().none { it.runtime.choice.voice.startsWith("supertonic3:") })
    }
}
