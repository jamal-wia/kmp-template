package com.example.template.core.designsystem.theme

import androidx.compose.runtime.Immutable
import com.example.template.core.designsystem.token.AppColors
import com.example.template.core.designsystem.token.AppShapes
import com.example.template.core.designsystem.token.AppSizes
import com.example.template.core.designsystem.token.AppSpacing
import com.example.template.core.designsystem.token.AppTypography
import com.example.template.core.designsystem.token.defaultShapes
import com.example.template.core.designsystem.token.defaultSizes
import com.example.template.core.designsystem.token.defaultSpacing
import com.example.template.core.designsystem.token.defaultTypography

/**
 * Everything [AppTheme] provides, resolved for one mode. [isDarkTheme] is set by the factory rather than
 * derived from the colors: the producer knows its polarity.
 */
@Immutable
data class AppThemeConfig(
    val isDarkTheme: Boolean,
    val colors: AppColors,
    val typography: AppTypography,
    val shapes: AppShapes,
    val spacing: AppSpacing,
    val sizes: AppSizes,
)

fun lightThemeConfig(): AppThemeConfig = AppThemeConfig(
    isDarkTheme = false,
    colors = lightColors(),
    typography = defaultTypography(),
    shapes = defaultShapes(),
    spacing = defaultSpacing(),
    sizes = defaultSizes(),
)

fun darkThemeConfig(): AppThemeConfig = lightThemeConfig().copy(isDarkTheme = true, colors = darkColors())
