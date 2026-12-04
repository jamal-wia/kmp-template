package com.example.template.core.logger

import io.github.jamal_wia.kmptoolkit.logging.LogLevel
import io.github.jamal_wia.kmptoolkit.logging.Logger

/**
 * A tagged logger — one per feature or class: `private val log: TagLogger = TagLogger("Auth")`.
 *
 * The message lambda runs only when the level passes the threshold, so a log statement costs nothing
 * in release.
 *
 * PII discipline: never log e-mails, phone numbers, names, tokens or message bodies. Log ids and
 * structure.
 */
class TagLogger internal constructor(private val logger: Logger) {

    constructor(tag: String) : this(AppLogging.loggerFactory.logger(tag))

    fun d(message: () -> String): Unit = logger.log(LogLevel.DEBUG, throwable = null, message)
    fun i(message: () -> String): Unit = logger.log(LogLevel.INFO, throwable = null, message)
    fun w(throwable: Throwable? = null, message: () -> String): Unit =
        logger.log(LogLevel.WARN, throwable, message)

    fun e(throwable: Throwable? = null, message: () -> String): Unit =
        logger.log(LogLevel.ERROR, throwable, message)
}
