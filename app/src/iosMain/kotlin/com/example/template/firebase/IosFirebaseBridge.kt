package com.example.template.firebase

import com.example.template.core.analytics.AnalyticsLogger
import com.example.template.core.analytics.CrashReporter
import kotlin.concurrent.Volatile

/**
 * Firebase on iOS is a Swift SDK (added through SPM in Xcode), so Kotlin cannot call it: Swift implements
 * [AnalyticsLogger] and [CrashReporter] — both exported into the framework header — and hands them over
 * here in `didFinishLaunching`, right after `FirebaseApp.configure()` and before `IosAppStartup.start()`.
 * Until then, and in a build without `GoogleService-Info.plist`, both forward to nothing.
 *
 * Swift: `IosFirebaseBridge.shared.install(analytics: FirebaseAnalyticsBridge(), crashes: CrashlyticsBridge())`.
 */
object IosFirebaseBridge {

    // sync: CALLBACK — `analytics` is written once by Swift in `install` and read by whichever thread logs an
    // event, including threads outside any coroutine; `logEvent` is a plain function, so it cannot wait on a
    // Mutex.
    @Volatile
    internal var analytics: AnalyticsLogger? = null

    // sync: CALLBACK — `crashes` is written once by Swift in `install` and read by whichever thread records a
    // non-fatal, including threads outside any coroutine; `recordNonFatal` is a plain function, so it cannot wait
    // on a Mutex.
    @Volatile
    internal var crashes: CrashReporter? = null

    fun install(analytics: AnalyticsLogger, crashes: CrashReporter) {
        this.analytics = analytics
        this.crashes = crashes
    }
}

/** The [AnalyticsLogger] Koin binds on iOS: forwards to whatever Swift installed, drops otherwise. */
internal class ForwardingAnalyticsLogger : AnalyticsLogger {
    override fun logEvent(name: String, params: Map<String, String>) {
        IosFirebaseBridge.analytics?.logEvent(name, params)
    }

    override fun setUserId(id: String?) {
        IosFirebaseBridge.analytics?.setUserId(id)
    }

    override fun setUserProperty(name: String, value: String?) {
        IosFirebaseBridge.analytics?.setUserProperty(name, value)
    }
}

/** The [CrashReporter] Koin binds on iOS: forwards to whatever Swift installed, drops otherwise. */
internal class ForwardingCrashReporter : CrashReporter {
    override fun recordNonFatal(throwable: Throwable?, message: String) {
        IosFirebaseBridge.crashes?.recordNonFatal(throwable, message)
    }

    override fun log(message: String) {
        IosFirebaseBridge.crashes?.log(message)
    }

    override fun setUserId(id: String?) {
        IosFirebaseBridge.crashes?.setUserId(id)
    }
}
