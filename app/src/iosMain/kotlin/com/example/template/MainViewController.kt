package com.example.template

import androidx.compose.ui.window.ComposeUIViewController
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.example.template.navigation.RootLineNavigationConfig
import com.example.template.navigation.ScreenConfigRegistryHolder
import com.example.template.systembars.IosSystemBarsBridge
import io.github.jamal_wia.decomposenavigator.RenderComponent
import io.github.jamal_wia.kmptoolkit.systembars.IosSystemBarsController
import org.koin.mp.KoinPlatform
import platform.UIKit.UIViewController

/**
 * The Compose UI for one window scene, called by `ComposeHostingController` (Swift). The process-wide
 * graph is [IosAppStartup]'s — normally started by the app delegate already, in which case the call
 * below returns at once.
 */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController {
    IosAppStartup.start()

    // Before the host exists: ComposeHostingController reads the bridge on its very first frame.
    IosSystemBarsBridge.install(KoinPlatform.getKoin().get<IosSystemBarsController>())

    val lifecycle: LifecycleRegistry = LifecycleRegistry().also { it.resume() }
    val root: RenderComponent = ScreenConfigRegistryHolder.createComponent(
        RootLineNavigationConfig,
        DefaultComponentContext(lifecycle),
    )
    return ComposeUIViewController { App(root = root) }
}
