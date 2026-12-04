package com.example.template.core.session

import kotlin.test.Test
import kotlin.test.assertEquals

class SessionEpochTest {

    @Test
    fun `a new epoch has seen no session`() {
        assertEquals(0L, SessionEpoch().current)
    }

    @Test
    fun `every started session advances the epoch by exactly one`() {
        val epoch = SessionEpoch()

        epoch.sessionStarted()
        assertEquals(1L, epoch.current)

        epoch.sessionStarted()
        epoch.sessionStarted()
        assertEquals(3L, epoch.current)
    }
}
