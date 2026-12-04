package com.example.template.core.logger

import io.github.jamal_wia.kmptoolkit.logging.LogLevel
import io.github.jamal_wia.kmptoolkit.logging.LogSink
import io.github.jamal_wia.kmptoolkit.logging.LoggerFactory
import io.github.jamal_wia.kmptoolkit.logging.createLoggerFactory
import io.github.jamal_wia.kmptoolkit.logging.platformLogSink
import kotlin.concurrent.Volatile

/**
 * The app's one `kmptoolkit-logging` configuration: every [TagLogger] / [ConsoleLoggable] call, and
 * every kmptoolkit library handed a logger, writes through [loggerFactory].
 *
 * A process-wide object rather than a Koin binding: [ConsoleLoggable] is a mixin with no injection
 * point, and logging has to work before Koin starts (a crash during DI setup still logs).
 *
 * - Threshold: everything in debug builds, `WARN` and up in release — verbose output must not ship.
 * - Sinks: the platform console (logcat / Xcode console), plus whatever [install] adds at start-up —
 *   a crash reporter forwarding errors as non-fatals, for one.
 */
object AppLogging {

    // sync: NON_SUSPENDING — `extraSinks` is read by `installedSinks` on whichever thread logs, the sink callback
    // is not suspend, and logging must work before Koin and any coroutine scope exist; `install` replaces the whole
    // immutable list once at start-up.
    @Volatile
    private var extraSinks: List<LogSink> = emptyList()

    /** Fans out to the installed sinks; read per event, so a sink installed later still receives. */
    private val installedSinks: LogSink = LogSink { level, tag, message, throwable ->
        extraSinks.forEach { sink -> sink.log(level, tag, message, throwable) }
    }

    /**
     * Whether this binary logs as a debug build (everything, not `WARN` and up). The app compares it with its
     * build-type table at start-up, so the table stays the one classification and this flag cannot drift from it.
     */
    val logsAsDebugBuild: Boolean = isDebugBinary

    val loggerFactory: LoggerFactory = createLoggerFactory(
        minLevel = minLevelFor(isDebugBinary),
        sinks = listOf(platformLogSink(), installedSinks),
    )

    /**
     * Adds [sink] for every logger, including those already created. Call it at start-up, before the
     * first screen: events logged before it are not replayed.
     */
    fun install(sink: LogSink) {
        extraSinks = extraSinks + sink
    }
}

/** The factory threshold for a build — see [AppLogging]. */
internal fun minLevelFor(isDebugBuild: Boolean): LogLevel =
    if (isDebugBuild) LogLevel.VERBOSE else LogLevel.WARN

/** `BuildConfig.DEBUG` on Android, `Platform.isDebugBinary` on iOS. */
internal expect val isDebugBinary: Boolean
