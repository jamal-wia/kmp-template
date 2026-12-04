package com.example.template.systembars

import io.github.jamal_wia.kmptoolkit.systembars.IosSystemBarsController
import platform.UIKit.UIStatusBarStyle
import platform.UIKit.UIStatusBarStyleDarkContent
import platform.UIKit.UIViewController

/**
 * What `ComposeHostingController` reads, and the only thing about system bars that crosses into
 * Swift.
 *
 * Every member here is a `Boolean`, a `Long` or a `UIViewController` — deliberately. No
 * `kmptoolkit-systembars` type appears in a signature, so the library does not have to be exported
 * into the generated ObjC header, and Swift never names a library class.
 *
 * `ComposeHostingController` is the window's root view controller, so UIKit asks it about the status
 * bar and the home indicator, and it answers from here. (A Compose-level `ComposeUIViewControllerDelegate`
 * is never asked while the Compose controller sits inside another controller, and has no home-indicator
 * hook at all.)
 *
 * iOS does not let anything *set* the status bar: a view controller declares what it wants and UIKit
 * asks when told the answer changed. So the flow here is pull, not push — Swift overrides
 * `preferredStatusBarStyle`, `prefersStatusBarHidden` and `prefersHomeIndicatorAutoHidden` to read
 * the three properties below, and the library invalidates UIKit's caches whenever the configuration
 * changes.
 *
 * There is deliberately **no appearance callback** for Swift to implement. `IosSystemBarsController`
 * already calls `setNeedsStatusBarAppearanceUpdate()` *and*
 * `setNeedsUpdateOfHomeIndicatorAutoHidden()` on [attachHost]'s host, on the main thread, on every
 * configuration change — UIKit tracks the two separately and the library asks for both. A
 * subscription here would invalidate the same two caches a second time, and getting its first
 * emission right is fiddly in a way that buys nothing: the collector starts a runloop turn after
 * `install`, so "skip the current value" would skip whatever the theme wrote on first composition,
 * not the value the host was built with.
 */
object IosSystemBarsBridge {

    private var controller: IosSystemBarsController? = null

    /**
     * Called once from `MainViewController()`, right after Koin starts, eagerly.
     *
     * The host reads this bridge on its very first frame, and a Koin `single` that has never been
     * resolved would leave it answering defaults until something else happened to inject the
     * controller.
     */
    internal fun install(controller: IosSystemBarsController) {
        this.controller = controller
    }

    /**
     * Called from `ComposeHostingController.viewDidLoad`, and the thing that lets the controller
     * invalidate anything at all — before it, a configuration change updates the values below but
     * UIKit is never told to re-read them.
     *
     * The library holds the host **strongly**, so whoever attaches one owns releasing it: call
     * [detachHost], or [attachHost] with the replacement, before dropping the old one. This app does
     * neither, and correctly so — its host is the window's root view controller and lives as long as
     * the process. That is also why a Swift `deinit` cannot serve as the teardown point: the strong
     * reference held here is precisely what stops `deinit` from ever running.
     */
    fun attachHost(host: UIViewController) {
        controller?.hostViewController = host
    }

    /** Releases the host attached by [attachHost]. See there for who has to call this, and when. */
    fun detachHost() {
        controller?.hostViewController = null
    }

    /** Return from `preferredStatusBarStyle`. */
    val preferredStatusBarStyle: UIStatusBarStyle
        get() = controller?.preferredStatusBarStyle ?: UIStatusBarStyleDarkContent

    /** Return from `prefersStatusBarHidden`. */
    val prefersStatusBarHidden: Boolean
        get() = controller?.prefersStatusBarHidden ?: false

    /** Return from `prefersHomeIndicatorAutoHidden`. */
    val prefersHomeIndicatorAutoHidden: Boolean
        get() = controller?.prefersHomeIndicatorAutoHidden ?: false
}
