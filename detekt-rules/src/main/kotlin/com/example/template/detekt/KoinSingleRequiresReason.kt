package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.psi.KtCallExpression

/**
 * Reports a Koin `single` whose reason is not written in the agreed form, on the comment block directly above it.
 *
 * A `single` keeps its instance for the life of the process, and everything that instance holds with it. That is a
 * decision, and `factory` is the default when there is no reason for it. An accepted comment of any wording turned
 * out not to force the decision: the comment was written from habit, as a description of the class, before the
 * finding's text, which carries the criteria, was ever read. So the **first line** of the comment block directly above
 * a `single` / `singleOf` must be a tag:
 *
 * ```
 * // single: <REASON> — <concrete reason>
 * ```
 *
 * `REASON` is exactly one of `STATE` (in-memory state every consumer must see), `RESOURCE` (an owned platform or
 * native resource or an open connection), `STARTUP` (work that must run once per process), `EXPENSIVE` (a costly build
 * that is safe to share) or `LIBRARY` (the library documents one instance per process; quote or cite it). The
 * separator is an em dash with a space on each side; a hyphen or an en dash is not accepted, so that the tags stay
 * greppable. For `STATE` the reason must name, in backticks, the member that holds the state
 * (``Keeps `_fractions` …``); anywhere in the comment block after the tag counts. The prose may go on in more comment
 * lines after the tag line.
 *
 * Reported:
 * ```
 * single { A() }                                   // no comment
 * // Holds the open socket.                         // a description, not a tag
 * single { B() }
 * // single: OTHER — because                        // not one of the five
 * single { C() }
 * // single: STATE — keeps its cache                // STATE names no backticked member
 * single { D() }
 * // see below
 * // single: STATE — Keeps `x`                      // the tag is not the first line
 * single { E() }
 * ```
 *
 * Not reported:
 * ```
 * // single: STATE — Keeps `_fractions` in memory; the screen and the handler must share it.
 * // The rest of the explanation can follow here.
 * single { ChatVoiceUploadProgress() }
 * ```
 *
 * A KDoc or a block comment directly above counts too, when its first text line is the tag.
 *
 * The comment has to sit above the statement the `single` **starts** — for `single { … } bind Type::class` that is the
 * whole chain. A `single` that starts nothing — passed as an argument, assigned, returned, or written on one line with
 * its `module { }` — is reported whatever stands above, because that comment describes the outer statement; such a
 * definition passes once it stands on a line of its own. `singleOf(::Type)` is held to the same rule. A bare `//`
 * line at the top of the block is spacing and skipped: the tag is the first line with text.
 *
 * The rule checks the form, never the truth: that `STATE`'s member is really mutable is for the reviewer, who is told
 * to open the class and check (`.claude/CLAUDE.md`). The opposite mistake — the tag left above a `factory` — is
 * [KoinSingleTagOnFactory].
 *
 * Which calls count as Koin's is decided by [isKoinDefinition].
 */
class KoinSingleRequiresReason(config: Config = Config.empty) : Rule(config) {

    override val issue: Issue = Issue(
        id = "KoinSingleRequiresReason",
        severity = Severity.Maintainability,
        description = "A Koin single needs `// single: <REASON> — <reason>` as the first line of the comment " +
            "directly above it. Without a reason that holds, the definition is a factory.",
        debt = Debt.FIVE_MINS,
    )

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (!expression.isKoinDefinition(SINGLE_CALLEES)) return
        val statement: PsiElement = expression.statementItStarts()
        val message: String = problemWith(statement.commentLinesAbove()) ?: return

        // Reported against the whole statement, never the callee alone: detekt derives the
        // baseline signature from the reported element's text, and a bare callee yields
        // `File.kt$single` — an ID that would suppress every other single in a same-named file.
        // Taking the statement rather than the call keeps `bind Type::class` in the ID, so two
        // definitions that differ only in what they bind do not share one entry.
        report(CodeSmell(issue, Entity.from(statement), message))
    }

    /** What is wrong with the comment block, or `null` when it carries a valid tag. */
    private fun problemWith(blockLines: List<String>): String? {
        val firstLine: String? = blockLines.firstOrNull { line: String -> line.isNotEmpty() }
        val tag: MatchResult = firstLine?.let { TAG.matchEntire(it) } ?: return MESSAGE
        val reason: String = tag.groupValues[REASON_GROUP]
        if (reason != STATE) return null
        val firstLineIndex: Int = blockLines.indexOf(firstLine)
        val explanation: String = (listOf(tag.groupValues[TEXT_GROUP]) + blockLines.drop(firstLineIndex + 1))
            .joinToString("\n")
        return if (MEMBER.containsMatchIn(explanation)) null else STATE_MESSAGE
    }

    internal companion object {
        /**
         * Worded as a decision to make, not a comment to add. The first wording — "explain why the instance must be
         * shared" — was read as a request for text: every definition stayed a `single` and got a plausible sentence,
         * including classes with no state at all. So the message first sends the author to the decision, says that
         * "no state" does not mean "no state inside a wrapped library object" (the mistake that made stateful
         * classes factories), and only then shows the form.
         */
        const val MESSAGE: String =
            "This single has no valid reason tag. First decide whether it should be a single at all. A class with " +
                "no state of its own (it only forwards to its dependencies) is a factory; but no state of its own " +
                "does not mean no state inside a library object it wraps, and a library's documented \"one " +
                "instance per process\" is the LIBRARY reason. Keep single only if the instance must be shared, " +
                "and say so as the FIRST line of the comment directly above: " +
                "`// single: <REASON> — <concrete reason>`, where REASON is one of " +
                "STATE (in-memory state every consumer must see; name the member in backticks), " +
                "RESOURCE (an owned platform or native resource or an open connection), " +
                "STARTUP (work that must run once per process), " +
                "EXPENSIVE (a costly build that is safe to share), " +
                "LIBRARY (the library documents one instance per process; quote or cite it). " +
                "The separator is an em dash with a space on each side."

        const val STATE_MESSAGE: String =
            "This single is tagged STATE but names no member. Name, in backticks, the member that holds the state " +
                "(`// single: STATE — Keeps `_fractions` …`). Open the class: if it has no such member " +
                "(a MutableStateFlow, a Mutex, a cache, a counter), this is a factory."

        private const val STATE: String = "STATE"
        private const val REASON_GROUP: Int = 1
        private const val TEXT_GROUP: Int = 2
        private val SINGLE_CALLEES: Set<String> = setOf("single", "singleOf")
        private val TAG: Regex = Regex("""single: (STATE|RESOURCE|STARTUP|EXPENSIVE|LIBRARY) — (\S.*)""")
        private val MEMBER: Regex = Regex("""`[^`\s][^`]*`""")
    }
}
