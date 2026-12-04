package com.example.template.core.testutils

import com.example.template.core.testutils.assertions.assertDoesNotContain
import com.example.template.core.testutils.assertions.assertEmpty
import com.example.template.core.testutils.assertions.assertNotEmpty
import com.example.template.core.testutils.assertions.assertSameElements
import com.example.template.core.testutils.assertions.assertSize
import com.example.template.core.testutils.assertions.firstOrFail
import com.example.template.core.testutils.assertions.lastOrFail
import com.example.template.core.testutils.assertions.singleOrFail
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CollectionAssertionsTest {

    // ── The verdicts must be exactly the ones the inlined assertions had ────────────────────────

    @Test
    fun `assertEmpty passes on every empty shape and fails on every non-empty one`() {
        assertEmpty(emptyList<Int>())
        assertEmpty(emptySet<Int>())
        assertEmpty(emptyMap<String, Int>())
        assertEmpty("")

        assertFailsWith<AssertionError> { assertEmpty(listOf(1)) }
        assertFailsWith<AssertionError> { assertEmpty(mapOf("a" to 1)) }
        assertFailsWith<AssertionError> { assertEmpty("x") }
    }

    @Test
    fun `assertNotEmpty passes on every non-empty shape and fails on every empty one`() {
        assertNotEmpty(listOf(1))
        assertNotEmpty(mapOf("a" to 1))
        assertNotEmpty("x")

        assertFailsWith<AssertionError> { assertNotEmpty(emptyList<Int>()) }
        assertFailsWith<AssertionError> { assertNotEmpty(emptyMap<String, Int>()) }
        assertFailsWith<AssertionError> { assertNotEmpty("") }
    }

    @Test
    fun `assertSize compares the size and nothing else`() {
        assertSize(0, emptyList<Int>())
        assertSize(2, listOf(1, 2))
        assertSize(1, mapOf("a" to 1))
        assertSize(3, arrayOf("a", "b", "c"))

        assertFailsWith<AssertionError> { assertSize(1, listOf(1, 2)) }
        assertFailsWith<AssertionError> { assertSize(1, emptyMap<String, Int>()) }
    }

    // ── The messages are the reason these exist ─────────────────────────────────────────────────

    @Test
    fun `a failed assertEmpty prints the subject the count and the elements`() {
        val failure: AssertionError = assertFailsWith {
            assertEmpty(listOf("ERROR", "WARNING"), subject = "haptic events")
        }

        val message: String = failure.message.orEmpty()
        assertContains(message, "haptic events: ")
        assertContains(message, "had 2 element(s)")
        assertContains(message, "[ERROR, WARNING]")
    }

    @Test
    fun `a failed assertSize prints what the elements actually were`() {
        val failure: AssertionError = assertFailsWith {
            assertSize(1, listOf("a", "b", "c"), subject = "outbox queue")
        }

        val message: String = failure.message.orEmpty()
        assertContains(message, "outbox queue: expected 1 element(s) but had 3")
        assertContains(message, "[a, b, c]")
    }

    @Test
    fun `a message with no subject carries no stray prefix`() {
        val failure: AssertionError = assertFailsWith { assertEmpty(listOf(1)) }

        assertEquals(true, failure.message.orEmpty().startsWith("expected to be empty"))
    }

    @Test
    fun `a long collection is truncated to twenty elements and says how many are hidden`() {
        val failure: AssertionError = assertFailsWith { assertEmpty((1..50).toList()) }

        val message: String = failure.message.orEmpty()
        assertContains(message, "had 50 element(s)")
        assertContains(message, "and 30 more")
        assertEquals(false, message.contains("21,"), "the 21st element must not be printed")
    }

    @Test
    fun `an enormous element is cut to exactly the element limit`() {
        val huge = "x".repeat(5_000)

        val failure: AssertionError = assertFailsWith { assertEmpty(listOf(huge)) }

        // The exact cut, not merely "short enough": a message trimmed at 2,000 rather than 200 would
        // satisfy a length bound and still be a wall of text.
        val rendered: String = failure.message.orEmpty().substringAfter("[").substringBefore("]")
        assertEquals(200, rendered.count { it == 'x' }, "an element was not cut at MAX_ELEMENT_CHARS")
        assertEquals(true, rendered.endsWith("…"), "a cut element must say that it was cut")
    }

    // ── singleOrFail / firstOrFail / lastOrFail ─────────────────────────────────────────────────

    @Test
    fun `singleOrFail returns the element when there is exactly one`() {
        assertEquals("only", listOf("only").singleOrFail())
    }

    @Test
    fun `singleOrFail fails with the count and the elements when there is not exactly one`() {
        val none: AssertionError = assertFailsWith { emptyList<String>().singleOrFail("captured requests") }
        assertContains(none.message.orEmpty(), "captured requests: expected exactly one element but had 0")

        val many: AssertionError = assertFailsWith { listOf("GET /a", "GET /b").singleOrFail() }
        assertContains(many.message.orEmpty(), "but had 2")
        assertContains(many.message.orEmpty(), "[GET /a, GET /b]")
    }

    @Test
    fun `firstOrFail and lastOrFail return the ends and fail with a named message when empty`() {
        assertEquals(1, listOf(1, 2, 3).firstOrFail())
        assertEquals(3, listOf(1, 2, 3).lastOrFail())

        val first: AssertionError = assertFailsWith { emptyList<Int>().firstOrFail("events") }
        assertContains(first.message.orEmpty(), "events: expected at least one element but was empty")
        assertFailsWith<AssertionError> { emptyList<Int>().lastOrFail() }
    }

    // ── assertDoesNotContain / assertSameElements ───────────────────────────────────────────────

    @Test
    fun `assertDoesNotContain passes when absent and fails naming the element when present`() {
        assertDoesNotContain(listOf("a", "b"), "c")

        val failure: AssertionError = assertFailsWith {
            assertDoesNotContain(listOf("a", "b"), "b", subject = "emitted events")
        }
        assertContains(failure.message.orEmpty(), "emitted events: must not contain b")
    }

    @Test
    fun `assertSameElements ignores order`() {
        assertSameElements(setOf(1, 2, 3), listOf(3, 1, 2))
    }

    @Test
    fun `assertSameElements ignores duplicates in the actual side exactly as a toSet comparison does`() {
        // Deliberately preserved: a multiset comparison would be a stronger assertion than the
        // sites being replaced make, and strengthening is the owner's call, not this helper's.
        assertSameElements(setOf(1, 2), listOf(1, 1, 2, 2, 2))
    }

    @Test
    fun `a failed assertSameElements names what is missing and what is unexpected`() {
        val failure: AssertionError = assertFailsWith {
            assertSameElements(setOf("fajr", "isha"), listOf("fajr", "maghrib"), subject = "scheduled adhans")
        }

        val message: String = failure.message.orEmpty()
        assertContains(message, "scheduled adhans: ")
        assertContains(message, "missing: [isha]")
        assertContains(message, "unexpected: [maghrib]")
        assertContains(message, "(expected 2, actual 2)")
    }
}
