package com.example.template.core.testutils.assertions

import kotlin.test.fail

/** How much text either side of a hit a failure shows. */
private const val WINDOW: Int = 30

/**
 * Asserts [actual] does not contain [needle], and on failure shows a window around the hit rather
 * than the whole haystack.
 *
 * `kotlin.test.assertContains` embeds the entire receiver in its message. For the source-guard tests,
 * whose receiver is a six-hundred-line Kotlin file, that is twenty kilobytes of noise wrapped around
 * the one line the reader needs.
 */
fun assertDoesNotContain(actual: CharSequence, needle: CharSequence, subject: String? = null) {
    val at: Int = actual.indexOf(needle.toString())
    if (at < 0) return
    fail(
        "${subject.subjectPrefix()}must not contain \"$needle\" but does, at offset $at: " +
            "\"${actual.windowAround(at, needle.length)}\"",
    )
}

/**
 * Asserts a source file still contains the text a guard is built on, saying in [why] what breaks if
 * it does not.
 *
 * [subject] and [why] are required, not optional. A source guard fails when production code moved,
 * and the person reading that failure is usually not the person who wrote the guard: without the
 * *reason*, the cheapest way out of a red build is to delete the assertion.
 */
fun assertSourceContains(source: CharSequence, needle: CharSequence, subject: String, why: String) {
    if (source.contains(needle)) return
    fail("$subject (${source.length} chars) no longer contains \"$needle\" — $why")
}

/** The negative of [assertSourceContains]: the text must have stayed gone, and [why] says why. */
fun assertSourceDoesNotContain(source: CharSequence, needle: CharSequence, subject: String, why: String) {
    val at: Int = source.indexOf(needle.toString())
    if (at < 0) return
    fail(
        "$subject contains \"$needle\" at offset $at — $why; context: " +
            "\"${source.windowAround(at, needle.length)}\"",
    )
}

private fun CharSequence.windowAround(at: Int, length: Int): String {
    val from: Int = (at - WINDOW).coerceAtLeast(0)
    val to: Int = (at + length + WINDOW).coerceAtMost(this.length)
    val prefix: String = if (from > 0) "…" else ""
    val suffix: String = if (to < this.length) "…" else ""
    return prefix + subSequence(from, to).toString().replace("\n", "\\n") + suffix
}
