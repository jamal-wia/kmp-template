package com.example.template.tools.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.designsystem.theme.LocalPreviewDarkTheme
import io.github.jamal_wia.kmptoolkit.language.AppLanguage
import io.github.jamal_wia.kmptoolkit.language.compose.AppLocale

/** The test tag of the box around the rendered content: the picture is cut to it. */
internal const val SCREENSHOT_CONTENT_TAG: String = "screenshot-content"

/**
 * Wraps [content] the way the app shows it, in the look of [variant]: the language through the app's own [AppLocale]
 * with the reading direction of the variant, the design-system theme, and the page background.
 *
 * Every `AppPreviewTheme` inside follows the variant's theme ([LocalPreviewDarkTheme]), so one preview is rendered
 * light and dark. [LocalInspectionMode] is on, as in Android Studio's preview, which is what previews are written for.
 */
@Composable
internal fun ScreenshotFrame(variant: ScreenshotVariant, content: @Composable () -> Unit) {
    val language = AppLanguage(code = variant.locale, isLtr = variant.ltr)
    CompositionLocalProvider(
        LocalPreviewDarkTheme provides variant.dark,
        LocalInspectionMode provides true,
    ) {
        AppLocale(language = language, resolvedLanguage = language) {
            AppTheme(darkTheme = variant.dark) {
                Box(Modifier.fillMaxSize().background(AppTheme.colors.background)) {
                    Box(Modifier.testTag(SCREENSHOT_CONTENT_TAG)) { content() }
                }
            }
        }
    }
}
