package com.example.template.core.analytics

import com.example.template.core.session.SessionCleaner

/** Detaches analytics and crash reports from the user who signed out. */
class AnalyticsSessionCleaner(
    private val analytics: AnalyticsLogger,
    private val crashReporter: CrashReporter,
) : SessionCleaner {
    override suspend fun clean() {
        analytics.setUserId(null)
        crashReporter.setUserId(null)
    }
}
