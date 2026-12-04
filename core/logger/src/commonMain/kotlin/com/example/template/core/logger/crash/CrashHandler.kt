package com.example.template.core.logger.crash

import com.example.template.core.logger.TagLogger
import kotlin.time.Clock

/**
 * Installs the platform's uncaught-exception hook — `Thread.setDefaultUncaughtExceptionHandler` on
 * Android, `setUnhandledExceptionHook` on Kotlin/Native. Call it after [CrashFileWriter.instance] is
 * set and before anything that could crash, Koin included.
 */
expect fun installCrashHandler()

/** Writes one crash synchronously through [CrashFileWriter] — called from the platform hooks. */
fun handleUncaughtCrash(threadName: String, message: String, stackTrace: String) {
    CrashFileWriter.instance?.writeCrashLog(
        tag = "CRASH",
        message = "Uncaught exception on [$threadName]: $message",
        details = stackTrace,
        level = "ERROR",
        timestampMs = Clock.System.now().toEpochMilliseconds(),
    )
}

/**
 * Call once at start-up: reports every crash recorded during the previous run — before this process
 * existed to log it anywhere — at ERROR through [logger], then clears the file so it is not reported
 * twice. With a crash reporter installed into `AppLogging`, the same event reaches it as a non-fatal.
 */
fun logPreviousCrashIfAny(logger: TagLogger = TagLogger(PREVIOUS_CRASH_TAG)) {
    val records: List<CrashLogRecord> = CrashFileWriter.instance?.readAndClearCrashLog() ?: return
    records.forEach { record: CrashLogRecord ->
        logger.e { "Previous session crash [${record.tag}] ${record.message}\n${record.details.orEmpty()}" }
    }
}

private const val PREVIOUS_CRASH_TAG: String = "Crash"
