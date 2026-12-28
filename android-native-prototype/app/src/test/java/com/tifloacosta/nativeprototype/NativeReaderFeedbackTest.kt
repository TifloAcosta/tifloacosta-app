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

    @Test fun feedbackPreferencesAcceptOnlyBooleanValues() {
        for (key in listOf("feedback.sounds", "feedback.spoken", "feedback.haptics")) {
            assertTrue(NativeReaderBackup.portablePreference(key, true, emptySet()))
            assertTrue(NativeReaderBackup.portablePreference(key, false, emptySet()))
            assertFalse(NativeReaderBackup.portablePreference(key, "true", emptySet()))
            assertFalse(NativeReaderBackup.portablePreference(key, 1, emptySet()))
        }
    }
}
