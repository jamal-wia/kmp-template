package com.example.template.core.designsystem.token

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The semantic palette. Named by role, never by hue: a screen asks for `textSecondary`, and a rebrand
 * changes `lightColors()` / `darkColors()` only.
 *
 * The Material roles are mirrored into `MaterialTheme.colorScheme` by `AppTheme`, so stock Material 3
 * components follow the palette too; the rest ([success], [warning], [skeleton]...) have no Material
 * slot and are read from here.
 */
@Immutable
data class AppColors(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,

    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,

    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,

    /** Borders that must stay visible (inputs, outlined buttons): 3:1 against the surface, WCAG 1.4.11. */
    val outline: Color,
    /** Decorative separators that may be fainter than [outline]. */
    val outlineVariant: Color,

    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val success: Color,
    val onSuccess: Color,
    val warning: Color,
    val onWarning: Color,

    /** The base of a loading placeholder. */
    val skeleton: Color,
    val scrim: Color,
)

val LocalAppColors: ProvidableCompositionLocal<AppColors> = staticCompositionLocalOf {
    error("AppColors not provided. Wrap your UI in AppTheme {}")
}
