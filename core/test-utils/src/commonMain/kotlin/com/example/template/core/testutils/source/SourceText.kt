package com.example.template.core.testutils.source

/**
 * The text with every `\r\n` turned into `\n`, which is what a Windows checkout with `core.autocrlf=true` needs undone.
 * A lone `\r` (old Mac line ends) and a byte-order mark are not handled: no source file of this repository has either.
 */
internal fun String.normaliseLineEndings(): String = replace("\r\n", "\n")

/** A one-character literal is three characters wide: the quote, the character, the closing quote. */
private const val CHAR_LITERAL_LENGTH: Int = 3

/**
 * Source text as a source guard must read it: comments removed, so a guarded word appearing in prose
 * neither trips a guard nor satisfies one.
 *
 * String-literal aware. That is the difference between this and the twenty naive
 * `substringBefore("//")` strippers scattered through the suite, and it is not cosmetic: the slashes
 * in a URL or in a wildcard MIME pattern are not a comment opener, and a stripper that thinks
 * they are truncates the very line a guard is about to check — then reports that the code is fine.
 * Escapes and one-character literals (`'"'`) are honoured for the same reason.
 *
 * In `commonMain`, not beside [repoRoot]: reading the file needs a filesystem, but stripping its text
 * does not, and an iOS test that already has the text should not need a JVM to clean it.
 */
fun withoutKotlinComments(rawSource: String): String {
    val source: String = rawSource.normaliseLineEndings()
    val out = StringBuilder(source.length)
    var index = 0
    var inString = false
    while (index < source.length) {
        val char: Char = source[index]
        val next: Char? = source.getOrNull(index + 1)
        when {
            inString -> {
                out.append(char)
                if (char == '\\' && next != null) {
                    out.append(next)
                    index++
                } else if (char == '"') {
                    inString = false
                }
            }

            char == '\'' && next != null && source.getOrNull(index + CHAR_LITERAL_LENGTH - 1) == '\'' -> {
                out.append(source, index, index + CHAR_LITERAL_LENGTH) // a one-char literal, '"' included
                index += CHAR_LITERAL_LENGTH - 1
            }

            char == '"' -> {
                inString = true
                out.append(char)
            }

            char == '/' && next == '/' -> {
                while (index < source.length && source[index] != '\n') index++
                continue
            }

            char == '/' && next == '*' -> {
                val end: Int = source.indexOf("*/", index + 2)
                index = if (end < 0) source.length else end + 2
                continue
            }

            else -> out.append(char)
        }
        index++
    }
    return out.toString()
}

/**
 * The body of the declaration that starts at [marker], up to the first line that closes a member at
 * four spaces of indent.
 *
 * Fails when [marker] is absent rather than returning the whole file: `substringAfter` on a missing
 * marker hands back everything, and a guard then checks the entire source and passes — which is the
 * failure mode a guard exists to prevent.
 */
fun String.memberBody(marker: String): String {
    return normaliseLineEndings().memberBodyOfNormalised(marker)
}

private fun String.memberBodyOfNormalised(marker: String): String {
    require(marker in this) { "\"$marker\" is not in the source — the guard would check the whole file" }
    val afterMarker: String = substringAfter(marker)
    // The terminator is checked for the same reason the marker is. `substringBefore` on a missing
    // terminator hands back everything that follows it, so a declaration formatted at any other
    // indent — a top-level function, a member of a nested object — would silently give the guard the
    // rest of the file, and the guard would then pass on text belonging to another declaration.
    require(MEMBER_END in afterMarker) {
        "no line closing a member at four spaces of indent follows \"$marker\", so the guard would " +
            "check the rest of the file. Use braceBody() for a declaration indented some other way."
    }
    return afterMarker.substringBefore(MEMBER_END)
}

/** A line closing a member of a class: a brace at four spaces of indent, alone on its line. */
private const val MEMBER_END: String = "\n    }\n"

/**
 * The brace-balanced body of the declaration whose header is [signature] — the first `{` after it, up
 * to its matching `}`.
 *
 * The counterpart of [memberBody] for anything that is not indented like a class member: a top-level
 * function, a nested block, a Gradle-style builder. Unlike [memberBody] it does not depend on the
 * declaration being formatted at a particular indent, which is what the six hand-written copies of
 * this each got subtly differently.
 *
 * Strip comments first ([withoutKotlinComments]) if a brace inside a comment could unbalance the count.
 */
fun braceBody(source: String, signature: String, includeBraces: Boolean = true): String =
    braceBodyOfNormalised(source.normaliseLineEndings(), signature, includeBraces)

private fun braceBodyOfNormalised(source: String, signature: String, includeBraces: Boolean): String {
    val start: Int = source.indexOf(signature)
    require(start >= 0) { "\"$signature\" not found in the source (${source.length} chars)" }
    val open: Int = source.indexOf('{', start)
    require(open >= 0) { "no opening brace after \"$signature\"" }
    val close: Int = matchingBraceIndex(source, open, signature)
    return if (includeBraces) source.substring(open, close + 1) else source.substring(open + 1, close)
}

private fun matchingBraceIndex(source: String, open: Int, signature: String): Int {
    var depth = 0
    for (index in open until source.length) {
        when (source[index]) {
            '{' -> depth++
            '}' -> if (--depth == 0) return index
        }
    }
    error("unbalanced braces after \"$signature\" — the closing brace is missing")
}
