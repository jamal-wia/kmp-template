package com.example.template.buildchecks

/**
 * One family of low-level synchronisation primitives that production code uses only with a written proof (see
 * [syncUsesIn]). Thread-safe collections (`ConcurrentHashMap`, `CopyOnWrite*`) are deliberately NOT here: they are
 * data structures, not hand-written synchronisation. Kotlin's own coroutine tools (`Mutex`, `Semaphore`,
 * `kotlinx.coroutines.sync.withLock`) are not low level either.
 */
internal enum class SyncPrimitive(val id: String, val pattern: Regex) {
    /** `@Volatile`, `@kotlin.concurrent.Volatile`, `@kotlin.jvm.Volatile` and their imports. */
    VOLATILE("Volatile", Regex("""\bVolatile\b""")),

    /** `Atomic*` types (JVM, `kotlin.concurrent`, Kotlin/Native), atomicfu, and an import of the packages that hold them. */
    ATOMIC(
        "Atomic",
        Regex(
            """\b(?:(?:Freezable)?Atomic(?:Int|Long|Boolean|Reference|Integer|NativePtr)\w*|""" +
                """java\.util\.concurrent\.atomic|kotlin\.concurrent\.atomics|kotlinx\.atomicfu)\b""",
        ),
    ),

    /** `@Synchronized`, `synchronized(...)` and `Collections.synchronizedXxx`. */
    SYNCHRONIZED(
        "Synchronized",
        Regex("""\b[Ss]ynchronized\b|\bsynchronized(?:List|Map|Set|Collection|SortedMap|SortedSet)\b"""),
    ),

    /**
     * Blocking locks and latches: `java.util.concurrent` (locks, latches, `Semaphore`, `Phaser`, `Exchanger`, the
     * wildcard import), `kotlin.concurrent.withLock`, atomicfu locks, and the Apple equivalents `NSLock`,
     * `NSRecursiveLock`, `NSCondition(Lock)`, `dispatch_semaphore_*`, `pthread_mutex_*` and kin, `os_unfair_lock`,
     * `objc_sync_*`.
     */
    LOCK(
        "Lock",
        Regex(
            """\b(?:ReentrantLock|ReentrantReadWriteLock|StampedLock|LockSupport|CountDownLatch|CyclicBarrier|""" +
                """java\.util\.concurrent\.(?:locks|Semaphore|Phaser|Exchanger|\*)|""" +
                """kotlin\.concurrent\.(?:withLock|read|write)|kotlinx\.atomicfu\.locks|""" +
                """NS(?:Recursive)?Lock|NSCondition(?:Lock)?|dispatch_semaphore\w*|pthread_(?:mutex|cond|rwlock|spin)\w*|""" +
                """os_unfair_lock\w*|OSSpinLock\w*|objc_sync_\w+)(?!\w)""",
        ),
    ),

    /** `SynchronizedObject` (atomicfu, kotlinx.coroutines internals). */
    SYNCHRONIZED_OBJECT("SynchronizedObject", Regex("""\bSynchronizedObject\b""")),
}

/**
 * The source with every comment AND every string or character literal blanked to spaces (newlines kept, so positions
 * do not move). A KDoc that says "do not use @Volatile" and a message that spells `synchronized` are text, not a use.
 * Reads the way the compiler does: comment marks inside a string start nothing, block comments nest, a raw string
 * runs to its closing triple quote, a backslash takes the next character of a quoted literal. An unterminated quoted
 * literal ends at its line so one stray quote cannot hide the rest of the file.
 *
 * Known limit, accepted: the code inside a `${...}` template is not parsed. Without quotes in it, it is blanked with
 * the string; with quotes in it, the inner literals toggle the state, so their text shows as code. A banned use inside
 * a template is not realistic, and no desync crosses the end of the outer literal.
 */
internal fun stripCommentsAndStrings(text: String): String {
    val out = StringBuilder(text.length)
    fun blank(from: Int, to: Int) {
        for (k in from until to) out.append(if (text[k] == '\n' || text[k] == '\r') text[k] else ' ')
    }
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("\"\"\"", i) -> {
                val close: Int = text.indexOf("\"\"\"", i + 3)
                val end: Int = if (close < 0) text.length else close + 3
                blank(i, end)
                i = end
            }
            text[i] == '"' || text[i] == '\'' -> {
                val quote: Char = text[i]
                var j: Int = i + 1
                while (j < text.length && text[j] != quote && text[j] != '\n') j += if (text[j] == '\\') 2 else 1
                val end: Int = minOf(j + 1, text.length)
                blank(i, end)
                i = end
            }
            text.startsWith("//", i) -> {
                val newline: Int = text.indexOf('\n', i)
                val end: Int = if (newline < 0) text.length else newline
                blank(i, end)
                i = end
            }
            text.startsWith("/*", i) -> {
                var depth = 1
                var j: Int = i + 2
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

/** The primitive families that a Kotlin source uses in code (comments and string literals do not count). */
internal fun syncPrimitivesIn(text: String): Set<SyncPrimitive> {
    val code: String = stripCommentsAndStrings(text)
    return SyncPrimitive.entries.filterTo(linkedSetOf()) { primitive -> primitive.pattern.containsMatchIn(code) }
}

private val EXCLUDED_MODULES: List<String> = listOf(
    // The test infrastructure: it exists to drive threads and clocks, and its own guards are tests of tests.
    "core/test-utils/",
    // Build tooling: this module holds the guards, `detekt-rules` runs inside the build. Neither ships in an app.
    "build-checks/",
    "detekt-rules/", // feature:custom-detekt-rules:line
    // The com.android.test module that drives the app for baseline profiles, and the screenshot renderer: neither is
    // shipped, neither is production code.
    "baselineprofile/",
    "tools/",
)

/** Source-set directory names that are test code: `test`, `commonTest`, `iosTest`, `androidUnitTest`, ... */
private fun isTestSourceSet(name: String): Boolean = name == "test" || name.endsWith("Test")

/**
 * Whether [path] (relative to the repository root, with '/') is a production Kotlin source: under some `src/<set>/`
 * where `<set>` is not a test source set, in a module that is not in [EXCLUDED_MODULES]. Build output and hidden
 * directories (`.claude`, `.git`) are already kept out by [kotlinSourcesUnderSrc].
 */
internal fun isProductionSourcePath(path: String): Boolean {
    if (EXCLUDED_MODULES.any { path.startsWith(it) }) return false
    val parts: List<String> = path.split('/')
    val src: Int = parts.indexOf("src")
    if (src < 0 || src + 1 >= parts.size - 1) return false
    return !isTestSourceSet(parts[src + 1])
}

/**
 * The few reasons a production use of low-level synchronisation can have. [proofNeeded] says what the proof after the
 * tag has to establish for that reason; the guard cannot check the truth of it, the reviewer does.
 */
internal enum class SyncReason(val proofNeeded: String) {
    CALLBACK(
        "a platform or library callback arrives on a thread outside coroutines: name the callback, its thread and " +
            "the other thread that reads or writes the member",
    ),
    NON_SUSPENDING(
        "the API contract is not suspend and cannot become one: name the interface or platform entry point that " +
            "forces the synchronous signature, and who calls it from which threads",
    ),
    PRIMITIVE(
        "the member IS the implementation of a higher-level primitive (claim once, latch, gate): say which one, " +
            "so that the callers never touch the low-level tool themselves",
    ),
    ONCE(
        "one-time initialisation or a once-only claim: name the callers that race for it and what must happen " +
            "exactly once",
    ),
    ;

    companion object {
        val IDS: String = entries.joinToString("|") { it.name }
    }
}

/** The tag: `sync: <REASON> — <proof>`, the em dash with a space on each side. */
private val SYNC_TAG: Regex = Regex("sync: (${SyncReason.IDS}) — (\\S.*)")

/** The member the proof is about, in backticks. */
private val MEMBER: Regex = Regex("""`[^`\s][^`]*`""")

/** A proof shorter than this does not say who races for what. */
internal const val MIN_PROOF_LENGTH: Int = 60

/** One use of a primitive in code: its 1-based [line], what it is, and what is wrong with its proof (null: nothing). */
internal class SyncUse(val line: Int, val primitives: Set<SyncPrimitive>, val problem: String?)

/**
 * The uses of low-level synchronisation in [source], one per line of code that holds one (comments, string literals
 * and import lines do not count: an import is not a use, the declaration that follows it is). Each use needs, as the
 * FIRST text line of the comment block directly above its line, the tag
 *
 *     // sync: <REASON> — <proof>
 *
 * with [SyncReason] as REASON. The proof (the rest of that line and the further lines of the block) must be at least
 * [MIN_PROOF_LENGTH] characters, name the member in backticks, and not postpone the fix ("TODO", "for now",
 * "temporary", see [isDeferral]). "Directly above" is strict: a blank line, code or a trailing comment of the
 * previous statement ends the block, and a bare `//` at the top is spacing.
 */
internal fun syncUsesIn(source: String): List<SyncUse> {
    val raw: List<String> = source.replace("\r\n", "\n").lines()
    val code: List<String> = stripCommentsAndStrings(source).lines()
    val uses = mutableListOf<SyncUse>()
    code.forEachIndexed { index: Int, line: String ->
        val trimmed: String = line.trim()
        if (trimmed.startsWith("import ") || trimmed.startsWith("package ")) return@forEachIndexed
        val found: Set<SyncPrimitive> = SyncPrimitive.entries.filterTo(linkedSetOf()) { it.pattern.containsMatchIn(line) }
        if (found.isNotEmpty()) uses += SyncUse(index + 1, found, problemWith(commentBlockAbove(raw, index)))
    }
    return uses
}

/** The comment block directly above line [index], top to bottom, markers removed, each line trimmed. */
internal fun commentBlockAbove(raw: List<String>, index: Int): List<String> {
    val block = ArrayDeque<List<String>>()
    var above: Int = index - 1
    while (above >= 0) {
        val trimmed: String = raw[above].trim()
        when {
            trimmed.startsWith("//") -> {
                block.addFirst(listOf(trimmed.removePrefix("//").trim()))
                above--
            }
            trimmed.endsWith("*/") -> {
                var start: Int = above
                while (start > 0 && !raw[start].trim().startsWith("/*")) start--
                if (!raw[start].trim().startsWith("/*")) break
                val lines: List<String> = (start..above).map { raw[it].trim().removePrefix("/**").removePrefix("/*")
                    .removeSuffix("*/").trim().removePrefix("*").trim() }
                block.addFirst(lines)
                above = start - 1
            }
            else -> break
        }
    }
    return block.flatten()
}

/**
 * Wording that postpones the fix instead of proving the use ("TODO", "for now", "temporary", "a workaround"). A proof
 * says why the low-level tool IS needed; one that says it will go away is a debt, and a debt is fixed, not recorded.
 */
private val DEFERRAL: Regex = Regex(
    """\b(not yet|yet to|todo|fixme|for now|temporar(y|ily)|to be (moved|fixed|done|converted|changed|replaced)|""" +
        """workaround|hack|eventually|someday)\b""",
    RegexOption.IGNORE_CASE,
)

internal fun isDeferral(text: String): Boolean = DEFERRAL.containsMatchIn(text)

internal const val NO_TAG_MESSAGE: String =
    "no `// sync: <REASON> — <proof>` as the first line of the comment block directly above"

/** What is wrong with [block], or null when it carries a valid tag and proof. */
internal fun problemWith(block: List<String>): String? {
    val first: Int = block.indexOfFirst { it.isNotEmpty() }
    val tag: MatchResult = (if (first < 0) null else SYNC_TAG.matchEntire(block[first])) ?: return NO_TAG_MESSAGE
    val proof: String = (listOf(tag.groupValues[2]) + block.drop(first + 1)).joinToString(" ").trim()
    return when {
        proof.length < MIN_PROOF_LENGTH -> "the proof is shorter than $MIN_PROOF_LENGTH characters: say which threads race on which member"
        !MEMBER.containsMatchIn(proof) -> "the proof names no member in backticks: name the field or function that is shared"
        isDeferral(proof) -> "the proof postpones the fix (TODO, for now, temporary, ...): a proof says why the tool IS needed"
        else -> null
    }
}

