package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeAppSettingsSnapshotTest {
    private val sample = NativeAppSettingsSnapshot("es", "contrast-dark", 3, 2, true, true)
    private fun text() = sample.encode().toString(Charsets.UTF_8)
    private fun rejects(raw: String) {
        assertTrue("Unexpectedly accepted a malformed snapshot", runCatching {
            NativeAppSettingsSnapshot.decode(raw.toByteArray(Charsets.UTF_8))
        }.isFailure)
    }

    @Test fun allSupportedPreferencesRoundTrip() {
        for (language in NativeAppSettingsSnapshot.languages)
            for (theme in NativeAppSettingsSnapshot.themes)
                for (size in 0..3) for (spacing in 0..2)
                    for (strong in listOf(false, true)) for (adjustable in listOf(false, true)) {
                        val value = NativeAppSettingsSnapshot(language, theme, size, spacing, strong, adjustable)
                        assertEquals(value, NativeAppSettingsSnapshot.decode(value.encode()))
                    }
    }
    @Test fun supportsCrLfAndSystemLanguage() {
        assertEquals(sample, NativeAppSettingsSnapshot.decode(text().replace("\n", "\r\n").toByteArray()))
        val system = sample.copy(language = "", theme = "system")
        assertEquals(system, NativeAppSettingsSnapshot.decode(system.encode()))
    }
    @Test fun rejectsUnknownKeysDuplicateKeysAndDifferentArchives() {
        rejects(text().replace("theme=contrast-dark", "password=secret"))
        rejects(text().replace("theme=contrast-dark", "language=en"))
        rejects(text() + "token=abc\n")
        rejects(text().replace("TifloAcosta.Android.Settings/1", "TifloAcosta.Android.Settings/2"))
        rejects(text().replace("lineSpacing=2\n", ""))
        rejects("PK\u0003\u0004")
    }
    @Test fun rejectsUnsupportedValuesRatherThanPartiallyRestoring() {
        rejects(text().replace("language=es", "language=zz"))
        rejects(text().replace("theme=contrast-dark", "theme=arbitrary"))
        rejects(text().replace("textSize=3", "textSize=4"))
        rejects(text().replace("lineSpacing=2", "lineSpacing=-1"))
        rejects(text().replace("lineSpacing=2", "lineSpacing=02"))
        rejects(text().replace("strongText=true", "strongText=TRUE"))
        rejects(text().replace("adjustableMenus=true", "adjustableMenus=1"))
    }
    @Test fun rejectsOversizeInvalidUtf8AndTrailingData() {
        rejects("x".repeat(NativeAppSettingsSnapshot.MAX_BYTES + 1))
        assertTrue(runCatching { NativeAppSettingsSnapshot.decode(byteArrayOf(0xc3.toByte(), 0x28)) }.isFailure)
        rejects(text() + "\n")
        rejects(text().replace("language=es", "language=es\u0000"))
    }
}
