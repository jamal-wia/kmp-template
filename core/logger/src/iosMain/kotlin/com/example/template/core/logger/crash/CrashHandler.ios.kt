package com.example.template.core.logger.crash

import kotlin.experimental.ExperimentalNativeApi

@OptIn(ExperimentalNativeApi::class)
actual fun installCrashHandler() {
    setUnhandledExceptionHook { throwable ->
        handleUncaughtCrash(
            threadName = "native",
            message = throwable.message ?: throwable::class.simpleName ?: "Unknown",
            stackTrace = throwable.stackTraceToString(),
        )
    }
}
