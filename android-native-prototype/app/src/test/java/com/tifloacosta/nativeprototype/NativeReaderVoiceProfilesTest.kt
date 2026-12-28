package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeReaderVoiceProfilesTest {
    @Test fun profileKeysIsolateEnginesAndVoicesAndBackupsContainOnlyValidValues() {
        val a = NativeReaderVoiceProfiles.key("com.android.tts", "es-es-1")!!
        val b = NativeReaderVoiceProfiles.key("com.android.tts", "es-es-2")!!
        val c = NativeReaderVoiceProfiles.key("com.example.tts", "es-es-1")!!
        assertEquals(3, setOf(a,b,c).size)
        assertNull(NativeReaderVoiceProfiles.key("com.android.tts", ""))
        assertNull(NativeReaderVoiceProfiles.key("com.android.tts", "https://example.com/token"))
        val encoded = NativeReaderVoiceProfiles.encode(NativeReaderVoiceProfiles.NATURAL)
        assertTrue(NativeReaderVoiceProfiles.portable(a,encoded))
        assertFalse(NativeReaderVoiceProfiles.portable("voice.profile.bad",encoded))
        assertFalse(NativeReaderVoiceProfiles.portable(a,encoded.replace("1.0", "NaN")))
        assertNull(NativeReaderVoiceProfiles.read(mapOf(a to encoded), "com.android.tts","es-es-2"))
        assertEquals(NativeReaderVoiceProfiles.NATURAL, NativeReaderVoiceProfiles.read(mapOf(a to encoded), "com.android.tts","es-es-1"))
    }
    @Test fun roundTripAllIndependentSettingsAndExplicitBookSpeedTakesPrecedence() {
        val custom = NativeReaderVoiceProfiles.Profile(.85f,1.1f,.65f,3,listOf(100,250,350,500,700))
        assertEquals(custom,NativeReaderVoiceProfiles.decode(NativeReaderVoiceProfiles.encode(custom)))
        assertEquals(.85f,NativeReaderVoiceProfiles.rate(custom,null,1.25f),0f)
        assertEquals(1.5f,NativeReaderVoiceProfiles.rate(custom,1.5f,1.25f),0f)
        assertEquals(1.25f,NativeReaderVoiceProfiles.rate(null,null,1.25f),0f)
        assertEquals(100L,NativeReaderVoiceProfiles.pause(custom,','))
        assertEquals(250L,NativeReaderVoiceProfiles.pause(custom,';'))
        assertEquals(350L,NativeReaderVoiceProfiles.pause(custom,':'))
        assertEquals(500L,NativeReaderVoiceProfiles.pause(custom,'!'))
        assertEquals(700L,NativeReaderVoiceProfiles.pause(custom,'\n'))
        assertEquals(0L,NativeReaderVoiceProfiles.pause(NativeReaderVoiceProfiles.NATURAL,'.'))
    }
    @Test fun paragraphPauseIsRecognizedAtActualLineBoundariesAndNotAtOrdinarySpaces() {
        assertEquals('\n',NativeReaderVoiceProfiles.boundarySign("Hola.\nSiguiente",5))
        assertEquals('.',NativeReaderVoiceProfiles.boundarySign("Hola. Siguiente",5))
        assertEquals('\n',NativeReaderVoiceProfiles.boundarySign("Hola\nSiguiente",5))
        assertEquals('a',NativeReaderVoiceProfiles.boundarySign("Hola mundo",4))
        assertEquals(4,NativeReaderVoiceProfiles.profileBoundary("abc\ndef",0,7))
        assertEquals(7,NativeReaderVoiceProfiles.profileBoundary("abc.def",0,7))
    }
    @Test fun previewRetainsWordsAndIncludesIndependentPunctuationPauses() {
        val text = "Hola, mundo; sí: vale.\nOtra frase."
        val custom = NativeReaderVoiceProfiles.Profile(1f,1f,1f,3,listOf(100,200,300,400,500))
        val segs = NativeReaderVoiceProfiles.segments(text,custom)
        assertEquals(listOf(100L,200L,300L,500L,0L),segs.map { it.pause })
        assertEquals("Hola, mundo; sí: vale. Otra frase.",segs.joinToString(" "){it.text})
    }
}
