package com.example.template.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import com.example.template.core.designsystem.token.AppColors

// The brand. Replace these with the project's palette.
// ContrastTest checks every text/background pair. // feature:contrast-test:line
private val Brand: Color = Color(0xFF3355D1)
private val BrandLight: Color = Color(0xFF9DB1FF)

fun lightColors(): AppColors = AppColors(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE3FF),
    onPrimaryContainer = Color(0xFF0E1E5B),
    secondary = Color(0xFF5B5F72),
    onSecondary = Color.White,
    background = Color(0xFFF8F9FC),
    onBackground = Color(0xFF15171C),
    surface = Color.White,
    onSurface = Color(0xFF15171C),
    surfaceVariant = Color(0xFFE6E8F0),
    onSurfaceVariant = Color(0xFF454857),
    surfaceContainerLow = Color(0xFFF3F4F8),
    surfaceContainer = Color(0xFFEEF0F5),
    surfaceContainerHigh = Color(0xFFE8EAF0),
    textPrimary = Color(0xFF15171C),
    textSecondary = Color(0xFF555A6B),
    textDisabled = Color(0xFF9A9EAD),
    outline = Color(0xFF767B8C),
    outlineVariant = Color(0xFFD5D8E2),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    success = Color(0xFF1B7F3A),
    onSuccess = Color.White,
    warning = Color(0xFF8A5A00),
    onWarning = Color.White,
    skeleton = Color(0xFFE3E5EC),
    scrim = Color(0x99000000),
)

fun darkColors(): AppColors = AppColors(
    primary = BrandLight,
    onPrimary = Color(0xFF0E1E5B),
    primaryContainer = Color(0xFF243A9A),
    onPrimaryContainer = Color(0xFFDDE3FF),
    secondary = Color(0xFFC3C6D8),
    onSecondary = Color(0xFF2C3040),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE3E4EA),
    surface = Color(0xFF1A1C22),
    onSurface = Color(0xFFE3E4EA),
    surfaceVariant = Color(0xFF2E313B),
    onSurfaceVariant = Color(0xFFC4C6D2),
    surfaceContainerLow = Color(0xFF16181E),
    surfaceContainer = Color(0xFF1E2027),
    surfaceContainerHigh = Color(0xFF262932),
    textPrimary = Color(0xFFE3E4EA),
    textSecondary = Color(0xFFB4B7C5),
    textDisabled = Color(0xFF7A7E8E),
    outline = Color(0xFF8E92A3),
    outlineVariant = Color(0xFF3A3D48),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    success = Color(0xFF7DD99A),
    onSuccess = Color(0xFF00391A),
    warning = Color(0xFFFFC966),
    onWarning = Color(0xFF462D00),
    skeleton = Color(0xFF2A2D36),
    scrim = Color(0x99000000),
)
