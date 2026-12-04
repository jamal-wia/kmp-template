package com.example.template.core.designsystem.token

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.unit.dp

@Immutable
data class AppShapes(
    val none: CornerBasedShape,
    val extraSmall: CornerBasedShape,
    val small: CornerBasedShape,
    val medium: CornerBasedShape,
    val large: CornerBasedShape,
    /** 20 dp — between [large] and [extraLarge] */
    val largeIncreased: CornerBasedShape,
    val extraLarge: CornerBasedShape,
    /** 28 dp — between [extraLarge] and [xxLarge] */
    val extraLargeIncreased: CornerBasedShape,
    val xxLarge: CornerBasedShape,
    val full: CornerBasedShape,
)

fun defaultShapes(): AppShapes = AppShapes(
    none = RoundedCornerShape(0.dp),
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
    extraLargeIncreased = RoundedCornerShape(28.dp),
    xxLarge = RoundedCornerShape(32.dp),
    full = RoundedCornerShape(50),
)

val LocalAppShapes: ProvidableCompositionLocal<AppShapes> = staticCompositionLocalOf {
    error("AppShapes not provided. Wrap your UI in AppTheme {}")
}
