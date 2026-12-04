package com.example.template.core.testutils

import androidx.compose.ui.unit.dp
import com.example.template.core.testutils.assertions.assertAll
import com.example.template.core.testutils.assertions.assertAny
import com.example.template.core.testutils.assertions.assertContainsInstance
import com.example.template.core.testutils.assertions.assertDoesNotContain
import com.example.template.core.testutils.assertions.assertIsInstance
import com.example.template.core.testutils.assertions.assertNoInstance
import com.example.template.core.testutils.assertions.assertNone
import com.example.template.core.testutils.assertions.assertSorted
import com.example.template.core.testutils.assertions.assertSortedBy
import com.example.template.core.testutils.assertions.assertSortedDescending
import com.example.template.core.testutils.assertions.assertSourceContains
import com.example.template.core.testutils.assertions.assertSourceDoesNotContain
import com.example.template.core.testutils.assertions.assertWithin
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private sealed interface Outcome {
    data class Retry(val after: Int) : Outcome
    data class Drop(val reason: String) : Outcome
}

class PredicateAndOrderAssertionsTest {

    // ── assertIsInstance ────────────────────────────────────────────────────────────────────────

    @Test
    fun `assertIsInstance returns the value as the asserted type`() {
        val outcome: Outcome = Outcome.Retry(after = 3)

        val retry: Outcome.Retry = assertIsInstance(outcome)

        assertEquals(3, retry.after)
    }

    @Test
    fun `assertIsInstance smart-casts its argument afterwards`() {
        val outcome: Outcome = Outcome.Drop(reason = "HTTP 404")

        assertIsInstance<Outcome.Drop>(outcome)

        // Compiles only because the helper carries the same contract the stdlib assertion does.
        assertEquals("HTTP 404", outcome.reason)
    }

    @Test
    fun `a failed assertIsInstance prints the payload not just the two class names`() {
        val failure: AssertionError = assertFailsWith {
            assertIsInstance<Outcome.Retry>(Outcome.Drop(reason = "HTTP 404 Not Found"))
        }

        val message: String = failure.message.orEmpty()
        assertContains(message, "expected <Retry> but was <Drop>")
        assertContains(message, "HTTP 404 Not Found")
    }

    @Test
    fun `assertIsInstance reports null without throwing on the null itself`() {
        val failure: AssertionError = assertFailsWith { assertIsInstance<String>(null) }

        assertContains(failure.message.orEmpty(), "but was <null>")
    }

    @Test
    fun `assertIsInstance accepts null when the asserted type is nullable`() {
        val value: String? = assertIsInstance<String?>(null)

        assertEquals(null, value)
    }

    // ── assertAll / assertAny / assertNone ──────────────────────────────────────────────────────

    @Test
    fun `assertAll passes when every element matches and names the ones that do not`() {
        assertAll(listOf(2, 4, 6)) { it % 2 == 0 }

        val failure: AssertionError = assertFailsWith {
            assertAll(listOf(2, 3, 4, 5, 6), subject = "even counts") { it % 2 == 0 }
        }
        val message: String = failure.message.orEmpty()
        assertContains(message, "even counts: 2 of 5 element(s) did not match")
        assertContains(message, "[3, 5]")
    }

    @Test
    fun `assertAll on an empty collection passes exactly as the all-brace sites it replaces do`() {
        // Preserved on purpose. Requiring non-empty would turn a test that currently cannot fail
        // into one that can — a change of verdict, which belongs to the owner and not to a helper.
        assertAll(emptyList<Int>()) { false }
    }

    @Test
    fun `assertAny passes on one match and on failure prints the elements it searched`() {
        assertAny(listOf(1, 2, 3)) { it > 2 }

        val failure: AssertionError = assertFailsWith {
            assertAny(listOf(1, 2), subject = "retries") { it > 5 }
        }
        assertContains(failure.message.orEmpty(), "retries: no element of 2 matched")
        assertContains(failure.message.orEmpty(), "[1, 2]")
    }

    @Test
    fun `assertNone passes on no match and on failure prints both the offenders and the whole list`() {
        assertNone(listOf("associate", "bond")) { it.startsWith("pair") }

        val failure: AssertionError = assertFailsWith {
            assertNone(listOf("associate", "createBond(AA:BB)"), subject = "io calls") {
                it.startsWith("createBond")
            }
        }
        val message: String = failure.message.orEmpty()
        assertContains(message, "io calls: expected none of 2 element(s) to match, but 1 did")
        assertContains(message, "[createBond(AA:BB)]")
        assertContains(message, "all elements:")
    }

    @Test
    fun `assertAny and assertNone treat an empty collection the way any and none do`() {
        assertNone(emptyList<Int>()) { true }
        assertFailsWith<AssertionError> { assertAny(emptyList<Int>()) { true } }
    }

    // ── assertContainsInstance / assertNoInstance ───────────────────────────────────────────────

    @Test
    fun `assertContainsInstance returns the first matching element`() {
        val events: List<Outcome> = listOf(Outcome.Drop("a"), Outcome.Retry(1), Outcome.Retry(2))

        val retry: Outcome.Retry = assertContainsInstance(events)

        assertEquals(1, retry.after)
    }

    @Test
    fun `assertContainsInstance fails naming the type and the elements searched`() {
        val failure: AssertionError = assertFailsWith {
            assertContainsInstance<Outcome.Retry>(listOf(Outcome.Drop("a")), subject = "events")
        }

        assertContains(failure.message.orEmpty(), "events: expected an element of type <Retry>")
    }

    @Test
    fun `assertNoInstance says where the offender was`() {
        assertNoInstance<Outcome.Retry>(listOf(Outcome.Drop("a")))

        val failure: AssertionError = assertFailsWith {
            assertNoInstance<Outcome.Retry>(listOf(Outcome.Drop("a"), Outcome.Retry(1)), subject = "events")
        }
        assertContains(failure.message.orEmpty(), "events: found Retry at index 1")
    }

    // ── Order ───────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `assertSorted accepts an ordered list including one with equal neighbours`() {
        assertSorted(listOf(1, 2, 2, 3))
        assertSorted(emptyList<Int>())
        assertSorted(listOf(1))
    }

    @Test
    fun `a failed assertSorted names the index and the pair that is out of order`() {
        val failure: AssertionError = assertFailsWith {
            assertSorted(listOf(0.0, 48.0, 96.0, 120.0, 96.0), subject = "button offsets")
        }

        val message: String = failure.message.orEmpty()
        assertContains(message, "button offsets: out of order at index 3")
        // The pair named must be the one actually out of order. The first index at which the list
        // differs from its sorted copy is 3, whose neighbours are 96 then 120 — ascending, and not
        // the problem. The pair a reader needs is 120 then 96.
        assertContains(message, "(120.0 then 96.0)")
    }

    @Test
    fun `assertSortedDescending and assertSortedBy check the order they name`() {
        assertSortedDescending(listOf(3, 2, 1))
        assertSortedBy(listOf("bb", "aaa", "cccc")) { it.length }

        assertFailsWith<AssertionError> { assertSortedDescending(listOf(1, 2)) }
        assertFailsWith<AssertionError> { assertSortedBy(listOf("aaa", "bb")) { it.length } }
    }

    // ── Tolerance ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `assertWithin accepts a difference exactly equal to the tolerance`() {
        // `<=`, not `<` — the boundary is inclusive at every existing site.
        assertWithin(expected = 10, actual = 12, tolerance = 2, subject = "count")
        assertWithin(expected = 10L, actual = 8L, tolerance = 2L, subject = "millis")
        assertWithin(expected = 1.0f, actual = 1.5f, tolerance = 0.5f, subject = "ratio")
        assertWithin(expected = 1.0, actual = 0.5, tolerance = 0.5, subject = "ratio")
        assertWithin(expected = 24.dp, actual = 25.dp, subject = "zone x")
    }

    @Test
    fun `assertWithin rejects a difference one step past the tolerance and says by how much`() {
        val failure: AssertionError = assertFailsWith {
            assertWithin(expected = 24.0f, actual = 26.5f, tolerance = 1.0f, subject = "zone x")
        }

        assertContains(failure.message.orEmpty(), "zone x: expected 24.0 ± 1.0 but was 26.5 (off by 2.5)")
    }

    @Test
    fun `assertWithin is symmetric — actual may be on either side of expected`() {
        assertWithin(expected = 100, actual = 97, tolerance = 3, subject = "left")
        assertWithin(expected = 100, actual = 103, tolerance = 3, subject = "right")
        assertFailsWith<AssertionError> { assertWithin(expected = 100, actual = 104, tolerance = 3, subject = "x") }
    }

    @Test
    fun `the Dp overload defaults to one device-independent pixel`() {
        assertWithin(expected = 48.dp, actual = 48.9.dp, subject = "card height")

        assertFailsWith<AssertionError> {
            assertWithin(expected = 48.dp, actual = 50.dp, subject = "card height")
        }
    }

    // ── Text ────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `assertDoesNotContain on text shows a window around the hit not the whole haystack`() {
        val record: String = "a".repeat(200) + "\nAuthorization: Bearer ***\n" + "b".repeat(200)

        val failure: AssertionError = assertFailsWith {
            assertDoesNotContain(record, "Authorization", subject = "failure record")
        }

        val message: String = failure.message.orEmpty()
        assertContains(message, "failure record: must not contain \"Authorization\"")
        assertContains(message, "at offset 201")
        // Exactly thirty characters either side of the hit, rather than merely "not the whole thing".
        // Newlines are rendered as a two-character escape, so the window is un-escaped before the
        // count — otherwise the assertion measures the rendering rather than the window.
        val window: String = message.substringAfter("at offset 201: \"").substringBeforeLast("\"")
        val before: String = window.substringBefore("Authorization").replace("\\n", "\n")
        val after: String = window.substringAfter("Authorization").replace("\\n", "\n")
        assertEquals(30, before.trimStart('…').length, "the leading window is not 30 characters")
        assertEquals(30, after.trimEnd('…').length, "the trailing window is not 30 characters")
    }

    @Test
    fun `the source-guard assertions carry the reason the guard exists`() {
        assertSourceContains("fun onCreate() {}", "fun onCreate(", subject = "App.kt", why = "the guard reads it")

        val missing: AssertionError = assertFailsWith {
            assertSourceContains("fun other() {}", "fun onCreate(", subject = "App.kt", why = "the wiring moved")
        }
        assertContains(missing.message.orEmpty(), "App.kt (14 chars) no longer contains \"fun onCreate(\"")
        assertContains(missing.message.orEmpty(), "the wiring moved")

        assertSourceDoesNotContain("fun a() {}", "debugOnlyCall", subject = "App.kt", why = "debug only")
        val present: AssertionError = assertFailsWith {
            assertSourceDoesNotContain("x debugOnlyCall() y", "debugOnlyCall", subject = "App.kt", why = "debug only")
        }
        assertContains(present.message.orEmpty(), "App.kt contains \"debugOnlyCall\" at offset 2")
        assertContains(present.message.orEmpty(), "debug only")
    }
}
