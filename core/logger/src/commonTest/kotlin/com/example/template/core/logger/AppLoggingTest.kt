package com.example.template.core.logger

import io.github.jamal_wia.kmptoolkit.logging.LogLevel
import kotlin.test.Test
import kotlin.test.assertEquals

class AppLoggingTest {

    @Test
    fun `debug builds log everything`() {
        assertEquals(LogLevel.VERBOSE, minLevelFor(isDebugBuild = true))
    }

    @Test
    fun `release builds log warnings and errors only`() {
        assertEquals(LogLevel.WARN, minLevelFor(isDebugBuild = false))
    }
}
