package com.example.template.core.designsystem.token

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class AppSpacing(
    /** 0 dp */
    val none: Dp,
    /** 2 dp — the smallest gap */
    val xxs: Dp,
    /** 4 dp */
    val xs: Dp,
    /** 6 dp — between [xs] and [sm] */
    val xsSm: Dp,
    /** 8 dp */
    val sm: Dp,
    /** 10 dp — between [sm] and [smMd] */
    val smSmMd: Dp,
    /** 12 dp */
    val smMd: Dp,
    /** 16 dp — the base padding */
    val md: Dp,
    /** 20 dp */
    val mdLg: Dp,
    /** 24 dp */
    val lg: Dp,
    /** 32 dp */
    val xl: Dp,
    /** 40 dp */
    val xxl: Dp,
    /** 48 dp */
    val xxxl: Dp,
    /** 64 dp */
    val huge: Dp,
)

fun defaultSpacing(): AppSpacing = AppSpacing(
    none = 0.dp,
    xxs = 2.dp,
    xs = 4.dp,
    xsSm = 6.dp,
    sm = 8.dp,
    smSmMd = 10.dp,
    smMd = 12.dp,
    md = 16.dp,
    mdLg = 20.dp,
    lg = 24.dp,
    xl = 32.dp,
    xxl = 40.dp,
    xxxl = 48.dp,
    huge = 64.dp,
)

val LocalAppSpacing: ProvidableCompositionLocal<AppSpacing> = staticCompositionLocalOf {
    error("AppSpacing not provided. Wrap your UI in AppTheme {}")
}
