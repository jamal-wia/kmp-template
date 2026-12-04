package com.example.template.core.util

import kotlin.time.Clock

/**
 * Returns the current system time in milliseconds since the Unix epoch.
 * Uses [kotlin.time.Clock.System] for cross-platform compatibility.
 */
fun currentTimeMillis(): Long = Clock.System.now().toEpochMilliseconds()
