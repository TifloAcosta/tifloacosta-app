package com.tifloacosta.nativeprototype

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeVisualPreferencesTest {
    @Test fun fontSizeIsNeverSmallerThanSystemAndLegacyLargeIsUnchanged() {
        assertEquals(1f, nativeVisualFontScale(1f, 0), 0.0001f)
        assertEquals(1.25f, nativeVisualFontScale(1f, 1), 0.0001f)
        assertEquals(1.5f, nativeVisualFontScale(1f, 2), 0.0001f)
        assertEquals(1.75f, nativeVisualFontScale(1f, 3), 0.0001f)
        for (system in listOf(0.85f, 1f, 1.3f, 2f, 3.5f, 4f))
            for (size in -1..4)
                assertTrue(nativeVisualFontScale(system, size) >= system)
        assertEquals(3.5f, nativeVisualFontScale(3f, 3), 0.0001f)
    }

    @Test fun defaultTypographyDoesNotChangeTheExistingTheme() {
        val base = Typography()
        assertEquals(base, nativeVisualTypography(NativeVisualPreferences(), base))
    }

    @Test fun spacingAndWeightApplyWithoutReducingExistingBoldText() {
        val base = Typography(
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
        )
        val comfortable = nativeVisualTypography(NativeVisualPreferences(lineSpacing = 1, strongText = true), base)
        assertEquals(23f, comfortable.bodyLarge.lineHeight.value, 0.0001f)
        assertEquals(base.bodyLarge.fontSize, comfortable.bodyLarge.fontSize)
        assertEquals(FontWeight.SemiBold, comfortable.bodyLarge.fontWeight)
        assertEquals(FontWeight.Bold, comfortable.bodyMedium.fontWeight)
        val wide = nativeVisualTypography(NativeVisualPreferences(lineSpacing = 2), base)
        assertEquals(26f, wide.bodyLarge.lineHeight.value, 0.0001f)
        assertEquals(FontWeight.Normal, wide.bodyLarge.fontWeight)
    }

    @Test fun unspecifiedLineHeightRemainsUnspecified() {
        val base = Typography(bodyLarge = TextStyle(lineHeight = TextUnit.Unspecified))
        assertEquals(TextUnit.Unspecified,
            nativeVisualTypography(NativeVisualPreferences(lineSpacing = 2), base).bodyLarge.lineHeight)
    }

    @Test fun visibleVisualLabelsArePresentInAllSixLanguages() {
        for (language in listOf("es","en","fr","de","it","pt"))
            for (key in 0..13) assertTrue(nativeVisualText(language, key).isNotBlank())
    }
}
