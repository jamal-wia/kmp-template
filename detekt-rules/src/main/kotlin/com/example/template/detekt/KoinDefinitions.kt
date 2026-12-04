package com.example.template.detekt

import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtQualifiedExpression

/**
 * How the Koin rules recognise a definition without type resolution — this project runs detekt
 * without a compile classpath, so "is this `single` Koin's?" has to be answered from the text.
 *
 * Two signals, both required:
 *
 * - **The call has no receiver.** Koin's definitions are written bare inside a `module { }` block
 *   or a `Module` extension, while the standard library's `single` is normally called on a
 *   collection (`items.single()`).
 * - **The file imports something from `org.koin`.** A definition needs `module` or `Module` in
 *   scope, and both are imports. That keeps a bare `single { }` inside `with(items) { … }` in an
 *   unrelated file from being mistaken for one.
 *
 * What this gets wrong, in both directions and by choice:
 *
 * - a receiverless collection `single` inside a file that also imports Koin is reported — rare,
 *   and the finding is visibly wrong rather than silently missing;
 * - a definition written with an explicit receiver (`this.single { }`, `module.single { }`), or
 *   inside a project-made builder in a file with no `org.koin` import, is not seen. Neither shape
 *   exists in this codebase.
 */
internal fun KtCallExpression.isKoinDefinition(callees: Set<String>): Boolean {
    if (calleeName() !in callees) return false
    if ((parent as? KtQualifiedExpression)?.selectorExpression === this) return false
    return containingKtFile.importDirectives.any { directive ->
        val imported: String = directive.importedFqName?.asString() ?: return@any false
        // `import org.koin.*` yields the package itself, without the trailing dot.
        imported == KOIN_PACKAGE || imported.startsWith("$KOIN_PACKAGE.")
    }
}

internal fun KtCallExpression.calleeName(): String? =
    (calleeExpression as? KtNameReferenceExpression)?.getReferencedName()

private const val KOIN_PACKAGE: String = "org.koin"

/**
 * The lambda of a Koin `single` / `factory` definition (`single { … }`, `factory(named(X)) { … }`), or `null` for a
 * definition without one (`singleOf(::Type)`). Trailing and parenthesised lambdas are both found.
 */
internal fun KtCallExpression.definitionBody(): KtLambdaExpression? =
    lambdaArguments.firstOrNull()?.getLambdaExpression()
        ?: valueArguments.lastOrNull()?.getArgumentExpression() as? KtLambdaExpression
