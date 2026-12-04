package com.example.template.core.logger.crash

/**
 * Platform-specific synchronous crash log writer.
 *
 * Designed to work reliably during a crash when coroutines/Koin may be unavailable.
 * Writes crash records as JSON lines to a file on disk synchronously.
 * On next app launch, records are read, logged, and the file is deleted.
 *
 * Platform implementations: `AndroidCrashFileWriter`, `IosCrashFileWriter`.
 * The active instance must be set via [CrashFileWriter.instance] before [installCrashHandler].
 */
interface CrashFileWriter {

    /**
     * Synchronously writes a crash log entry to the crash file.
     * Called from the uncaught exception handler — must NOT use coroutines.
     */
    fun writeCrashLog(
        tag: String,
        message: String,
        details: String?,
        level: String,
        timestampMs: Long,
    )

    /**
     * Reads all crash records from the file and deletes the file.
     * Returns `null` if no crash file exists.
     */
    fun readAndClearCrashLog(): List<CrashLogRecord>?

    companion object {
        var instance: CrashFileWriter? = null
    }
}
