package com.example.template.core.analytics

import io.github.jamal_wia.kmptoolkit.logging.LogLevel
import kotlin.test.Test
import kotlin.test.assertEquals

class CrashReporterLogSinkTest {

    private class RecordingReporter : CrashReporter {
        val nonFatals: MutableList<Pair<Throwable?, String>> = mutableListOf()
        val breadcrumbs: MutableList<String> = mutableListOf()
        override fun recordNonFatal(throwable: Throwable?, message: String) {
            nonFatals += throwable to message
        }

        override fun log(message: String) {
            breadcrumbs += message
        }

        override fun setUserId(id: String?): Unit = Unit
    }

    @Test
    fun `an error becomes a non-fatal report with the tag in the message`() {
        val reporter = RecordingReporter()
        val failure = IllegalStateException("boom")

        CrashReporterLogSink(reporter).log(LogLevel.ERROR, "Sync", "upload failed", failure)

        assertEquals(listOf<Pair<Throwable?, String>>(failure to "[Sync] upload failed"), reporter.nonFatals)
    }

    @Test
    fun `a warning becomes a breadcrumb`() {
        val reporter = RecordingReporter()

        CrashReporterLogSink(reporter).log(LogLevel.WARN, "Http", "retrying", null)

        assertEquals(listOf("[Http] retrying"), reporter.breadcrumbs)
        assertEquals(emptyList(), reporter.nonFatals)
    }

    @Test
    fun `debug and info are not reported`() {
        val reporter = RecordingReporter()
        val sink = CrashReporterLogSink(reporter)

        sink.log(LogLevel.DEBUG, "A", "x", null)
        sink.log(LogLevel.INFO, "A", "y", null)

        assertEquals(emptyList(), reporter.breadcrumbs)
        assertEquals(emptyList(), reporter.nonFatals)
    }
}
