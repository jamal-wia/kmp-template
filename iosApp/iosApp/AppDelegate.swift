import BackgroundTasks // feature:outbox-background-wake:line
import FirebaseCore
import FirebaseMessaging
import UIKit
import UserNotifications
import ComposeApp

/// The app entry point: it starts the Kotlin graph before any scene exists. The window belongs to
/// `SceneDelegate`.
///
/// UIKit rather than SwiftUI's `App`: under SwiftUI the window's root is a hosting controller the app does
/// not own, and UIKit asks only the root about the status bar and the home indicator.
@main
final class AppDelegate: UIResponder, UIApplicationDelegate, UNUserNotificationCenterDelegate, MessagingDelegate {

    /// Whether this build carries a `GoogleService-Info.plist` (copied in per configuration by a build
    /// phase, see `iosApp/Firebase/`). Without one Firebase stays off.
    private let isFirebaseConfigured = Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        if isFirebaseConfigured {
            FirebaseApp.configure()
            IosFirebaseBridge.shared.install(analytics: FirebaseAnalyticsBridge(), crashes: CrashlyticsBridge())
            Messaging.messaging().delegate = self
        }

        // Koin, here rather than when a scene builds the UI: a background launch connects no scene.
        // Idempotent — MainViewController calls it too.
        IosAppStartup.shared.start()

        registerOutboxWake() // feature:outbox-background-wake:line

        UNUserNotificationCenter.current().delegate = self
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .badge, .sound]) { _, _ in }
        application.registerForRemoteNotifications()
        return true
    }

    /// The single window scene, owned by `SceneDelegate`.
    func application(
        _ application: UIApplication,
        configurationForConnecting connectingSceneSession: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        let configuration = UISceneConfiguration(name: nil, sessionRole: connectingSceneSession.role)
        configuration.delegateClass = SceneDelegate.self
        return configuration
    }

    // feature:outbox-background-wake:begin
    /// kmptoolkit-uploader's opportunistic wake. Must be registered before `didFinishLaunching` returns,
    /// and its identifier listed under `BGTaskSchedulerPermittedIdentifiers` in Info.plist.
    private func registerOutboxWake() {
        let wake = OutboxIosWiring.shared.wakeScheduler
        BGTaskScheduler.shared.register(forTaskWithIdentifier: wake.taskIdentifier, using: nil) { task in
            guard let processingTask = task as? BGProcessingTask else {
                task.setTaskCompleted(success: false)
                return
            }
            processingTask.expirationHandler = { processingTask.setTaskCompleted(success: false) }
            // Kotlin's (Boolean) -> Unit arrives as KotlinBoolean.
            wake.handleWake { drained in processingTask.setTaskCompleted(success: drained.boolValue) }
        }
    }
    // feature:outbox-background-wake:end

    // MARK: - Push

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        if isFirebaseConfigured {
            // Firebase maps the APNs token to an FCM token, delivered to messaging(_:didReceiveRegistrationToken:).
            Messaging.messaging().apnsToken = deviceToken
        } else {
            let hex = deviceToken.map { String(format: "%02x", $0) }.joined()
            IosPushBridge.shared.setToken(value: hex, isFcm: false)
        }
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        // No token: requests go without one, and registration is retried on the next launch.
    }

    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        if let fcmToken {
            IosPushBridge.shared.setToken(value: fcmToken, isFcm: true)
        }
    }

    /// A push while the app is in the foreground: shown as a banner, and handed to Kotlin.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        forward(notification.request.content.userInfo, wasTapped: false)
        completionHandler([.banner, .sound, .badge])
    }

    /// The user tapped a notification.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        forward(response.notification.request.content.userInfo, wasTapped: true)
        completionHandler()
    }

    /// A silent (content-available) push.
    func application(
        _ application: UIApplication,
        didReceiveRemoteNotification userInfo: [AnyHashable: Any],
        fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void
    ) {
        forward(userInfo, wasTapped: false)
        completionHandler(.newData)
    }

    /// The payload's string values, keyed by name — what Kotlin's `PushMessage.data` carries.
    private func forward(_ userInfo: [AnyHashable: Any], wasTapped: Bool) {
        var data: [String: String] = [:]
        for (key, value) in userInfo {
            if let key = key as? String, let value = value as? String {
                data[key] = value
            }
        }
        IosPushBridge.shared.deliver(data: data, wasTapped: wasTapped)
    }
}
