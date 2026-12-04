package com.example.template.core.logger.crash

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.json.Json
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.writeToFile

private const val CRASH_FILE_NAME = "crash_log.jsonl"

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosCrashFileWriter : CrashFileWriter {

    private val crashFilePath: String? = run {
        val documentsDir: String = NSSearchPathForDirectoriesInDomains(
            directory = NSDocumentDirectory,
            domainMask = NSUserDomainMask,
            expandTilde = true,
        ).firstOrNull() as? String ?: return@run null
        "$documentsDir/$CRASH_FILE_NAME"
    }

    private val json: Json = Json { ignoreUnknownKeys = true }

    override fun writeCrashLog(
        tag: String,
        message: String,
        details: String?,
        level: String,
        timestampMs: Long,
    ) {
        val path: String = crashFilePath ?: return
        try {
            val record: CrashLogRecord = CrashLogRecord(
                tag = tag,
                message = message,
                details = details,
                level = level,
                timestampMs = timestampMs,
            )
            val line: String = json.encodeToString(CrashLogRecord.serializer(), record) + "\n"

            val fileManager: NSFileManager = NSFileManager.defaultManager
            if (!fileManager.fileExistsAtPath(path)) {
                val nsString: NSString = NSString.create(string = line)
                nsString.writeToFile(
                    path = path,
                    atomically = true,
                    encoding = NSUTF8StringEncoding,
                    error = null
                )
            } else {
                val existing: String = NSString.create(
                    contentsOfFile = path,
                    encoding = NSUTF8StringEncoding,
                    error = null
                )?.toString().orEmpty()
                val combined: NSString = NSString.create(string = existing + line)
                combined.writeToFile(
                    path = path,
                    atomically = true,
                    encoding = NSUTF8StringEncoding,
                    error = null
                )
            }
        } catch (_: Exception) {
            // Silently ignore — we are crashing
        }
    }

    override fun readAndClearCrashLog(): List<CrashLogRecord>? {
        val path: String = crashFilePath ?: return null
        val fileManager: NSFileManager = NSFileManager.defaultManager
        if (!fileManager.fileExistsAtPath(path)) return null

        return try {
            val content: String = NSString.create(
                contentsOfFile = path,
                encoding = NSUTF8StringEncoding,
                error = null,
            )?.toString() ?: return null

            val records: List<CrashLogRecord> = content.lines()
                .filter { it.isNotBlank() }
                .mapNotNull { line ->
                    runCatching {
                        json.decodeFromString(CrashLogRecord.serializer(), line)
                    }.getOrNull()
                }

            fileManager.removeItemAtPath(path, null)
            records.ifEmpty { null }
        } catch (_: Exception) {
            fileManager.removeItemAtPath(path, null)
            null
        }
    }
}
