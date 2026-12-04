package com.example.template.core.designsystem.theme

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal // feature:screenshots:line
import androidx.compose.runtime.staticCompositionLocalOf // feature:screenshots:line

/**
 * The theme for `@Preview` and UI tests. Starts no Koin and reads no settings: preview the stateless
 * `*Content` composable of a screen, never the component-driven screen itself.
 */
@Composable
fun AppPreviewTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    // feature:screenshots:begin
    AppTheme(darkTheme = LocalPreviewDarkTheme.current ?: darkTheme) {
    // feature:screenshots:else
    // AppTheme(darkTheme = darkTheme) {
    // feature:screenshots:end
        Surface(color = AppTheme.colors.background, content = content)
    }
}

// feature:screenshots:begin
/**
 * Replaces the `darkTheme` of every [AppPreviewTheme] below it; null, the default, leaves each preview its own.
 * `./gradlew screenshot` (tools/screenshot) sets it, so one preview is rendered in every theme asked for.
 */
val LocalPreviewDarkTheme: ProvidableCompositionLocal<Boolean?> = staticCompositionLocalOf { null }
// feature:screenshots:end
