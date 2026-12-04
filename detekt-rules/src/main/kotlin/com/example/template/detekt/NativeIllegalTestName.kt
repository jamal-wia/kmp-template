package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import io.gitlab.arturbosch.detekt.api.config
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNamedFunction

/**
 * Forbids characters that Kotlin/Native's symbol mangling rejects inside a backtick-quoted function
 * name, in any source set that is compiled for a native target.
 *
 * This exists because the failure is invisible where it is written. A name like
 * `` fun `parked, not dropped`() `` compiles happily for JVM and Android — `testDebugUnitTest` is
 * green, the IDE is green — and only `compileTestKotlin<NativeTarget>` fails, with
 * `Name contains illegal characters: ","`. Nobody runs that task casually, so these accumulate
 * silently: eleven had built up across six modules by the time a clean `allTests` run surfaced
 * them, and they blocked the iOS test compile for the whole repo until fixed. CLAUDE.md §5 rule 6
 * warns about it; this rule is the mechanical half of that warning.
 *
 * The forbidden set is deliberately narrow and evidence-based. `,`, `(` and `)` are *proven*
 * illegal — those are the characters that actually failed. The bracket family is added because it
 * is the same class of structural punctuation and is used nowhere in this repo, so forbidding it
 * costs nothing and pre-empts the next occurrence. Characters in active use that compile fine for
 * native — `-` (662 uses), `+`, `'`, an em dash and `=` — are deliberately **not** forbidden.
 *
 * Not reported in JVM-only test source sets (`src/test/`, `androidUnitTest`, `jvmTest`) or in
 * Android/JVM main source sets: those never reach Kotlin/Native, so a comma there is legal and
 * more readable, and flagging it would be a false positive.
 */
class NativeIllegalTestName(config: Config = Config.empty) : Rule(config) {

    override val issue: Issue = Issue(
        id = "NativeIllegalTestName",
        severity = Severity.Defect,
        description = "Backtick-quoted function names compiled for Kotlin/Native must not contain " +
            "characters its symbol mangling rejects — the build fails only on the native target, " +
            "long after the name is written.",
        debt = Debt.FIVE_MINS,
    )

    /** Overridable in detekt.yml so the set can grow without a code change if a new one bites. */
    private val forbiddenCharacters: String by config(DEFAULT_FORBIDDEN)

    override fun visitKtFile(file: KtFile) {
        if (isJvmOnlySourceSet(file)) return
        super.visitKtFile(file)
    }

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        // Only backtick-quoted names can contain this punctuation at all; a plain identifier
        // could never have reached the parser with a comma in it.
        val name: String = function.nameIdentifier?.text?.takeIf { it.startsWith("`") } ?: return
        val offenders: List<Char> = name.filter { it in forbiddenCharacters }.toSet().sorted()
        if (offenders.isEmpty()) return

        val quoted: String = offenders.joinToString(" ") { "\"$it\"" }
        report(
            CodeSmell(
                issue,
                Entity.from(function),
                "Test name contains $quoted, which Kotlin/Native's symbol mangling rejects. This " +
                    "compiles for JVM/Android and fails only in compileTestKotlin<NativeTarget> " +
                    "with \"Name contains illegal characters\". Reword the name without it — " +
                    "\"a, b\" reads fine as \"a and b\", and \"(note)\" as \"- note\".",
            )
        )
    }

    private fun isJvmOnlySourceSet(file: KtFile): Boolean {
        val path: String = file.virtualFilePath.replace('\\', '/')
        return JVM_ONLY_SOURCE_SETS.any { fragment -> path.contains(fragment) }
    }

    private companion object {
        /** Comma and parens are proven; brackets are unused here and pre-emptively forbidden. */
        const val DEFAULT_FORBIDDEN = ",()[]{}<>"

        /**
         * Excluded rather than included, so a source set added later (a new native target, say)
         * is covered by default instead of silently escaping the check.
         */
        val JVM_ONLY_SOURCE_SETS: List<String> = listOf(
            "/src/test/",
            "/androidUnitTest/",
            "/androidInstrumentedTest/",
            "/androidTest/",
            "/jvmTest/",
            "/androidMain/",
            "/jvmMain/",
        )
    }
}
