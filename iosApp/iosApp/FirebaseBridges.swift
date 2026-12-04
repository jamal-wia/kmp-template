import FirebaseAnalytics
import FirebaseCrashlytics
import ComposeApp

/// Kotlin's `AnalyticsLogger`, implemented with the Firebase iOS SDK — installed into
/// `IosFirebaseBridge` by `AppDelegate` when Firebase is configured.
final class FirebaseAnalyticsBridge: AnalyticsLogger {
    func logEvent(name: String, params: [String: String]) {
        Analytics.logEvent(name, parameters: params)
    }

    func setUserId(id: String?) {
        Analytics.setUserID(id)
    }

    func setUserProperty(name: String, value: String?) {
        Analytics.setUserProperty(value, forName: name)
    }
}

/// Kotlin's `CrashReporter`, implemented with Crashlytics.
final class CrashlyticsBridge: CrashReporter {
    func recordNonFatal(throwable: KotlinThrowable?, message: String) {
        Crashlytics.crashlytics().log(message)
        let description = throwable?.description() ?? message
        let error = NSError(
            domain: "NonFatal",
            code: 0,
            userInfo: [NSLocalizedDescriptionKey: description]
        )
        Crashlytics.crashlytics().record(error: error)
    }

    func log(message: String) {
        Crashlytics.crashlytics().log(message)
    }

    func setUserId(id: String?) {
        Crashlytics.crashlytics().setUserID(id ?? "")
    }
}
