package com.example.template.navigation

// feature:sample-feature:begin
import com.example.template.feature.sample.SampleRoutes
import com.example.template.feature.sample.presentation.list.SampleListScreenConfig
import com.example.template.feature.sample.sampleScreens
// feature:sample-feature:else
// import androidx.compose.foundation.layout.Box
// import androidx.compose.foundation.layout.fillMaxSize
// import androidx.compose.material3.Text
// import androidx.compose.runtime.Composable
// import androidx.compose.ui.Alignment
// import androidx.compose.ui.Modifier
// import com.arkivanov.decompose.ComponentContext
// import io.github.jamal_wia.decomposenavigator.RenderComponent
// import io.github.jamal_wia.decomposenavigator.screen
// import kotlinx.serialization.Serializable
// feature:sample-feature:end
import com.example.template.feature.settings.presentation.SettingsScreenConfig // feature:settings-feature:line
import com.example.template.feature.settings.settingsScreens // feature:settings-feature:line
import io.github.jamal_wia.decomposenavigator.ScreenConfigRegistry
import io.github.jamal_wia.decomposenavigator.config.NavigationScreenConfig
import io.github.jamal_wia.decomposenavigator.config.ScreenConfig

/** Every screen of the app, registered once. A new feature adds its `xxxScreens()` call here. */
val ScreenConfigRegistryHolder: ScreenConfigRegistry = ScreenConfigRegistry {
    // feature:sample-feature:begin
    sampleScreens()
    // feature:sample-feature:else
    // screen(::HomeComponent)
    // feature:sample-feature:end
    settingsScreens() // feature:settings-feature:line
}

// feature:sample-feature:begin
/** The first screen of a cold start, and the one a sign-out returns to. */
val StartScreenConfig: ScreenConfig = SampleListScreenConfig
// feature:sample-feature:else
// /** The first screen of a cold start, and the one a sign-out returns to. */
// val StartScreenConfig: ScreenConfig = HomeScreenConfig
//
// /** A placeholder start screen: replace it with the first real screen of the app. */
// @Serializable
// data object HomeScreenConfig : ScreenConfig
//
// /** The placeholder's component: an empty screen. */
// class HomeComponent(
//     @Suppress("UNUSED_PARAMETER") config: HomeScreenConfig,
//     componentContext: ComponentContext,
// ) : RenderComponent, ComponentContext by componentContext {
//
//     @Composable
//     override fun Render() {
//         Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Home") }
//     }
// }
// feature:sample-feature:end

/**
 * The root stack. A FIXED id on purpose: the saved stack is keyed by it, and a random id (the default)
 * would change on every cold start and silently drop the restored stack after process death.
 */
val RootLineNavigationConfig: NavigationScreenConfig.LineNavigation = NavigationScreenConfig.LineNavigation(
    initialConfigs = listOf(StartScreenConfig),
    id = 1L,
)
// feature:sample-feature:begin

/** The cross-feature routes features ask for through their `*Routes` ports. */
internal class AppRoutes : SampleRoutes {
    override fun settings(): ScreenConfig = SettingsScreenConfig // feature:settings-feature:line
}
// feature:sample-feature:end
