package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeGeminiConversionCheckpointTest {
    @Test fun fingerprintHasUnambiguousFieldBoundaries(){
        assertNotEquals(NativeGeminiConversionCheckpoint.hash("ab","c"),
            NativeGeminiConversionCheckpoint.hash("a","bc"))
        assertEquals(NativeGeminiConversionCheckpoint.hash("á","voz","0"),
            NativeGeminiConversionCheckpoint.hash("á","voz","0"))
        assertNotEquals(NativeGeminiConversionCheckpoint.hash("á","voz","0"),
            NativeGeminiConversionCheckpoint.hash("a","voz","0"))
        assertNotEquals(NativeGeminiConversionCheckpoint.hash("á","voz","0"),
            NativeGeminiConversionCheckpoint.hash("á","voz","3"))
    }
    @Test fun wavDigestDetectsChangedAudio(){
        val wav=NativeGeminiAudioExport.wav(byteArrayOf(1,2,3,4))
        val digest=NativeGeminiConversionCheckpoint.digest(wav)
        assertEquals(32,digest.size)
        assertArrayEquals(digest,NativeGeminiConversionCheckpoint.digest(wav.copyOf()))
        wav[wav.lastIndex]=5
        assertFalse(java.security.MessageDigest.isEqual(digest,NativeGeminiConversionCheckpoint.digest(wav)))
    }
}
