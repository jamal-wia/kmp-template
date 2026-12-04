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
 * Reports a `// single:` reason in the comment block directly above a Koin `factory` / `factoryOf`.
 *
 * The dangerous direction of the single-or-factory decision is the switch from `single` to `factory`: a class that
 * keeps state and is turned into a factory silently loses it — every consumer gets its own copy and the others never
 * see a change. The tag left behind by such a switch is the one trace it leaves. So the tag is allowed above a
 * `single` only, and above a `factory` it is reported: either the class keeps what the tag says and must be a `single`,
 * or the reason is stale and the line goes.
 *
 * Reported:
 * ```
 * // single: STATE — Keeps `_fractions` in memory.
 * factory { ChatVoiceUploadProgress() }
 * ```
 *
 * Not reported:
 * ```
 * // A factory: nothing here is shared.
 * factory { Mapper() }
 * ```
 *
 * The whole block above is read, not only its first line: a tag in the middle of the block is as stale as one at
 * the top.
 * Which calls count as Koin's is decided by [isKoinDefinition].
 */
class KoinSingleTagOnFactory(config: Config = Config.empty) : Rule(config) {

    override val issue: Issue = Issue(
        id = "KoinSingleTagOnFactory",
        severity = Severity.Maintainability,
        description = "A `single:` reason stands above a Koin factory. Either the class keeps that state or " +
            "resource and must be a single, or the reason is stale and must go.",
        debt = Debt.FIVE_MINS,
    )

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (!expression.isKoinDefinition(FACTORY_CALLEES)) return
        val statement: PsiElement = expression.statementItStarts()
        if (statement.commentLinesAbove().none { line: String -> TAG_START.containsMatchIn(line) }) return

        report(CodeSmell(issue, Entity.from(statement), MESSAGE))
    }

    internal companion object {
        const val MESSAGE: String =
            "A `single:` reason stands above this factory: either this class keeps that state or resource and " +
                "must be a single, or the reason is stale — remove it."

        private val FACTORY_CALLEES: Set<String> = setOf("factory", "factoryOf")
        private val TAG_START: Regex = Regex("""^single:""")
    }
}
