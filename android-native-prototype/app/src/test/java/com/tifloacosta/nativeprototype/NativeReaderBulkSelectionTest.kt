package com.tifloacosta.nativeprototype

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class NativeReaderBulkSelectionTest {
    private val a = ReaderBook("a", "A", 500, offset = 123, marks = listOf(10, 123), folder = "Old")
    private val b = ReaderBook("b", "B", 800, offset = 340, favorite = true, folder = "Other")
    private val c = ReaderBook("c", "C", 100, offset = 75)
    @Test fun onlyDisplayedSelectedBooksAreTargetsInDisplayOrder() {
        assertEquals(listOf(b, a), NativeReaderBulkSelection.visible(listOf(b, a, b), setOf("a", "b", "c")))
        assertTrue(NativeReaderBulkSelection.visible(listOf(c), setOf("a")).isEmpty())
    }

    @Test fun favoriteAndFolderChangesPreserveAllOtherMetadata() {
        val latest = listOf(a.copy(offset = 299), b, c)
        val changed = NativeReaderBulkSelection.transform(latest, setOf("a", "c")) {
            it.copy(favorite = true, folder = "New")
        }
        assertEquals(latest[0].copy(favorite = true, folder = "New"), changed[0])
        assertEquals(b, changed[1])
        assertEquals(c.copy(favorite = true, folder = "New"), changed[2])
        assertEquals(299, changed[0].offset)
        assertEquals(a.marks, changed[0].marks)
    }

    @Test fun staleTargetsRejectEntireOperationBeforeRunningTransform() {
        var changed = false
        try {
            NativeReaderBulkSelection.transform(listOf(a, b), setOf("a", "missing")) {
                changed = true
                it.copy(favorite = true)
            }
            fail("Missing selection must fail")
        } catch (_: IOException) {}
        assertFalse(changed)
    }

    @Test fun transformationCannotChangeIdentity() {
        try {
            NativeReaderBulkSelection.transform(listOf(a), setOf("a")) { it.copy(id = "b") }
            fail("Identity changes must be rejected")
        } catch (_: IllegalArgumentException) {}
    }
}
