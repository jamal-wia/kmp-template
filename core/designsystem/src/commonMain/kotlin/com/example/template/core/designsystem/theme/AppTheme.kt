package com.example.template.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Density // feature:font-scale:line
import androidx.compose.ui.platform.LocalDensity // feature:font-scale:line
import com.example.template.core.designsystem.token.AppColors
import com.example.template.core.designsystem.token.AppShapes
import com.example.template.core.designsystem.token.AppSizes
import com.example.template.core.designsystem.token.AppSpacing
import com.example.template.core.designsystem.token.AppTypography
import com.example.template.core.designsystem.token.LocalAppColors
import com.example.template.core.designsystem.token.LocalAppShapes
import com.example.template.core.designsystem.token.LocalAppSizes
import com.example.template.core.designsystem.token.LocalAppSpacing
import com.example.template.core.designsystem.token.LocalAppTypography

/**
 * The app's theme: the design tokens ([AppTheme.colors], `typography`, `shapes`, `spacing`, `sizes`)
 * AND the same values bridged into [MaterialTheme], so a stock Material 3 component — a `Switch`, a
 * `ModalBottomSheet`, a `DatePicker` — follows the palette without being wrapped.
 *
 * [darkTheme] is decided by the caller (the app root resolves the user's ThemeMode against the
 * system's).
 * [fontScale] multiplies the system font scale — an in-app text size setting, 1 = off. // feature:font-scale:line
 *
 * `LocalContentColor` defaults to `onBackground`: a bare `Text` outside any `Surface` would otherwise
 * be black on a dark background.
 */
@Composable
fun AppTheme(
    darkTheme: Boolean,
    fontScale: Float = 1f, // feature:font-scale:line
    content: @Composable () -> Unit,
) {
    val config: AppThemeConfig = remember(darkTheme) { if (darkTheme) darkThemeConfig() else lightThemeConfig() }
    // feature:font-scale:begin
    val density: Density = LocalDensity.current
    val scaledDensity: Density = remember(density, fontScale) {
        Density(density = density.density, fontScale = density.fontScale * fontScale)
    }
    // feature:font-scale:end
    CompositionLocalProvider(
        LocalIsDarkTheme provides config.isDarkTheme,
        LocalAppColors provides config.colors,
        LocalAppTypography provides config.typography,
        LocalAppShapes provides config.shapes,
        LocalAppSpacing provides config.spacing,
        LocalAppSizes provides config.sizes,
        LocalDensity provides scaledDensity, // feature:font-scale:line
    ) {
        MaterialTheme(
            colorScheme = config.colors.toColorScheme(config.isDarkTheme),
            typography = config.typography.toMaterial(),
            shapes = config.shapes.toMaterial(),
        ) {
            CompositionLocalProvider(LocalContentColor provides config.colors.onBackground, content = content)
        }
    }
}

/** Read access to the tokens: `AppTheme.colors.textSecondary`, `AppTheme.spacing.md`. */
object AppTheme {

    val isDarkTheme: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalIsDarkTheme.current

    val colors: AppColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAppColors.current

    val typography: AppTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalAppTypography.current

    val shapes: AppShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalAppShapes.current

    val spacing: AppSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalAppSpacing.current

    val sizes: AppSizes
        @Composable
        @ReadOnlyComposable
        get() = LocalAppSizes.current
}

val LocalIsDarkTheme: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

/**
 * Every `surfaceContainer*` role is set explicitly: left to Material's defaults they are its own
 * lavender-tinted greys, which leak into sheets, menus and cards.
 */
internal fun AppColors.toColorScheme(isDark: Boolean): ColorScheme {
    val base: ColorScheme = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHigh,
        surfaceBright = surface,
        surfaceDim = surfaceContainer,
        outline = outline,
        outlineVariant = outlineVariant,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        scrim = scrim,
    )
}

internal fun AppTypography.toMaterial(): Typography = Typography(
    displayLarge = displayLarge,
    displayMedium = displayMedium,
    displaySmall = displaySmall,
    headlineLarge = headlineLarge,
    headlineMedium = headlineMedium,
    headlineSmall = headlineSmall,
    titleLarge = titleLarge,
    titleMedium = titleMedium,
    titleSmall = titleSmall,
    bodyLarge = bodyLarge,
    bodyMedium = bodyMedium,
    bodySmall = bodySmall,
    labelLarge = labelLarge,
    labelMedium = labelMedium,
    labelSmall = labelSmall,
)

internal fun AppShapes.toMaterial(): Shapes = Shapes(
    extraSmall = extraSmall,
    small = small,
    medium = medium,
    large = large,
    extraLarge = extraLarge,
)
