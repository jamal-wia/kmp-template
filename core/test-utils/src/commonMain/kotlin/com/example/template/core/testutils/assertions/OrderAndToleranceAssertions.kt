package com.example.template.core.testutils.assertions

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.fail

/**
 * Asserts [actual] is in ascending order.
 *
 * The verdict is `actual.sorted() == actual`, which is what every site already writes — the first
 * out-of-order pair is found only afterwards, to explain the failure. Computing the verdict that way
 * rather than by scanning keeps equal-key and stable-order semantics byte-identical.
 */
fun <T : Comparable<T>> assertSorted(actual: List<T>, subject: String? = null) {
    if (actual.sorted() == actual) return
    fail(outOfOrderMessage(subject, actual) { a: T, b: T -> a <= b })
}

/** Asserts [actual] is in descending order. Verdict: `actual.sortedDescending() == actual`. */
fun <T : Comparable<T>> assertSortedDescending(actual: List<T>, subject: String? = null) {
    if (actual.sortedDescending() == actual) return
    fail(outOfOrderMessage(subject, actual) { a: T, b: T -> a >= b })
}

/** Asserts [actual] is ascending by [selector]. Verdict: `actual.sortedBy(selector) == actual`. */
fun <T, R : Comparable<R>> assertSortedBy(actual: List<T>, subject: String? = null, selector: (T) -> R) {
    val sorted: List<T> = actual.sortedBy(selector)
    if (sorted == actual) return
    fail(outOfOrderMessage(subject, actual.map(selector)) { a: R, b: R -> a <= b })
}

/**
 * Names the first **adjacent** pair that is in the wrong order, which is not the same as the first
 * index where the list differs from its sorted copy. For `[0, 48, 96, 120, 96]` the sorted copy first
 * differs at index 3, whose neighbours are `96` then `120` — ascending, and not the problem. The pair
 * a reader needs is `120` then `96`, at 3 and 4.
 */
private fun <T> outOfOrderMessage(subject: String?, actual: List<T>, inOrder: (T, T) -> Boolean): String {
    val at: Int = (0 until actual.lastIndex)
        .firstOrNull { index: Int -> !inOrder(actual[index], actual[index + 1]) }
        ?: 0
    val pair: String = "(${actual[at].previewValue()} then ${actual[at + 1].previewValue()})"
    return "${subject.subjectPrefix()}out of order at index $at $pair in ${actual.previewElements()}"
}

// Tolerance comparisons.
//
// `subject` is required and `tolerance` has no default: the tolerances in the suite genuinely differ
// (0.5 dp here, 1 dp there, a named constant elsewhere), and a default would let a migration change
// one silently. The verdict is `abs(expected - actual) <= tolerance` — the same expression, the same
// operand order, and `<=` rather than `<`.

/** Asserts [actual] is within [tolerance] of [expected]. */
fun assertWithin(expected: Int, actual: Int, tolerance: Int, subject: String) {
    if (abs(expected - actual) <= tolerance) return
    fail(offByMessage(subject, expected, actual, tolerance, abs(expected - actual)))
}

/** Asserts [actual] is within [tolerance] of [expected]. */
fun assertWithin(expected: Long, actual: Long, tolerance: Long, subject: String) {
    if (abs(expected - actual) <= tolerance) return
    fail(offByMessage(subject, expected, actual, tolerance, abs(expected - actual)))
}

/** Asserts [actual] is within [tolerance] of [expected]. */
fun assertWithin(expected: Float, actual: Float, tolerance: Float, subject: String) {
    if (abs(expected - actual) <= tolerance) return
    fail(offByMessage(subject, expected, actual, tolerance, abs(expected - actual)))
}

/** Asserts [actual] is within [tolerance] of [expected]. */
fun assertWithin(expected: Double, actual: Double, tolerance: Double, subject: String) {
    if (abs(expected - actual) <= tolerance) return
    fail(offByMessage(subject, expected, actual, tolerance, abs(expected - actual)))
}

/**
 * Asserts [actual] is within [tolerance] of [expected], comparing the underlying floats exactly as
 * the layout assertions in the suite do.
 *
 * The only overload with a default tolerance: one device-independent pixel is what a rounded layout
 * measurement is allowed to differ by, and unlike the numeric tolerances that value does not vary
 * per call site.
 */
fun assertWithin(expected: Dp, actual: Dp, tolerance: Dp = 1.dp, subject: String) {
    if (abs(expected.value - actual.value) <= tolerance.value) return
    fail(offByMessage(subject, expected, actual, tolerance, abs(expected.value - actual.value)))
}

private fun offByMessage(subject: String, expected: Any, actual: Any, tolerance: Any, off: Any): String =
    "$subject: expected $expected ± $tolerance but was $actual (off by $off)"
