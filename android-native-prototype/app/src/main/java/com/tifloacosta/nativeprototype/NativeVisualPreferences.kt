package com.tifloacosta.nativeprototype

import android.content.SharedPreferences
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit

/** App-wide visual preferences; keep the old enlarged-text preference on upgrade. */
internal data class NativeVisualPreferences(
    val textSize: Int = 0,
    val lineSpacing: Int = 0,
    val strongText: Boolean = false
) {
    companion object {
        const val TEXT_SIZE = "visual-text-size"
        const val LINE_SPACING = "visual-line-spacing"
        const val STRONG_TEXT = "visual-strong-text"
        val keys = setOf(TEXT_SIZE, LINE_SPACING, STRONG_TEXT, "enlarged")
        fun read(prefs: SharedPreferences): NativeVisualPreferences {
            val legacy = if (prefs.getBoolean("enlarged", false)) 1 else 0
            return NativeVisualPreferences(
                runCatching { prefs.getInt(TEXT_SIZE, legacy) }.getOrDefault(legacy).coerceIn(0, 3),
                runCatching { prefs.getInt(LINE_SPACING, 0) }.getOrDefault(0).coerceIn(0, 2),
                runCatching { prefs.getBoolean(STRONG_TEXT, false) }.getOrDefault(false)
            )
        }
    }

    fun save(prefs: SharedPreferences) {
        prefs.edit()
            .putInt(TEXT_SIZE, textSize.coerceIn(0, 3))
            .putInt(LINE_SPACING, lineSpacing.coerceIn(0, 2))
            .putBoolean(STRONG_TEXT, strongText)
            // Preserve a sensible value if the user later opens an older build.
            .putBoolean("enlarged", textSize > 0)
            .apply()
    }
}

/** Enlarge the system text size but never make it smaller, even at large system scales. */
internal fun nativeVisualFontScale(systemScale: Float, textSize: Int): Float {
    val multiplier = listOf(1f, 1.25f, 1.5f, 1.75f)[textSize.coerceIn(0, 3)]
    return maxOf(systemScale, (systemScale * multiplier).coerceAtMost(3.5f))
}

/** Apply line-spacing and weight to all standard Material typography roles.
 * Keep custom semantic font weights that are already stronger than semibold. */
internal fun nativeVisualTypography(visual: NativeVisualPreferences, base: Typography = Typography()): Typography {
    val multiplier = listOf(1f, 1.15f, 1.3f)[visual.lineSpacing.coerceIn(0, 2)]
    fun adjust(style: TextStyle): TextStyle {
        val height = if (style.lineHeight == TextUnit.Unspecified || multiplier == 1f)
            style.lineHeight else style.lineHeight * multiplier
        val weight = if (visual.strongText && (style.fontWeight?.weight ?: 400) < 600)
            FontWeight.SemiBold else style.fontWeight
        return style.copy(lineHeight = height, fontWeight = weight)
    }
    return base.copy(
        displayLarge = adjust(base.displayLarge), displayMedium = adjust(base.displayMedium), displaySmall = adjust(base.displaySmall),
        headlineLarge = adjust(base.headlineLarge), headlineMedium = adjust(base.headlineMedium), headlineSmall = adjust(base.headlineSmall),
        titleLarge = adjust(base.titleLarge), titleMedium = adjust(base.titleMedium), titleSmall = adjust(base.titleSmall),
        bodyLarge = adjust(base.bodyLarge), bodyMedium = adjust(base.bodyMedium), bodySmall = adjust(base.bodySmall),
        labelLarge = adjust(base.labelLarge), labelMedium = adjust(base.labelMedium), labelSmall = adjust(base.labelSmall)
    )
}

internal fun nativeVisualText(language: String, key: Int): String {
    val index = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Ajustes visuales","Visual settings","Réglages visuels","Visuelle Einstellungen","Impostazioni visive","Definições visuais"),
        listOf("Tamaño del texto","Text size","Taille du texte","Textgröße","Dimensione testo","Tamanho do texto"),
        listOf("Predeterminado","Default","Par défaut","Standard","Predefinito","Predefinido"),
        listOf("Grande","Large","Grand","Groß","Grande","Grande"),
        listOf("Muy grande","Very large","Très grand","Sehr groß","Molto grande","Muito grande"),
        listOf("Máximo","Maximum","Maximum","Maximum","Massimo","Máximo"),
        listOf("Separación entre líneas","Line spacing","Interligne","Zeilenabstand","Interlinea","Espaçamento entre linhas"),
        listOf("Normal","Normal","Normal","Normal","Normale","Normal"),
        listOf("Cómoda","Comfortable","Confortable","Komfortabel","Comoda","Confortável"),
        listOf("Amplia","Wide","Large","Weit","Ampia","Amplo"),
        listOf("Usar texto reforzado","Use stronger text","Utiliser du texte renforcé","Kräftigeren Text verwenden","Usa testo più marcato","Usar texto reforçado"),
        listOf("Restablecer ajustes visuales","Reset visual settings","Réinitialiser les réglages visuels","Visuelle Einstellungen zurücksetzen","Ripristina impostazioni visive","Repor definições visuais"),
        listOf("El tamaño nunca será inferior al configurado en Accesibilidad de Android.","Text size will never be smaller than your Android accessibility setting.","La taille du texte ne sera jamais inférieure au réglage d’accessibilité d’Android.","Die Textgröße ist nie kleiner als die Bedienungshilfeneinstellung von Android.","La dimensione del testo non sarà mai inferiore a quella impostata in Accessibilità di Android.","O tamanho do texto nunca será inferior ao definido na Acessibilidade do Android."),
        listOf("Ajustes visuales restablecidos.","Visual settings reset.","Réglages visuels réinitialisés.","Visuelle Einstellungen zurückgesetzt.","Impostazioni visive ripristinate.","Definições visuais repostas.")
    )[key][index]
}
