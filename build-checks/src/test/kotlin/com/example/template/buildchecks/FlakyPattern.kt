package com.example.template.buildchecks

/**
 * The patterns that history made flaky, found in test sources.
 * [FlakyPatternGuardTest] fails on every use that is neither absent nor justified in place with
 * `flaky-guard-allow(<rule id>): <reason>`.
 */
internal enum class FlakyRule(val id: String, val advice: String) {
    THREAD_SLEEP(
        id = "thread-sleep",
        advice = "Thread.sleep waits for the wall clock, so the test depends on machine speed. Wait for the " +
            "event instead: virtual time in runTest (advanceUntilIdle, advanceTimeBy), a CompletableDeferred, or a " +
            "bounded withTimeout around the awaited signal.",
    ),
    REAL_DISPATCHER(
        id = "real-dispatcher",
        advice = "Dispatchers.Default, Dispatchers.IO and DefaultAppDispatchers() run on real threads outside the virtual " +
            "scheduler. " +
            "Pass TestAppDispatchers (core/test-utils) or a StandardTestDispatcher on the test's scheduler to the code " +
            "under test.",
    ),
    UNOWNED_SCOPE(
        id = "unowned-scope",
        advice = "A CoroutineScope built in a file that never cancels or joins anything leaks into the next test in " +
            "the fork. Use backgroundScope of runTest, or " +
            "cancel and join the scope in the test (scope.cancel() in an @After, cancelAndJoin()).",
    ),
}

private val THREAD_SLEEP_CALL: Regex = Regex("""\bThread\.sleep\(""")
private val REAL_DISPATCHER_USE: Regex = Regex("""\bDispatchers\.(Default|IO)\b|\bDefaultAppDispatchers\(""")
private val SCOPE_CONSTRUCTION: Regex = Regex("""\bCoroutineScope\(""")

/** Any call that ends or joins a scope or checks for leaks; a file with none of them owns no scope it builds. */
private val SCOPE_TEARDOWN: Regex = Regex("""\.cancel\(|cancelAndJoin""")

/** `flaky-guard-allow(rule): reason` on the use's line or in the comment lines right above it. */
private val ALLOW: Regex = Regex("""flaky-guard-allow\(([a-z-]+)\):\s*(.*)""")

/** `flaky-guard-allow-file(rule): reason` anywhere in the file: every use of the rule in it is justified. */
private val ALLOW_FILE: Regex = Regex("""flaky-guard-allow-file\(([a-z-]+)\):\s*(.*)""")

/** A reason shorter than this is not a reason ("needed", "real thread"). */
internal const val MIN_REASON_LENGTH: Int = 20

/**
 * Wording that postpones the fix instead of explaining the use ("not yet moved to virtual time", "TODO", "for now",
 * "temporary", "a workaround"). An allowance says why the real thread or real time IS the subject of the test; one
 * that says it will be removed is a debt, and a debt is fixed, not recorded. Words that an explanation uses
 * naturally ("until", "later") are not listed.
 */
private val DEFERRAL: Regex = Regex(
    """\b(not yet|yet to|todo|fixme|for now|temporar(y|ily)|to be (moved|fixed|done|converted|changed|replaced)|""" +
        """workaround|hack|eventually|someday)\b""",
    RegexOption.IGNORE_CASE,
)

/** A reason that is long enough and does not postpone the fix. */
internal fun isRealReason(reason: String): Boolean {
    val text: String = reason.trim()
    return text.length >= MIN_REASON_LENGTH && !DEFERRAL.containsMatchIn(text)
}

/** One use of a flaky pattern: its 1-based [line] and whether a valid allowance covers it. */
internal class Use(val rule: FlakyRule, val line: Int, val allowed: Boolean)

/** A malformed allowance: no such rule, or a reason too short to explain anything. */
internal class BadAllowance(val line: Int, val text: String)

/**
 * The uses of every rule in [source], in line order. Comments are removed and string contents blanked before the
 * search (a mention in prose or in sample source text is not a use); the allowances are read from the raw text,
 * which is where comments are. For [FlakyRule.UNOWNED_SCOPE] a scope counts only in a file with no teardown at all:
 * file level, because pairing a scope with its own cancel call by text would be a guess.
 */
internal fun usesIn(source: String): List<Use> {
    val raw: List<String> = source.replace("\r\n", "\n").lines()
    val code: List<String> = withoutStringContents(stripKotlinComments(source)).lines()
    val fileAllowed: Set<String> = raw.mapNotNull { ALLOW_FILE.find(it) }
        .filter { isRealReason(it.groupValues[2]) }
        .map { it.groupValues[1] }
        .toSet()
    val hasTeardown: Boolean = code.any { SCOPE_TEARDOWN.containsMatchIn(it) }

    fun allowedAt(rule: FlakyRule, index: Int): Boolean {
        if (rule.id in fileAllowed) return true
        fun carries(text: String): Boolean = ALLOW.findAll(text).any { match ->
            match.groupValues[1] == rule.id && isRealReason(match.groupValues[2])
        }
        if (carries(raw[index])) return true
        var above: Int = index - 1
        while (above >= 0 && raw[above].trim().startsWith("//")) {
            if (carries(raw[above])) return true
            above--
        }
        return false
    }

    val uses = mutableListOf<Use>()
    code.forEachIndexed { index: Int, line: String ->
        fun add(rule: FlakyRule, count: Int) {
            repeat(count) { uses += Use(rule, index + 1, allowedAt(rule, index)) }
        }
        add(FlakyRule.THREAD_SLEEP, THREAD_SLEEP_CALL.findAll(line).count())
        add(FlakyRule.REAL_DISPATCHER, REAL_DISPATCHER_USE.findAll(line).count())
        if (!hasTeardown) add(FlakyRule.UNOWNED_SCOPE, SCOPE_CONSTRUCTION.findAll(line).count())
    }
    return uses
}

/** Allowances that name no rule or carry no real reason: they would justify nothing, so they are reported. */
internal fun badAllowancesIn(source: String): List<BadAllowance> {
    val ids: Set<String> = FlakyRule.entries.map { it.id }.toSet()
    return source.replace("\r\n", "\n").lines().flatMapIndexed { index: Int, line: String ->
        (ALLOW.findAll(line) + ALLOW_FILE.findAll(line)).mapNotNull { match ->
            val id: String = match.groupValues[1]
            if (id !in ids || !isRealReason(match.groupValues[2])) BadAllowance(index + 1, match.value.trim()) else null
        }.toList()
    }
}

/**
 * [code] with the inside of every string literal replaced by spaces (newlines kept; the quotes stay). A pattern in a
 * string is text, not a call: the sample sources of a source guard or of a lint-rule test name `Thread.sleep(` on purpose.
 * Comments must already be removed. Char literals are skipped whole so that `'"'` does not open a string.
 */
internal fun withoutStringContents(code: String): String {
    val out = StringBuilder(code.length)
    var i = 0
    fun blank(from: Int, to: Int) {
        for (k in from until to) out.append(if (code[k] == '\n' || code[k] == '\r') code[k] else ' ')
    }
    while (i < code.length) {
        when {
            code.startsWith("\"\"\"", i) -> {
                val close: Int = code.indexOf("\"\"\"", i + 3)
                val end: Int = if (close < 0) code.length else close
                out.append("\"\"\"")
                blank(i + 3, end)
                if (close >= 0) out.append("\"\"\"")
                i = if (close < 0) code.length else close + 3
            }
            code[i] == '"' -> {
                var j: Int = i + 1
                while (j < code.length && code[j] != '"' && code[j] != '\n') j += if (code[j] == '\\') 2 else 1
                val end: Int = minOf(j, code.length)
                out.append('"')
                blank(i + 1, end)
                val closed: Boolean = end < code.length && code[end] == '"'
                if (closed) out.append('"')
                // An unterminated string stops at the line end, which is kept: the lines after it must not move.
                i = if (closed) end + 1 else end
            }
            code[i] == '\'' -> {
                var j: Int = i + 1
                while (j < code.length && code[j] != '\'' && code[j] != '\n') j += if (code[j] == '\\') 2 else 1
                val end: Int = minOf(j + 1, code.length)
                out.append(code, i, end)
                i = end
            }
            else -> {
                out.append(code[i])
                i++
            }
        }
    }
    return out.toString()
}
