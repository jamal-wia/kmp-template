package com.example.template.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.template.core.designsystem.theme.darkColors
import com.example.template.core.designsystem.theme.lightColors
import com.example.template.core.designsystem.token.AppColors
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * WCAG 2.1 contrast of every text/background pair the palette promises, in both themes: 4.5:1 for
 * text (1.4.3), 3:1 for borders and other non-text UI (1.4.11). A rebrand that breaks one fails here
 * instead of in an accessibility audit.
 */
class ContrastTest {

    private fun ratio(foreground: Color, background: Color): Double {
        val lighter: Double = max(foreground.luminance(), background.luminance()).toDouble()
        val darker: Double = min(foreground.luminance(), background.luminance()).toDouble()
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun textPairs(colors: AppColors): Map<String, Pair<Color, Color>> = mapOf(
        "onPrimary/primary" to (colors.onPrimary to colors.primary),
        "onPrimaryContainer/primaryContainer" to (colors.onPrimaryContainer to colors.primaryContainer),
        "onBackground/background" to (colors.onBackground to colors.background),
        "onSurface/surface" to (colors.onSurface to colors.surface),
        "onSurfaceVariant/surfaceVariant" to (colors.onSurfaceVariant to colors.surfaceVariant),
        "textPrimary/background" to (colors.textPrimary to colors.background),
        "textSecondary/background" to (colors.textSecondary to colors.background),
        "textSecondary/surface" to (colors.textSecondary to colors.surface),
        "onError/error" to (colors.onError to colors.error),
        "onErrorContainer/errorContainer" to (colors.onErrorContainer to colors.errorContainer),
        "onSuccess/success" to (colors.onSuccess to colors.success),
        "onWarning/warning" to (colors.onWarning to colors.warning),
        "error/surface" to (colors.error to colors.surface),
    )

    private fun assertPalette(name: String, colors: AppColors) {
        textPairs(colors).forEach { (pair: String, value: Pair<Color, Color>) ->
            val contrast: Double = ratio(value.first, value.second)
            assertTrue(contrast >= TEXT_MIN, "$name $pair is $contrast:1, text needs $TEXT_MIN:1")
        }
        val outline: Double = ratio(colors.outline, colors.surface)
        assertTrue(outline >= NON_TEXT_MIN, "$name outline/surface is $outline:1, borders need $NON_TEXT_MIN:1")
    }

    @Test
    fun `the light palette meets WCAG AA`() {
        assertPalette("light", lightColors())
    }

    @Test
    fun `the dark palette meets WCAG AA`() {
        assertPalette("dark", darkColors())
    }

    private companion object {
        const val TEXT_MIN: Double = 4.5
        const val NON_TEXT_MIN: Double = 3.0
    }
}
