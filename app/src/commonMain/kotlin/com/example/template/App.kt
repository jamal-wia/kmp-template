package com.example.template

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State // feature:app-settings:line
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle // feature:app-settings:line
import coil3.ImageLoader // feature:image-loading:line
import coil3.compose.setSingletonImageLoaderFactory // feature:image-loading:line
import coil3.network.ktor3.KtorNetworkFetcherFactory // feature:image-loading:line
import coil3.request.crossfade // feature:image-loading:line
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.push.PushEventBus
import com.example.template.core.push.PushMessage
import com.example.template.core.session.SessionManager
import com.example.template.core.settings.AppLanguage // feature:app-settings:line
import com.example.template.core.settings.AppSettingsRepository // feature:app-settings:line
import com.example.template.core.settings.ThemeMode // feature:app-settings:line
import com.example.template.core.settings.resolved // feature:app-settings:line
import com.example.template.core.settings.toLibrary // feature:app-settings:line
import com.example.template.core.testing.testTagsAsResourceId
import com.example.template.devmenu.DevMenuController // feature:dev-menu:line
import com.example.template.devmenu.DevMenuHost // feature:dev-menu:line
import com.example.template.di.ImageHttpClient // feature:image-loading:line
import com.example.template.navigation.StartScreenConfig
import com.example.template.push.PushRouter
import io.github.jamal_wia.decomposenavigator.RenderComponent
import io.github.jamal_wia.decomposenavigator.controller.LineNavigationComponentController
import io.github.jamal_wia.kmptoolkit.language.compose.AppLocale // feature:app-settings:line
import io.github.jamal_wia.kmptoolkit.systembars.SystemBarIconStyle
import io.github.jamal_wia.kmptoolkit.systembars.SystemBarsController
import io.ktor.client.HttpClient // feature:image-loading:line
import org.koin.compose.koinInject

/**
 * The root of the UI on both platforms.
 *
 * @param root the root navigation component — created once per process on iOS, retained across Activity
 *   recreation on Android.
 * @param nativeComponentKey a fresh identity per Android Activity instance. The force-logout handler is
 *   owned by it rather than by [root]: the root outlives a recreation, so an OLD Activity's late teardown
 *   could otherwise clear the NEW one's handler.
 */
@Composable
fun App(root: RenderComponent, nativeComponentKey: Any? = null) {
    // feature:app-settings:begin
    val settings: AppSettingsRepository = koinInject()
    val themeMode: State<ThemeMode> = settings.themeMode.collectAsStateWithLifecycle()
    val language: State<AppLanguage> = settings.language.collectAsStateWithLifecycle()
    val isDark: Boolean = when (themeMode.value) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    // feature:app-settings:else
    // val isDark: Boolean = isSystemInDarkTheme()
    // feature:app-settings:end

    ForceLogoutHandler(root = root, nativeComponentKey = nativeComponentKey)
    PushRouting()
    SystemBarIcons(isDark = isDark)
    ImageLoading() // feature:image-loading:line

    // feature:app-settings:begin
    // The language wraps everything, the theme included: it decides the layout direction and the locale
    // every string resolves under.
    AppLocale(language = language.value.toLibrary(), resolvedLanguage = language.value.resolved()) {
        ThemedContent(root = root, isDark = isDark)
    }
    // feature:app-settings:else
    // ThemedContent(root = root, isDark = isDark)
    // feature:app-settings:end
}

/** The app's theme around the root navigation. */
@Composable
private fun ThemedContent(root: RenderComponent, isDark: Boolean) {
    AppTheme(darkTheme = isDark) {
        // feature:dev-menu:begin
        val devMenu: DevMenuController = koinInject()
        DevMenuHost(controller = devMenu) {
            Box(modifier = Modifier.fillMaxSize().testTagsAsResourceId()) {
                root.Render()
            }
        }
        // feature:dev-menu:else
        // Box(modifier = Modifier.fillMaxSize().testTagsAsResourceId()) {
        //     root.Render()
        // }
        // feature:dev-menu:end
    }
}

/** A session that ends — sign-out, a rejected refresh token — returns to the start screen. */
@Composable
private fun ForceLogoutHandler(root: RenderComponent, nativeComponentKey: Any?) {
    val sessionManager: SessionManager = koinInject()
    val owner: Any = nativeComponentKey ?: remember { Any() }
    DisposableEffect(root, owner) {
        val navigation: LineNavigationComponentController? = root as? LineNavigationComponentController
        sessionManager.setForceLogoutHandler(owner) { navigation?.replaceAll(StartScreenConfig) }
        onDispose { sessionManager.clearForceLogoutHandler(owner) }
    }
}

/** The single collector of incoming pushes — see `PushEventBus`. */
@Composable
private fun PushRouting() {
    val bus: PushEventBus = koinInject()
    val router: PushRouter = koinInject()
    LaunchedEffect(bus, router) {
        bus.messages.collect { message: PushMessage -> router.route(message) }
    }
}

/**
 * Light icons over a dark theme, dark over a light one. Writes the base configuration's icon axes only,
 * so a screen that hides the bars through an override keeps them hidden. A SideEffect, so the first
 * frame already has the right icons.
 */
@Composable
private fun SystemBarIcons(isDark: Boolean) {
    val controller: SystemBarsController = koinInject()
    SideEffect {
        val icons: SystemBarIconStyle = if (isDark) SystemBarIconStyle.LightIcons else SystemBarIconStyle.DarkIcons
        controller.updateBaseConfig { base -> base.copy(statusBarIcons = icons, navigationBarIcons = icons) }
    }
}
// feature:image-loading:begin

/** Coil's singleton loader, fetching through the app's plain image client. */
@Composable
private fun ImageLoading() {
    val imageClient: HttpClient = koinInject(qualifier = ImageHttpClient)
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components { add(KtorNetworkFetcherFactory(httpClient = { imageClient })) }
            .crossfade(true)
            .build()
    }
}
// feature:image-loading:end
