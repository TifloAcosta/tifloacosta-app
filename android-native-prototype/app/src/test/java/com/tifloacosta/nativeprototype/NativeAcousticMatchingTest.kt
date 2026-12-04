package com.tifloacosta.nativeprototype

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeAcousticMatchingTest {
    @Test fun weakAndIncompleteMatchesAreRejected() {
        assertEquals(NativeMusicRecognitionResult.NoMatch, NativeAcousticMatching.choose(listOf(
            NativeAcousticCandidate(0.89, "Song", "Artist"),
            NativeAcousticCandidate(0.99, "Song", ""),
            NativeAcousticCandidate(Double.NaN, "Song", "Artist"))))
    }

    @Test fun equivalentCreditsCollapseToOneMatch() {
        assertEquals(NativeMusicRecognitionResult.Match("Café", "Artist"),
            NativeAcousticMatching.choose(listOf(
                NativeAcousticCandidate(0.90, "Café", "Artist"),
                NativeAcousticCandidate(0.99, "CAFE\u0301", " artist "))))
    }

    @Test fun conflictingStrongMatchesAreNeverChosenAutomatically() {
        assertEquals(NativeMusicRecognitionResult.Ambiguous, NativeAcousticMatching.choose(listOf(
            NativeAcousticCandidate(0.99, "Song", "First artist"),
            NativeAcousticCandidate(0.91, "Song", "Second artist"))))
    }

    @Test fun emptyResponseIsNotAnIdentification() {
        assertEquals(NativeMusicRecognitionResult.NoMatch, NativeAcousticMatching.choose(emptyList()))
    }
}
