package com.example.template.core.designsystem.token

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How big a thing is — a control's height, an icon. [AppSpacing] is the gap between things.
 */
@Immutable
data class AppSizes(
    /** 16 dp — an icon beside a caption */
    val iconSmall: Dp,
    /** 20 dp — an icon inside a badge, or the spinner standing in for one */
    val iconMedium: Dp,
    /** 24 dp — an icon inside a control, or alone in a row */
    val iconLarge: Dp,
    /** 40 dp — an avatar in a list row */
    val avatar: Dp,
    /** 48 dp — the minimum touch target */
    val minTouchTarget: Dp,
    /** 52 dp — a primary button or a text field; a minimum, so a label wraps instead of clipping */
    val control: Dp,
    /** 480 dp — the widest a form grows on a tablet or in landscape */
    val formMaxWidth: Dp,
)

fun defaultSizes(): AppSizes = AppSizes(
    iconSmall = 16.dp,
    iconMedium = 20.dp,
    iconLarge = 24.dp,
    avatar = 40.dp,
    minTouchTarget = 48.dp,
    control = 52.dp,
    formMaxWidth = 480.dp,
)

val LocalAppSizes: ProvidableCompositionLocal<AppSizes> = staticCompositionLocalOf {
    error("AppSizes not provided. Wrap your UI in AppTheme {}")
}
