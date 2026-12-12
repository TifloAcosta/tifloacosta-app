package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class NativeReaderRestoreRecoveryTest {
    private val first = "550e8400-e29b-41d4-a716-446655440000"
    private val second = "550e8400-e29b-41d4-a716-446655440001"

    @Test fun recoveryPreservesIndexedBooksAndSelectsOnlyUncommittedFiles() {
        val paths = listOf("$first.txt", "$first.001.mp3", "$second.txt", "$second.ocr-pdf/page-00001.txt")
        assertEquals(listOf("$second.txt", "$second.ocr-pdf/page-00001.txt"),
            NativeReaderBackup.uncommittedRestorePaths(paths, setOf(first)))
        assertEquals(emptyList<String>(), NativeReaderBackup.uncommittedRestorePaths(paths, setOf(first, second)))
        assertEquals(paths, NativeReaderBackup.uncommittedRestorePaths(paths, emptySet()))
    }

    @Test fun recoveryRejectsUnsafeOrDuplicateJournalEntries() {
        for (paths in listOf(listOf("$first.txt", "../index.json"), listOf("$first.txt", "$first.txt"), listOf("index.json"))) {
            try {
                NativeReaderBackup.uncommittedRestorePaths(paths, emptySet())
                fail("Unsafe journal accepted")
            } catch (_: IOException) {
                // Refuse the entire recovery plan before deleting anything.
            }
        }
    }
}
