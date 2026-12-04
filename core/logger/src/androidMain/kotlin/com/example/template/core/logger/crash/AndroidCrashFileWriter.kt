package com.example.template.core.logger.crash

import kotlinx.serialization.json.Json
import java.io.File

private const val CRASH_FILE_NAME = "crash_log.jsonl"

class AndroidCrashFileWriter(basePath: String) : CrashFileWriter {

    private val crashFile: File = File(basePath, CRASH_FILE_NAME)
    private val json: Json = Json { ignoreUnknownKeys = true }

    override fun writeCrashLog(
        tag: String,
        message: String,
        details: String?,
        level: String,
        timestampMs: Long,
    ) {
        try {
            val crash: CrashLogRecord = CrashLogRecord(
                tag = tag,
                message = message,
                details = details,
                level = level,
                timestampMs = timestampMs,
            )
            val line: String = json.encodeToString(CrashLogRecord.serializer(), crash)
            crashFile.appendText(line + "\n")
        } catch (_: Exception) {
            // Silently ignore — we are crashing, nothing else we can do
        }
    }

    override fun readAndClearCrashLog(): List<CrashLogRecord>? {
        if (!crashFile.exists()) return null

        return try {
            val records: List<CrashLogRecord> = crashFile.readLines()
                .filter { it.isNotBlank() }
                .mapNotNull { line ->
                    runCatching {
                        json.decodeFromString(CrashLogRecord.serializer(), line)
                    }.getOrNull()
                }
            crashFile.delete()
            records.ifEmpty { null }
        } catch (_: Exception) {
            crashFile.delete()
            null
        }
    }
}
