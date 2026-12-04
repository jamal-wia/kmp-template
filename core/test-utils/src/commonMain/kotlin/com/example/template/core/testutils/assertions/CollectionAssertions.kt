package com.example.template.core.testutils.assertions

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

// Size and emptiness.
//
// Every verdict below is computed by the same expression the hand-written assertion used —
// `x.isEmpty()`, `x.size == n`, `x.single()`. Only the message is new. That is the whole point:
// `Expected value to be true.` tells the reader nothing about which collection, or what was in it.

/** Asserts [actual] is empty, and on failure prints what was in it. */
fun assertEmpty(actual: Collection<*>, subject: String? = null) {
    assertTrue(
        actual.isEmpty(),
        "${subject.subjectPrefix()}expected to be empty but had ${actual.size} element(s): ${actual.previewElements()}",
    )
}

/** Asserts [actual] is empty, and on failure prints what was in it. */
fun assertEmpty(actual: Map<*, *>, subject: String? = null) {
    assertTrue(
        actual.isEmpty(),
        "${subject.subjectPrefix()}expected to be empty but had ${actual.size} entry/entries: " +
            actual.previewEntries(),
    )
}

/** Asserts [actual] is empty, and on failure prints what it held. */
fun assertEmpty(actual: CharSequence, subject: String? = null) {
    assertTrue(
        actual.isEmpty(),
        "${subject.subjectPrefix()}expected empty text but had ${actual.length} char(s): \"${actual.previewValue()}\"",
    )
}

/** Asserts [actual] holds at least one element. */
fun assertNotEmpty(actual: Collection<*>, subject: String? = null) {
    assertTrue(
        actual.isNotEmpty(),
        "${subject.subjectPrefix()}expected at least one element but was empty",
    )
}

/** Asserts [actual] holds at least one entry. */
fun assertNotEmpty(actual: Map<*, *>, subject: String? = null) {
    assertTrue(
        actual.isNotEmpty(),
        "${subject.subjectPrefix()}expected at least one entry but was empty",
    )
}

/** Asserts [actual] is not the empty string. */
fun assertNotEmpty(actual: CharSequence, subject: String? = null) {
    assertTrue(
        actual.isNotEmpty(),
        "${subject.subjectPrefix()}expected non-empty text but was \"\"",
    )
}

/**
 * Asserts [actual] holds exactly [expected] elements, and on failure prints them.
 *
 * `assertSize(0, x)` rather than [assertEmpty] is the right migration for an existing
 * `assertEquals(0, x.size)`: it keeps the predicate literally `size == 0`.
 */
fun assertSize(expected: Int, actual: Collection<*>, subject: String? = null) {
    assertEquals(
        expected,
        actual.size,
        "${subject.subjectPrefix()}expected $expected element(s) but had ${actual.size}: ${actual.previewElements()}",
    )
}

/** Asserts [actual] holds exactly [expected] entries, and on failure prints them. */
fun assertSize(expected: Int, actual: Map<*, *>, subject: String? = null) {
    assertEquals(
        expected,
        actual.size,
        "${subject.subjectPrefix()}expected $expected entry/entries but had ${actual.size}: ${actual.previewEntries()}",
    )
}

/** Asserts [actual] holds exactly [expected] elements, and on failure prints them. */
fun <T> assertSize(expected: Int, actual: Array<T>, subject: String? = null) {
    assertEquals(
        expected,
        actual.size,
        "${subject.subjectPrefix()}expected $expected element(s) but had ${actual.size}: " +
            actual.asList().previewElements(),
    )
}

/**
 * The one element of this collection, or a failure that says how many there were and what they were.
 *
 * Passes exactly when `single()` would return — the difference is that a failure reads
 * `captured requests: expected exactly one element but had 2: [GET /a, GET /b]` instead of
 * `IllegalArgumentException: Collection contains more than one element.`
 *
 * For a collection whose single element feeds an assertion. A `single()` inside a fake's production
 * path is not an assertion and stays as it is.
 */
fun <T> Collection<T>.singleOrFail(subject: String? = null): T {
    if (size != 1) {
        fail("${subject.subjectPrefix()}expected exactly one element but had $size: ${previewElements()}")
    }
    return first()
}

/** The first element, or a failure naming the collection instead of a bare [NoSuchElementException]. */
fun <T> List<T>.firstOrFail(subject: String? = null): T {
    if (isEmpty()) fail("${subject.subjectPrefix()}expected at least one element but was empty")
    return first()
}

/** The last element, or a failure naming the collection instead of a bare [NoSuchElementException]. */
fun <T> List<T>.lastOrFail(subject: String? = null): T {
    if (isEmpty()) fail("${subject.subjectPrefix()}expected at least one element but was empty")
    return last()
}

/**
 * Asserts [actual] does not hold [element].
 *
 * The stdlib has `assertContains` but no negative form, so every site spells it
 * `assertFalse(element in actual)` — which prints `Expected value to be false.`
 */
fun <T> assertDoesNotContain(actual: Iterable<T>, element: T, subject: String? = null) {
    assertTrue(
        element !in actual,
        "${subject.subjectPrefix()}must not contain ${element.previewValue()} but does: ${actual.previewElements()}",
    )
}

/**
 * Asserts the two hold the same elements, ignoring order **and duplicates in [actual]** — exactly what
 * `assertEquals(expected, actual.toSet())` asserts today. A multiset comparison would be a stronger
 * assertion than the sites currently make, which is a decision for the owner, not for this helper.
 *
 * Worth it where the two sides are large enough that the reader cannot diff them by eye; a set of
 * three elements reads fine through `assertEquals`.
 */
fun <T> assertSameElements(expected: Set<T>, actual: Iterable<T>, subject: String? = null) {
    val actualSet: Set<T> = actual.toSet()
    if (actualSet == expected) return
    val missing: Set<T> = expected - actualSet
    val unexpected: Set<T> = actualSet - expected
    fail(
        "${subject.subjectPrefix()}missing: ${missing.previewElements()}; " +
            "unexpected: ${unexpected.previewElements()}; " +
            "(expected ${expected.size}, actual ${actualSet.size})",
    )
}
