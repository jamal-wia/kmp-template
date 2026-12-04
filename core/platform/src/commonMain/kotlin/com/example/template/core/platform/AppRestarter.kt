package com.example.template.core.platform

/**
 * Restarts the app process. The dev menu needs it: `AppConfig` (base URL, mock backend) is an immutable
 * snapshot built once at start-up, so a changed setting takes effect only in a new process.
 */
interface AppRestarter {
    fun restart()
}
