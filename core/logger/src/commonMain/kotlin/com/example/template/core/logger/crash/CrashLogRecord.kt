package com.example.template.core.logger.crash

import kotlinx.serialization.Serializable

@Serializable
data class CrashLogRecord(
    val tag: String,
    val message: String,
    val details: String? = null,
    val level: String,
    val timestampMs: Long,
)
