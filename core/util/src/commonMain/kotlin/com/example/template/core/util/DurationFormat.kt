package com.example.template.core.util

/**
 * Formats a duration given in seconds as a `mm:ss` string.
 *
 * Examples: 0 → "00:00", 65 → "01:05", 300 → "05:00".
 */
fun formatSecondsToMinutesSeconds(seconds: Long): String {
    val m: Long = seconds / 60
    val s: Long = seconds % 60
    return "${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
}
