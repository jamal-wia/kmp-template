package com.example.template.core.analytics

import io.github.jamal_wia.kmptoolkit.logging.LogLevel
import io.github.jamal_wia.kmptoolkit.logging.LogSink

/**
 * Feeds the app's log into the crash reporter: an ERROR becomes a non-fatal report, a WARN becomes a
 * breadcrumb. Installed once at start-up with `AppLogging.install(...)`, so every `logE` anywhere is
 * reported without a feature knowing a crash reporter exists.
 *
 * The tag goes into the message, never the message into the tag: reports are grouped by the
 * throwable's stack, and the tag says where it was logged from.
 */
class CrashReporterLogSink(private val reporter: CrashReporter) : LogSink {
    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        when (level) {
            LogLevel.ERROR -> reporter.recordNonFatal(throwable, "[$tag] $message")
            LogLevel.WARN -> reporter.log("[$tag] $message")
            LogLevel.VERBOSE, LogLevel.DEBUG, LogLevel.INFO -> Unit
        }
    }
}
