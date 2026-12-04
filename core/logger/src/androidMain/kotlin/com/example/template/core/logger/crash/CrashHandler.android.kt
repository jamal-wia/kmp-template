package com.example.template.core.logger.crash

actual fun installCrashHandler() {
    val systemExceptionHandler: Thread.UncaughtExceptionHandler? =
        Thread.getDefaultUncaughtExceptionHandler()

    Thread.setDefaultUncaughtExceptionHandler { thread: Thread, throwable: Throwable ->
        handleUncaughtCrash(
            threadName = thread.name,
            message = throwable.message ?: throwable::class.simpleName ?: "Unknown",
            stackTrace = throwable.stackTraceToString(),
        )
        // Delegate to the default handler so the system crash dialog still appears
        systemExceptionHandler?.uncaughtException(thread, throwable)
    }
}
