import UIKit

/// Owns the app's window, with `ComposeHostingController` as its root. A scene delegate keeps the app on
/// the UIScene lifecycle Apple requires, and keeps the UI off background launches: a scene connects only
/// when the app is shown, so a background launch does not build the Compose tree. Nothing a
/// background launch needs may start here — that is `AppDelegate`'s job.
final class SceneDelegate: UIResponder, UIWindowSceneDelegate {

    var window: UIWindow?

    func scene(
        _ scene: UIScene,
        willConnectTo session: UISceneSession,
        options connectionOptions: UIScene.ConnectionOptions
    ) {
        guard let windowScene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: windowScene)
        window.rootViewController = ComposeHostingController()
        window.makeKeyAndVisible()
        self.window = window
    }
}
