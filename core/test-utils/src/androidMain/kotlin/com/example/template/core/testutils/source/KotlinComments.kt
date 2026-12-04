package com.example.template.core.testutils.source

/**
 * The source with every comment blanked out, leaving strings and the layout (line breaks, offsets) as they were.
 *
 * Cutting a line at its first `//` is wrong the moment a string holds one (`"https://…"`): whatever follows on the
 * line, a call included, disappears from a guard's view. This reads the way the compiler does: comment marks inside
 * a string, a raw string or a character literal start nothing, and block comments nest. Comment characters become
 * spaces, newlines stay, so an index in the result is an index in the original.
 */
fun String.withoutKotlinComments(): String {
    val out = StringBuilder(length)
    var i = 0
    while (i < length) {
        i = when {
            startsWith("//", i) -> blankLineComment(i, out)
            startsWith("/*", i) -> blankBlockComment(i, out)
            startsWith("\"\"\"", i) -> copyRawString(i, out)
            this[i] == '"' || this[i] == '\'' -> copyQuoted(i, out)
            else -> {
                out.append(this[i])
                i + 1
            }
        }
    }
    return out.toString()
}

/** Blanks the comment that starts at [from] up to the end of its line; returns where the line ends. */
private fun String.blankLineComment(from: Int, out: StringBuilder): Int {
    var i: Int = from
    while (i < length && this[i] != '\n') {
        out.append(' ')
        i++
    }
    return i
}

/** Blanks the (nesting) block comment that starts at [from]; returns the index just past it. */
private fun String.blankBlockComment(from: Int, out: StringBuilder): Int {
    var depth = 0
    var i: Int = from
    while (i < length) {
        val step: Int = if (startsWith("/*", i) || startsWith("*/", i)) 2 else 1
        when {
            startsWith("/*", i) -> depth++
            startsWith("*/", i) -> depth--
        }
        repeat(step) { offset -> out.append(if (this[i + offset] == '\n') '\n' else ' ') }
        i += step
        if (depth == 0) break
    }
    return i
}

/** Copies the raw string that starts at [from] as it is; returns the index just past it. */
private fun String.copyRawString(from: Int, out: StringBuilder): Int {
    val end: Int = indexOf("\"\"\"", from + 3).let { found -> if (found < 0) length else found + 3 }
    out.append(this, from, end)
    return end
}

/** Copies the string or character literal that starts at [from] as it is; returns the index just past it. */
private fun String.copyQuoted(from: Int, out: StringBuilder): Int {
    val quote: Char = this[from]
    var i: Int = from + 1
    // A backslash takes the next character with it; a quote after it does not close the literal.
    while (i < length && this[i] != quote) i += if (this[i] == '\\') 2 else 1
    i = minOf(i + 1, length)
    out.append(this, from, i)
    return i
}
