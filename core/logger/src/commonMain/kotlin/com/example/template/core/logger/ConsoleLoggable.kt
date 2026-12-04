package com.example.template.core.logger

import kotlin.concurrent.Volatile
import kotlin.time.TimedValue
import kotlin.time.measureTimedValue

// sync: NON_SUSPENDING — `loggersCache` is read by the `logger` getter from every thread that logs, with no
// coroutine and no scope at hand; the getter is a plain property, so it cannot take a Mutex, and a lost publish
// only builds one `TagLogger` twice.
/**
 * Copy-on-write rather than a mutable map: [ConsoleLoggable.logger] is read from every thread that
 * logs. A volatile reference to an immutable map makes each read and publish atomic; the worst case of
 * a race is two threads building the same [TagLogger] and one publish winning.
 */
@Volatile
private var loggersCache: Map<String, TagLogger> = emptyMap()

/**
 * Mixin for tagged logging without declaring a logger by hand:
 * `class Foo : ConsoleLoggable { fun bar() = logD { "..." } }`. The tag is the class name.
 */
interface ConsoleLoggable {
    val logTag: String get() = this::class.simpleName ?: "App"

    val logger: TagLogger
        get() {
            val cache: Map<String, TagLogger> = loggersCache
            cache[logTag]?.let { return it }
            val created = TagLogger(logTag)
            loggersCache = cache + (logTag to created)
            return created
        }
}

fun ConsoleLoggable.logD(message: () -> String): Unit = logger.d(message)
fun ConsoleLoggable.logI(message: () -> String): Unit = logger.i(message)
fun ConsoleLoggable.logW(throwable: Throwable? = null, message: () -> String): Unit = logger.w(throwable, message)
fun ConsoleLoggable.logE(throwable: Throwable? = null, message: () -> String): Unit = logger.e(throwable, message)

/** Runs [block] and logs how long it took, at DEBUG. */
inline fun <T> ConsoleLoggable.logTimedD(label: String, block: () -> T): T {
    val timed: TimedValue<T> = measureTimedValue(block)
    logD { "$label [${timed.duration}]" }
    return timed.value
}
