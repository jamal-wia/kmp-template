package com.example.template.core.analytics

/**
 * Crash reporting beyond fatal crashes, which the vendor SDK catches on its own: non-fatal errors and
 * breadcrumbs. The app binds `FirebaseCrashReporter` when a Firebase project is configured and
 * [NoOpCrashReporter] otherwise.
 * Features do not call it: every `logE` reaches it via [CrashReporterLogSink]. // feature:crash-log-bridge:line
 */
interface CrashReporter {
    /** An error worth knowing about that did not crash the app. */
    fun recordNonFatal(throwable: Throwable?, message: String)

    /** A breadcrumb attached to the next report. */
    fun log(message: String)

    fun setUserId(id: String?)
}

class NoOpCrashReporter : CrashReporter {
    override fun recordNonFatal(throwable: Throwable?, message: String): Unit = Unit
    override fun log(message: String): Unit = Unit
    override fun setUserId(id: String?): Unit = Unit
}
