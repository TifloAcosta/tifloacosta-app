package com.tifloacosta.nativeprototype

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Match TifloVisual.swift and the official TifloAcosta brand, not Material's
// default violet palette. The outline is a functional control outline; the
// softer border is only for decorative dividers.
private data class BrandPalette(
    val canvas: Color,
    val surface: Color,
    val raised: Color,
    val selector: Color,
    val text: Color,
    val secondaryText: Color,
    val action: Color,
    val onAction: Color,
    val outline: Color,
    val border: Color
)

// The iOS home/guide markers use the fixed brand ink in every appearance.
// It is decorative only: functional text/actions continue using the adaptive
// action tint and contrast palette below.
internal val nativeBrandDecoration = Color(0xFFA61B1B)
private val brandDeep = Color(0xFF7F1414)
private val regularLight = BrandPalette(
    canvas = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFFFFF4F4),
    selector = Color(0xFFFFF0F0),
    text = Color(0xFF111111),
    secondaryText = Color(0xFF4A3A3A),
    action = Color(0xFFA61B1B),
    onAction = Color(0xFFFFFFFF),
    outline = Color(0xFFB14545),
    border = Color(0xFFD9B8B8)
)
private val regularDark = BrandPalette(
    canvas = Color(0xFF0B0B0B),
    surface = Color(0xFF151010),
    raised = Color(0xFF201414),
    selector = Color(0xFF302020),
    text = Color(0xFFFFFFFF),
    secondaryText = Color(0xFFD7CACA),
    action = Color(0xFFFF9D9D),
    onAction = Color(0xFF201414),
    outline = Color(0xFFF7B0B0),
    border = Color(0xFF806969)
)
private val contrastLight = BrandPalette(
    canvas = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFFFFFFFF),
    selector = Color(0xFFFFFFFF),
    text = Color(0xFF000000),
    secondaryText = Color(0xFF202020),
    action = Color(0xFF8B1717),
    onAction = Color(0xFFFFFFFF),
    outline = Color(0xFF000000),
    border = Color(0xFF000000)
)
private val contrastDark = BrandPalette(
    canvas = Color(0xFF000000),
    surface = Color(0xFF000000),
    raised = Color(0xFF000000),
    selector = Color(0xFF000000),
    text = Color(0xFFFFFFFF),
    secondaryText = Color(0xFFF0F0F0),
    action = Color(0xFFFFFFFF),
    onAction = Color(0xFF000000),
    outline = Color(0xFFFFFFFF),
    border = Color(0xFFFFFFFF)
)

/** Retain existing preference values and add explicit high-contrast profiles. */
internal fun nativeBrandIsDark(preference: String, systemDark: Boolean): Boolean = when (preference) {
    "dark", "contrast-dark" -> true
    "light", "contrast-light" -> false
    else -> systemDark
}

internal fun nativeBrandColorScheme(preference: String, systemDark: Boolean): ColorScheme {
    val dark = nativeBrandIsDark(preference, systemDark)
    val highContrast = preference == "contrast-dark" || preference == "contrast-light"
    val p = when {
        highContrast && dark -> contrastDark
        highContrast -> contrastLight
        dark -> regularDark
        else -> regularLight
    }
    val inverse = if (dark) regularLight else regularDark
    val error = if (dark) Color(0xFFFFB4AB) else Color(0xFFBA1A1A)
    val onError = if (dark) Color(0xFF410002) else Color.White
    val errorContainer = if (dark) Color(0xFF93000A) else Color(0xFFFFDAD6)
    val onErrorContainer = if (dark) Color(0xFFFFDAD6) else Color(0xFF410002)
    // Selected controls need a visible state even when high contrast uses a
    // single canvas color. Never use a dark red functional fill on black.
    val selectedContainer = p.action
    val onSelectedContainer = p.onAction

    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.action, onPrimary = p.onAction,
        primaryContainer = if (dark) p.action else brandDeep,
        onPrimaryContainer = if (dark) p.onAction else Color.White,
        secondary = p.action, onSecondary = p.onAction,
        secondaryContainer = selectedContainer, onSecondaryContainer = onSelectedContainer,
        tertiary = p.action, onTertiary = p.onAction,
        tertiaryContainer = selectedContainer, onTertiaryContainer = onSelectedContainer,
        background = p.canvas, onBackground = p.text,
        surface = p.surface, onSurface = p.text,
        surfaceVariant = p.selector, onSurfaceVariant = p.secondaryText,
        surfaceTint = Color.Transparent,
        surfaceBright = p.surface, surfaceDim = p.canvas,
        surfaceContainerLowest = p.canvas, surfaceContainerLow = p.surface,
        surfaceContainer = p.raised, surfaceContainerHigh = p.raised,
        surfaceContainerHighest = p.selector,
        inverseSurface = inverse.surface, inverseOnSurface = inverse.text,
        inversePrimary = inverse.action,
        outline = p.outline, outlineVariant = p.border,
        error = error, onError = onError,
        errorContainer = errorContainer, onErrorContainer = onErrorContainer,
        scrim = Color.Black
    )
}
