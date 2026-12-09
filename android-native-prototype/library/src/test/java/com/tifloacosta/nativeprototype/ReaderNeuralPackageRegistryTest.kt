package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import java.nio.file.Files
import java.io.File

class ReaderNeuralPackageRegistryTest {
    @Test fun persistedReferencesProtectSharedAndOldPackages() {
        val root = Files.createTempDirectory("reader-registry").toFile()
        try {
            val r = ReaderNeuralPackageRegistry
            val e = "a".repeat(64); val a = "b".repeat(64); val b = "c".repeat(64)
            val installed = setOf(e,a,b)
            val missing = r.read(root)
            assertEquals(ReaderNeuralPackageRegistry.State.Missing,missing)
            assertNull(r.removable(missing,installed,emptySet(),emptySet()))
            val original = ReaderNeuralPackageRegistry.Snapshot(mapOf("kokoro:ef_dora" to setOf(e,a),"kokoro:em_alex" to setOf(e,b)))
            assertTrue(r.write(root,missing,original))
            val saved = r.read(root)
            assertEquals(ReaderNeuralPackageRegistry.State.Ready(original),saved)
            assertTrue(r.removable(saved,installed,emptySet(),emptySet())!!.isEmpty())
            val next = ReaderNeuralPackageRegistry.Snapshot(mapOf("kokoro:em_alex" to setOf(e,b)))
            assertFalse(r.write(root,missing,next))
            assertTrue(r.write(root,saved,next))
            assertEquals(setOf(a),r.removable(r.read(root),installed,emptySet(),emptySet()))
            assertTrue(r.removable(r.read(root),installed,setOf(a),emptySet())!!.isEmpty())
            assertTrue(r.removable(r.read(root),installed,emptySet(),setOf(a))!!.isEmpty())
            File(root,"voice-packages.json").writeText("broken")
            val invalid = r.read(root)
            assertEquals(ReaderNeuralPackageRegistry.State.Invalid,invalid)
            assertNull(r.removable(invalid,installed,emptySet(),emptySet()))
            assertFalse(r.write(root,invalid,ReaderNeuralPackageRegistry.Snapshot(emptyMap())))
        } finally { root.deleteRecursively() }
    }
}
