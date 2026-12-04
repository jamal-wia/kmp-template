package com.example.template.core.analytics

/**
 * Product analytics, behind an interface so features never name the vendor. The app binds
 * the vendor's implementation when one is configured and [NoOpAnalyticsLogger] otherwise.
 *
 * Event and parameter names follow the vendor's limits (for example `[a-zA-Z][a-zA-Z0-9_]*`, up to 40
 * characters). Never put personal data in either.
 */
interface AnalyticsLogger {
    fun logEvent(name: String, params: Map<String, String> = emptyMap())
    fun setUserId(id: String?)
    fun setUserProperty(name: String, value: String?)
}

/** The logger of a build with no analytics configured: every call is dropped. */
class NoOpAnalyticsLogger : AnalyticsLogger {
    override fun logEvent(name: String, params: Map<String, String>): Unit = Unit
    override fun setUserId(id: String?): Unit = Unit
    override fun setUserProperty(name: String, value: String?): Unit = Unit
}
