package com.example.template.core.testutils.assertions

/**
 * How a failed assertion in this package renders the value that failed.
 *
 * Every helper here computes its verdict from the exact expression the hand-written assertion used,
 * and only then builds a message. These limits bound what that message may cost: a failing
 * `List<GlyphModel>` must not print forty thousand characters, and neither must a source-guard
 * assertion over a six-hundred-line file — a report nobody scrolls to the end of hides the failure as
 * effectively as no report at all.
 */
internal object Preview {
    /** At most this many elements of a collection are shown. */
    const val MAX_ELEMENTS: Int = 20

    /** Each element's `toString()` is cut to this many characters. */
    const val MAX_ELEMENT_CHARS: Int = 200

    /** The whole rendered preview is cut to this many characters. */
    const val MAX_TOTAL_CHARS: Int = 2_000
}

private const val ELLIPSIS: String = "…"

// These four are `@PublishedApi internal`: the assertion helpers that call them are public `inline`
// functions, so the bytecode they generate at a call site has to be able to reach them. They are not
// part of this module's intended surface — call the assertions, not these.

@PublishedApi
internal fun Any?.previewValue(): String = renderElement(this)

@PublishedApi
internal fun Iterable<*>.previewElements(): String {
    val shown: List<String> = take(Preview.MAX_ELEMENTS).map { element: Any? -> renderElement(element) }
    val hidden: Int = count() - shown.size
    val body: String = shown.joinToString(", ")
    val suffix: String = if (hidden > 0) ", $ELLIPSIS and $hidden more" else ""
    return "[$body$suffix]".cutTo(Preview.MAX_TOTAL_CHARS)
}

@PublishedApi
internal fun Map<*, *>.previewEntries(): String {
    val shown: List<String> = entries.take(Preview.MAX_ELEMENTS)
        .map { entry: Map.Entry<Any?, Any?> -> "${renderElement(entry.key)}=${renderElement(entry.value)}" }
    val hidden: Int = size - shown.size
    val suffix: String = if (hidden > 0) ", $ELLIPSIS and $hidden more" else ""
    return "{${shown.joinToString(", ")}$suffix}".cutTo(Preview.MAX_TOTAL_CHARS)
}

/**
 * The `subject: ` prefix a helper puts in front of its message, or nothing when the caller named no
 * subject. Callers pass the noun the assertion is about — "outbox queue", "captured requests" — so
 * the first line of a failure says which of the five collections in the test it is talking about.
 */
@PublishedApi
internal fun String?.subjectPrefix(): String = if (this == null) "" else "$this: "

private fun renderElement(value: Any?): String = value.toString().cutTo(Preview.MAX_ELEMENT_CHARS)

private fun String.cutTo(limit: Int): String = if (length <= limit) this else take(limit) + ELLIPSIS
