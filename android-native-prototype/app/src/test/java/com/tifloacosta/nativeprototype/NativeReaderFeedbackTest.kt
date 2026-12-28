package com.tifloacosta.nativeprototype

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class NativeReaderFeedbackTest {
    @Test fun noDocumentsDoesNotProduceAConfirmation() {
        assertNull(NativeReaderFeedback.importOutcome(0, 0))
    }

    @Test fun allSuccessfulImportsProduceSuccess() {
        assertEquals(NativeReaderFeedback.Outcome.IMPORTED, NativeReaderFeedback.importOutcome(1, 1))
        assertEquals(NativeReaderFeedback.Outcome.IMPORTED, NativeReaderFeedback.importOutcome(4, 4))
    }

    @Test fun partialOrTotalFailureCannotProduceSuccess() {
        assertEquals(NativeReaderFeedback.Outcome.ERROR, NativeReaderFeedback.importOutcome(4, 3))
        assertEquals(NativeReaderFeedback.Outcome.ERROR, NativeReaderFeedback.importOutcome(4, 0))
    }

    @Test fun bookmarkAppendPreservesOrderAndRejectsDuplicate() {
        val existing = listOf(10, 4)
        val saved = NativeReaderFeedback.appendBookmark(existing, 25)
        assertEquals(NativeReaderFeedback.Outcome.SAVED, saved.outcome)
        assertEquals(listOf(10, 4, 25), saved.marks)
        assertEquals(listOf(10, 4), existing)
        val duplicate = NativeReaderFeedback.appendBookmark(saved.marks, 4)
        assertEquals(NativeReaderFeedback.Outcome.DUPLICATE, duplicate.outcome)
        assertEquals(saved.marks, duplicate.marks)
    }

    @Test fun audioBookmarksDistinguishSectionAndPosition() {
        val a = ReaderAudioMark(0, 1000)
        val b = ReaderAudioMark(1, 1000)
        val c = ReaderAudioMark(0, 1001)
        val saved = NativeReaderFeedback.appendBookmark(listOf(a, b), c)
        assertEquals(NativeReaderFeedback.Outcome.SAVED, saved.outcome)
        assertEquals(listOf(a, b, c), saved.marks)
        assertEquals(NativeReaderFeedback.Outcome.DUPLICATE,
            NativeReaderFeedback.appendBookmark(saved.marks, b).outcome)
    }

    @Test fun bookmarkOutcomesHaveDistinctMessagesInEverySupportedLanguage() {
        for (language in listOf("es", "en", "pt", "fr", "it", "de")) {
            val messages = listOf(NativeReaderFeedback.Outcome.SAVED,
                NativeReaderFeedback.Outcome.DUPLICATE, NativeReaderFeedback.Outcome.ERROR)
                .map { NativeReaderFeedback.bookmarkText(language, it) }
            assertTrue(messages.all { it.isNotBlank() })
            assertEquals(3, messages.distinct().size)
        }
    }

    @Test fun feedbackPreferencesAcceptOnlyBooleanValues() {
        for (key in listOf("feedback.sounds", "feedback.spoken", "feedback.haptics")) {
            assertTrue(NativeReaderBackup.portablePreference(key, true, emptySet()))
            assertTrue(NativeReaderBackup.portablePreference(key, false, emptySet()))
            assertFalse(NativeReaderBackup.portablePreference(key, "true", emptySet()))
            assertFalse(NativeReaderBackup.portablePreference(key, 1, emptySet()))
        }
    }
}
