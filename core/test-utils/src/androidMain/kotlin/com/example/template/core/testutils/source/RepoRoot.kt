package com.example.template.core.testutils.source

import java.io.File

/**
 * The repository checkout this test is running out of.
 *
 * Unit tests run with the *module* directory as the working directory, so the guards walk up until
 * they find the file only a checkout root has. The terminator is `settings.gradle.kts`, not a folder
 * name, for a reason that has bitten this project: the checkout is called whatever the developer
 * cloned it as, and the layout script renames it outright.
 *
 * It resolves correctly inside a git worktree too, but only because the walk stops at the *first*
 * match: a worktree lives under the main checkout, so a walk that started higher, or that looked for
 * something the worktree lacks, would sail past it and guard the main checkout's sources instead —
 * passing, and proving nothing about the branch under test. Keep the start at the working directory
 * and the terminator at `settings.gradle.kts`.
 *
 * A top-level function, and named exactly `repoRoot`: a file that still declares a private member of
 * that name keeps calling its own, so the migration is visible file by file rather than silently half
 * done.
 */
fun repoRoot(): File {
    val startedFrom: File = File("").absoluteFile
    var dir: File = startedFrom
    while (!File(dir, "settings.gradle.kts").exists()) {
        dir = dir.parentFile
            ?: error("repoRoot: no settings.gradle.kts at or above ${startedFrom.path} (the working directory)")
    }
    return dir
}

/**
 * Reads a source file by its path relative to [repoRoot], failing with that path when it is gone.
 *
 * A guard whose subject has been moved or renamed should say so. Reading a missing file through
 * `File(...).readText()` instead throws a `FileNotFoundException` carrying an absolute path that
 * depends on whose machine ran the test.
 */
fun readRepoFile(relativePath: String): String {
    val file = File(repoRoot(), relativePath)
    if (!file.isFile) error("$relativePath is gone — has the wiring moved? (looked in ${repoRoot().path})")
    return file.readSourceText()
}

/**
 * The text of a source file with line endings as `\n`, whatever the checkout wrote.
 *
 * A Windows checkout with `core.autocrlf=true` turns every `\n` of a tracked file into `\r\n`, and a guard
 * that looks for a closing brace "alone on its line" or a multi-line literal then finds nothing and fails
 * (or, worse, scans the rest of the file). Every guard that reads a repository file reads it through this.
 */
fun File.readSourceText(): String = readText(Charsets.UTF_8).normaliseLineEndings()

/**
 * Every `.kt` file under the given repo-relative [roots], skipping any directory named in [skipDirs].
 *
 * Each root must exist **and contain at least one Kotlin file**. That check is the point of the
 * helper rather than a nicety: a guard that sweeps a directory which has since been renamed finds
 * nothing to object to and passes, so the day the code moves is the day the guard stops guarding and
 * says nothing.
 *
 * [ALWAYS_SKIPPED] is skipped whatever [skipDirs] says. `build` keeps generated sources out of a
 * guard that is asking about hand-written ones, and `.claude` keeps out the git worktrees that live
 * inside this checkout — each of which is a whole second copy of the repository on another branch,
 * so a sweep that entered one would report findings from code nobody is working on.
 */
fun kotlinFilesUnder(vararg roots: String, skipDirs: Set<String> = emptySet()): List<File> {
    val skipped: Set<String> = ALWAYS_SKIPPED + skipDirs
    val root: File = repoRoot()
    return roots.flatMap { relative: String ->
        val dir = File(root, relative)
        require(dir.isDirectory) { "$relative is not a directory under ${root.path} — has it been renamed?" }
        val found: List<File> = dir.walkTopDown()
            .onEnter { candidate: File -> candidate.name !in skipped }
            .filter { candidate: File -> candidate.isFile && candidate.extension == "kt" }
            .toList()
        require(found.isNotEmpty()) { "$relative holds no .kt files — this guard would pass vacuously" }
        found
    }
}

/**
 * The one file named [name] under the given repo-relative [roots].
 *
 * Fails when there is none, and when there is more than one — a guard that silently picked the first
 * of two same-named files would check whichever the filesystem happened to list first.
 */
fun sourceNamed(name: String, vararg roots: String): File {
    val matches: List<File> = kotlinFilesUnder(*roots).filter { file: File -> file.name == name }
    return when (matches.size) {
        1 -> matches.single()
        0 -> error("no file named $name under ${roots.joinToString()}")
        else -> error("$name is ambiguous under ${roots.joinToString()}: ${matches.joinToString { it.path }}")
    }
}

/**
 * Directories no source guard wants to walk into, skipped in addition to whatever the caller names.
 * Every hand-written copy of this walk skips them, and forgetting one is silent: the guard simply
 * starts reporting findings from generated code, or from another branch's worktree.
 */
private val ALWAYS_SKIPPED: Set<String> = setOf("build", ".git", ".claude", ".gradle", ".kotlin")

/**
 * The text from the first [from] up to the next [to] (not included), failing when either marker is missing.
 *
 * `substringAfter` / `substringBefore` hand back the WHOLE string when their delimiter is absent, so a guard that
 * slices a function out of a file by them keeps counting over the entire file once the function is renamed or moved,
 * and its assertions can go on passing while guarding nothing. A guard slices through this instead.
 */
fun String.sliceBetween(from: String, to: String): String {
    val start: Int = indexOf(from)
    check(start >= 0) { "marker not found: $from — has the code the guard inspects been renamed or moved?" }
    val end: Int = indexOf(to, start + from.length)
    check(end >= 0) { "marker not found after '$from': $to — has the code the guard inspects been renamed or moved?" }
    return substring(start, end)
}

/** The text from the first [from] to the end, failing when the marker is missing (see [sliceBetween]). */
fun String.sliceFrom(from: String): String {
    val start: Int = indexOf(from)
    check(start >= 0) { "marker not found: $from — has the code the guard inspects been renamed or moved?" }
    return substring(start)
}
