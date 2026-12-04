package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtTypeArgumentList

/**
 * Reports a Koin `single` or `factory` that names its type through a type argument, where this
 * project writes the binding out with `bind`.
 *
 * Reported:
 * ```
 * single<UserRepository> { UserRepositoryImpl(get()) }
 * factory<AudioRecorder>(named(CHAT_VOICE_RECORDER)) { createAudioRecorder(config) }
 * ```
 *
 * Not reported:
 * ```
 * single { UserRepositoryImpl(get()) } bind UserRepository::class
 * single(ThemeStorageQualifier) { createStorage(NAME) }   // the lambda already returns the type
 * single { UserMapper() }                                 // nothing to bind
 * get<UserRepository>()                                   // a lookup, not a definition
 * ```
 *
 * ## Converting is not a text replacement
 *
 * `single<Api> { Impl() }` registers `Api` only; `single { Impl() } bind Api::class` registers
 * `Impl` as well. Three things follow:
 *
 * - where the lambda **already returns** the type (a `createX()` function typed as the interface),
 *   dropping the type argument is the whole fix — a `bind` there only repeats the inferred type;
 * - where the lambda constructs the implementation, the implementation becomes injectable too, and
 *   overrides an earlier definition of that same implementation type if there is one;
 * - `single<Api> { get<Impl>() }` must not be converted as written: the `bind` form registers the
 *   lambda under `Impl` itself, so resolving `Impl` calls the lambda that resolves `Impl`. Bind
 *   `Api` on the definition of `Impl` instead.
 *
 * Which calls count as Koin's is decided by [isKoinDefinition].
 */
class KoinBindInsteadOfTypeArgument(config: Config = Config.empty) : Rule(config) {

    override val issue: Issue = Issue(
        id = "KoinBindInsteadOfTypeArgument",
        severity = Severity.Style,
        description = "A Koin single or factory names its type with a type argument. Drop the " +
            "type argument and, unless the lambda already returns that type, bind it with " +
            "`bind Type::class`.",
        debt = Debt.FIVE_MINS,
    )

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (!expression.isKoinDefinition(DEFINITION_CALLEES)) return
        val typeArguments: KtTypeArgumentList = expression.typeArgumentList ?: return

        val callee: String? = expression.calleeName()
        // Reported against the whole call for the same reason as KoinSingleRequiresReason: the
        // callee alone would give a baseline ID shared by every definition in the file.
        report(
            CodeSmell(
                issue,
                Entity.from(expression),
                "'$callee${typeArguments.text}' names the type with a type argument. Drop it; if " +
                    "the lambda does not already return that type, write " +
                    "'$callee { … } bind ${typeArguments.boundClasses()}'.",
            ),
        )
    }

    private companion object {
        val DEFINITION_CALLEES: Set<String> = setOf("single", "factory")

        /**
         * The class literals `bind` would take. A class literal carries neither type arguments nor
         * nullability, so `Map<String, Int>?` is bound as `Map::class`.
         */
        fun KtTypeArgumentList.boundClasses(): String = arguments.joinToString { argument ->
            "${argument.text.substringBefore('<').removeSuffix("?")}::class"
        }
    }
}
