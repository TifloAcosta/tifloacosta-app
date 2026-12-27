package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeReaderBackupPreferenceTest {
    private val id = "550e8400-e29b-41d4-a716-446655440000"
    private val ids = setOf(id)
    @Test fun preservesKnownNavigationModesAndRejectsOtherValues() {
        for (mode in 0..9) {
            assertTrue(NativeReaderBackup.portablePreference("unit.$id", mode, ids))
            assertTrue(NativeReaderBackup.portablePreference("unit", mode, ids))
            assertTrue(NativeReaderBackup.portablePreference(NativeReaderPresentation.BRAILLE_UNIT, mode, ids))
        }
        assertFalse(NativeReaderBackup.portablePreference("unit.$id", -1, ids))
        assertFalse(NativeReaderBackup.portablePreference("unit.$id", 10, ids))
        assertFalse(NativeReaderBackup.portablePreference("unit.$id", 7, emptySet()))
        assertFalse(NativeReaderBackup.portablePreference("unit", 10, ids))
    }
    @Test fun portableLayoutOnlyAllowsKnownUniqueControlIdentifiers() {
        assertTrue(NativeReaderBackup.portablePreference("layout.order",nativeReaderLayoutDefaults.reversed().joinToString(","),ids))
        assertTrue(NativeReaderBackup.portablePreference("layout.hidden","visual,sleep",ids))
        assertTrue(NativeReaderBackup.portablePreference("layout.order","",ids))
        assertFalse(NativeReaderBackup.portablePreference("layout.hidden","visual,visual",ids))
        assertFalse(NativeReaderBackup.portablePreference("layout.order","unknown,navigation",ids))
        assertFalse(NativeReaderBackup.portablePreference("layout.order",true,ids))
        assertFalse(NativeReaderBackup.portablePreference("layout.other","visual",ids))
    }
    @Test fun phononVoiceRestoreRequiresExactLocalVoiceAndRuntime() {
        assertTrue(NativeReaderBackup.canRestorePhononVoice("", emptyList(), false))
        assertTrue(NativeReaderBackup.canRestorePhononVoice("voice-a", listOf("voice-a"), true))
        assertFalse(NativeReaderBackup.canRestorePhononVoice("voice-a", listOf("voice-a"), false))
        assertFalse(NativeReaderBackup.canRestorePhononVoice("voice-a", listOf("voice-b"), true))
        assertFalse(NativeReaderBackup.canRestorePhononVoice("voice-a", emptyList(), true))
        assertFalse(NativeReaderBackup.portablePreference("native-reader-neural-selection-v1-global","v1|existing",ids))
        assertFalse(NativeReaderBackup.portablePreference("native-reader-neural-selection-v1-$id","v1|existing",ids))
    }
    @Test fun permitsKnownTypedPreferencesOnly() {
        assertTrue(NativeReaderBackup.portablePreference("rate",1f,ids))
        assertTrue(NativeReaderBackup.portablePreference("pause.bookmark",true,ids))
        assertTrue(NativeReaderBackup.portablePreference("audio.navigation.$id",3,ids))
        assertTrue(NativeReaderBackup.portablePreference("translate.source.$id","es",ids))
        assertFalse(NativeReaderBackup.portablePreference("rate",Float.NaN,ids))
        assertFalse(NativeReaderBackup.portablePreference("rate","1",ids))
        assertFalse(NativeReaderBackup.portablePreference("font.$id",99,ids))
        assertFalse(NativeReaderBackup.portablePreference("voice.$id","ok",emptySet()))
        assertFalse(NativeReaderBackup.portablePreference("engine.$id",8,ids))
        assertFalse(NativeReaderBackup.portablePreference("gemini.validated.model","model",ids))
        assertFalse(NativeReaderBackup.portablePreference("api.key","not-a-real-key",ids))
        assertFalse(NativeReaderBackup.portablePreference("token.$id","private",ids))
    }
}
