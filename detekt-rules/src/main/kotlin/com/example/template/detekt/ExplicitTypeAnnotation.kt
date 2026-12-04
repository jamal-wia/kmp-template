package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpressionWithTypeRHS
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtObjectLiteralExpression
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtPrefixExpression
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtPsiUtil
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

/**
 * Requires an explicit type annotation wherever the declared type is not readable from the
 * declaration itself — i.e. wherever a reader would have to open another file or trace a call
 * chain to learn what type they are looking at.
 *
 * Reported:
 * ```
 * val repository = createRepository()          // type invisible
 * val threshold = computeThreshold()           // could be Int, Long, Double, …
 * fun computeScore(w: List<Word>) = w.sumOf { it.confidence }
 * ```
 *
 * Not reported — the right-hand side already names the type:
 * ```
 * val repository: UserRepository = createRepository()
 * val count = 0                                // Int, from the literal
 * val ratio = 0.5f                             // Float, from the suffix
 * val matcher = SlidingWindowMatcher(config)   // constructor call
 * fun buildMatcher() = SlidingWindowMatcher(config)
 * ```
 *
 * The check is purely syntactic and needs no type resolution: it asks whether an annotation is
 * present and whether the initializer *names* its type, never what the inferred type actually is.
 */
class ExplicitTypeAnnotation(config: Config = Config.empty) : Rule(config) {

    override val issue: Issue = Issue(
        id = "ExplicitTypeAnnotation",
        severity = Severity.Style,
        description = "The declared type is not visible from the declaration. Annotate it " +
            "explicitly so a reader does not have to trace a call chain to learn the type.",
        debt = Debt.FIVE_MINS,
    )

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)
        if (property.typeReference != null) return

        // `val repo by inject()` is the rule's headline case, not an exception to it: the type
        // lives in another file entirely. A delegate is annotated like any other property
        // (`val repo: UserRepository by inject()`), so there is nothing to exempt.
        if (property.hasDelegate()) {
            report(property, "Delegated property '${property.name}' has no explicit type.")
            return
        }

        // A property with neither an initializer nor a delegate carries its type on an
        // expression-body getter (`val x get() = …`). A block-body getter cannot compile without
        // an explicit property type, so it never reaches here untyped.
        val valueExpression: KtExpression = property.initializer
            ?: property.getter?.bodyExpression
            ?: return

        if (!isSelfEvident(valueExpression)) {
            report(property, "Property '${property.name}' has no explicit type.")
        }
    }

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        if (function.typeReference != null) return

        // Only expression bodies (`fun f() = …`) hide a return type. A block body without an
        // annotation returns Unit, and spelling that out fights detekt's own OptionalUnit rule.
        if (function.hasBlockBody()) return
        val body: KtExpression = function.bodyExpression ?: return

        if (!isSelfEvident(body)) {
            report(function, "Function '${function.name}' has no explicit return type.")
        }
    }

    /**
     * Whether the expression's text already names the type it produces, making an annotation
     * redundant rather than informative.
     */
    private fun isSelfEvident(expression: KtExpression): Boolean =
        when (val unwrapped: KtExpression? = KtPsiUtil.deparenthesize(expression)) {
            // "text", "hi $name" — always String, whatever the interpolated parts are.
            is KtStringTemplateExpression -> true
            // 0, 0.5f, 1_000_000L, false, 'c' — but `null` denotes no useful type at all.
            is KtConstantExpression -> !unwrapped.isNullLiteral()
            // -1, +2.5 — a sign in front of a literal keeps the literal's type.
            is KtPrefixExpression -> unwrapped.isSignedLiteral()
            // Foo(…), emptyList<Ayah>() — the type is written out, as a callee or a type argument.
            is KtCallExpression -> unwrapped.namesItsType()
            // pkg.Foo(…), Outer.Nested(…), outer?.Nested() — same, reached through a qualifier.
            // Matching KtQualifiedExpression covers the safe-call form too; matching only its
            // dot-qualified sibling would judge `a.B()` and `a?.B()` differently.
            is KtQualifiedExpression ->
                (unwrapped.selectorExpression as? KtCallExpression)?.namesItsType() == true
            // x as Foo, x as? Foo — the cast names the resulting type on the same line.
            is KtBinaryExpressionWithTypeRHS -> unwrapped.isCast()
            // object : Runnable { … } — the supertype is spelled out.
            is KtObjectLiteralExpression ->
                unwrapped.objectDeclaration.superTypeListEntries.isNotEmpty()

            else -> false
        }

    private fun KtConstantExpression.isNullLiteral(): Boolean = node.elementType == KtNodeTypes.NULL

    private fun KtPrefixExpression.isSignedLiteral(): Boolean {
        if (operationToken != KtTokens.MINUS && operationToken != KtTokens.PLUS) return false
        return KtPsiUtil.deparenthesize(baseExpression) is KtConstantExpression
    }

    private fun KtBinaryExpressionWithTypeRHS.isCast(): Boolean =
        operationReference.getReferencedNameElementType() == KtTokens.AS_KEYWORD ||
            operationReference.getReferencedNameElementType() == KtTokens.AS_SAFE

    /**
     * Whether the call writes its result type out. An explicit type argument does so literally
     * (`emptyList<Ayah>()`); otherwise this falls back to the capitalised callee, which without
     * type resolution is the only signal available and which Kotlin naming makes reliable. The
     * fallback also, deliberately, accepts factory functions named after the type they build
     * (`MutableStateFlow(0)`) — they satisfy the rule's intent as well as a constructor does.
     */
    private fun KtCallExpression.namesItsType(): Boolean {
        if (typeArgumentList != null) return true
        val callee: String = (calleeExpression as? KtNameReferenceExpression)
            ?.getReferencedName()
            ?: return false
        return callee.firstOrNull()?.isUpperCase() == true
    }

    /**
     * Reports against the whole declaration, never its name alone. detekt derives a baseline
     * signature from the element's text, so a bare name identifier yields `File.kt$name` — an ID
     * that suppresses every later declaration sharing that name, including code written long
     * after the baseline. The declaration's text keeps the initializer in the signature.
     */
    private fun report(declaration: KtNamedDeclaration, message: String) {
        report(CodeSmell(issue, Entity.from(declaration), message))
    }
}
