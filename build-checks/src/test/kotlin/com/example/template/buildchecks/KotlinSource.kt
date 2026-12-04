package com.example.template.buildchecks

import java.io.File

/**
 * Replaces every comment of a Kotlin source with spaces (newlines kept), so a text search over the result sees code only
 * and positions do not move. Aware of string literals, raw strings and char literals: a string such as "image" followed by slash-star, or a URL with two slashes, does not
 * open a comment. Block comments nest, as in Kotlin.
 */
internal fun stripKotlinComments(text: String): String {
    val out = StringBuilder(text.length)
    var i = 0
    fun blank(from: Int, to: Int) {
        for (k in from until to) out.append(if (text[k] == '\n' || text[k] == '\r') text[k] else ' ')
    }
    while (i < text.length) {
        when {
            text.startsWith("\"\"\"", i) -> {
                val close = text.indexOf("\"\"\"", i + 3)
                val end = if (close < 0) text.length else close + 3
                out.append(text, i, end)
                i = end
            }
            text[i] == '"' || text[i] == '\'' -> {
                val quote = text[i]
                var j = i + 1
                while (j < text.length && text[j] != quote && text[j] != '\n') j += if (text[j] == '\\') 2 else 1
                val end = minOf(j + 1, text.length)
                out.append(text, i, end)
                i = end
            }
            text.startsWith("//", i) -> {
                val newline = text.indexOf('\n', i)
                val end = if (newline < 0) text.length else newline
                blank(i, end)
                i = end
            }
            text.startsWith("/*", i) -> {
                var depth = 1
                var j = i + 2
                while (j < text.length && depth > 0) {
                    when {
                        text.startsWith("/*", j) -> { depth++; j += 2 }
                        text.startsWith("*/", j) -> { depth--; j += 2 }
                        else -> j++
                    }
                }
                blank(i, j)
                i = j
            }
            else -> {
                out.append(text[i])
                i++
            }
        }
    }
    return out.toString()
}

/** Directories no scan descends into. */
private val SKIPPED_DIRECTORIES: Set<String> = setOf("build", "node_modules")

/**
 * Every `.kt` file of the repository under a `src` directory at any depth, outside build output and hidden
 * directories (`.git`, `.claude`, `.gradle`, ...), as (path relative to [root] with '/', file). A rule, not a
 * list of modules: a new module is covered the day it appears.
 */
internal fun kotlinSourcesUnderSrc(root: File): List<Pair<String, File>> = root.walkTopDown()
    .onEnter { directory -> directory == root || (!directory.name.startsWith(".") && directory.name !in SKIPPED_DIRECTORIES) }
    .filter { file -> file.isFile && file.extension == "kt" }
    .map { file -> file.relativeTo(root).path.replace(File.separatorChar, '/') to file }
    .filter { (path, _) -> "src" in path.split('/').dropLast(1) }
    .toList()

/** The module that holds the helpers every test uses: all its source sets (`commonMain` too) are test code. */
private val TEST_HELPER_MODULES: List<String> = listOf("core/test-utils")

/** A test source set (`src/test`, `src/<x>Test`), or any source set of [TEST_HELPER_MODULES]. [path] is relative to the root, with '/'. */
internal fun isTestSourcePath(path: String): Boolean =
    path.contains("/src/test/") || Regex("""/src/[A-Za-z]*Test/""").containsMatchIn(path) ||
        TEST_HELPER_MODULES.any { path.startsWith("$it/src/") }
