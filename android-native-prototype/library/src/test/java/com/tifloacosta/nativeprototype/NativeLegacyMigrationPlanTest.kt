package com.tifloacosta.nativeprototype

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeLegacyMigrationPlanTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun checksum(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test fun verifiesWithoutChangingSourceAndKeepsStableIdentity() {
        val root = temporary.newFolder("old")
        val dir = File(root, "items").apply { mkdir() }
        val payload = "Texto de prueba".toByteArray()
        val file = File(dir, "book.txt").apply { writeBytes(payload) }
        val source = NativeLegacyMigrationPlan.Source("old-id", checksum(payload), "items/book.txt", payload.size.toLong())
        val first = NativeLegacyMigrationPlan.verify(root, source)
        val again = NativeLegacyMigrationPlan.verify(root, source.copy(sha256 = source.sha256.uppercase()))
        assertEquals(first.destinationId, again.destinationId)
        assertNotEquals(first.destinationId, NativeLegacyMigrationPlan.destinationId("other-id", source.sha256))
        assertEquals(file.canonicalFile, first.file)
        assertArrayEquals(payload, file.readBytes())
        assertEquals(setOf("book.txt"), dir.list()!!.toSet())
    }

    @Test fun rejectsMissingTraversalAndAbsolutePaths() {
        val root = temporary.newFolder("old")
        val outside = temporary.newFile("outside.txt").apply { writeText("outside") }
        for (path in listOf("../outside.txt", outside.absolutePath, "missing.txt", "a/../b", "a//b", "a\\b")) {
            assertThrows(IOException::class.java) { NativeLegacyMigrationPlan.resolve(root, path) }
        }
        assertEquals("outside", outside.readText())
    }

    @Test fun rejectsIncorrectSizeAndChecksumWithoutChangingFile() {
        val root = temporary.newFolder("old")
        val bytes = byteArrayOf(1, 2, 3)
        val file = File(root, "book").apply { writeBytes(bytes) }
        val source = NativeLegacyMigrationPlan.Source("old-id", checksum(bytes), "book", bytes.size.toLong())
        assertThrows(IOException::class.java) {
            NativeLegacyMigrationPlan.verify(root, source.copy(sizeBytes = 2))
        }
        assertThrows(IOException::class.java) {
            NativeLegacyMigrationPlan.verify(root, source.copy(sha256 = "0".repeat(64)))
        }
        assertArrayEquals(bytes, file.readBytes())
    }
}
