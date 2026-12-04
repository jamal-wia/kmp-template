package com.example.template.core.push

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PushEventBusTest {

    @Test
    fun `a push emitted before anyone collects is still delivered`() = runTest {
        val bus = PushEventBus()
        val message = PushMessage(data = mapOf("type" to "sample"), wasTapped = true)

        bus.emit(message)

        assertEquals(message, bus.messages.first())
    }
}
