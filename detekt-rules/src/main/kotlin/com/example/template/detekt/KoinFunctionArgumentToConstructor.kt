package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import org.jetbrains.kotlin.psi.KtValueArgument

/**
 * Reports a lambda or a method reference handed to a constructor inside a `single` / `factory` definition. A class
 * takes the objects it calls, not functions: a function parameter in a constructor is a port that has no name, and
 * the logic that fills it ends up in the module.
 *
 * Reported:
 * ```
 * factory { RestartButton(restart = { restarter.restart() }) }        // a lambda
 * single { Player(onEnd = controller::stop) }                          // a method reference
 * factory { Mapper(clock) { it.toDomain() } }                          // a trailing lambda
 * ```
 *
 * Not reported:
 * ```
 * factory { RestartButton(restarter = restarter) }                     // the object itself
 * factory { createAlarmScheduler(handlerProvider = handlers::all) }    // a function, not a constructor
 * single { AlarmSoundResolver(NotificationChannels::iosSoundFileFor) }  // listed in `allowedConstructors`
 * ```
 *
 * A constructor is told by its name starting with an upper-case letter (this project runs detekt without a compile
 * classpath), so a factory function written like one (`Foo { … }`) is held to the same rule. A library type that
 * genuinely requires a function — a `fun interface` of a library, whose constructor takes the lambda — goes in
 * `allowedConstructors` in `detekt.yml`, by name, with the reason next to it.
 *
 * Which calls count as Koin's is decided by [isKoinDefinition].
 */
class KoinFunctionArgumentToConstructor(config: Config = Config.empty) : Rule(config) {

    override val issue: Issue = Issue(
        id = "KoinFunctionArgumentToConstructor",
        severity = Severity.Maintainability,
        description = "A Koin definition passes a lambda or a method reference to a constructor. Give the class an " +
            "object to call (a port with an adapter) instead of a function.",
        debt = Debt.FIVE_MINS,
    )

    /** Constructors a library requires a function for; empty unless `detekt.yml` lists some. */
    private val allowedConstructors: Set<String> by lazy {
        valueOrDefault(ALLOWED_CONSTRUCTORS_KEY, emptyList<String>()).toSet()
    }

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (!expression.isKoinDefinition(DEFINITION_CALLEES)) return
        val body: KtLambdaExpression = expression.definitionBody() ?: return

        body.bodyExpression?.accept(
            object : KtTreeVisitorVoid() {
                override fun visitCallExpression(call: KtCallExpression) {
                    super.visitCallExpression(call)
                    val callee: String = call.calleeName() ?: return
                    if (!callee.first().isUpperCase() || callee in allowedConstructors) return
                    call.functionArguments().forEach { argument: KtExpression ->
                        report(CodeSmell(issue, Entity.from(argument), message(callee, argument)))
                    }
                }
            },
        )
    }

    /** The lambdas and method references among the call's arguments, trailing lambda included. */
    private fun KtCallExpression.functionArguments(): List<KtExpression> {
        val inParentheses: List<KtExpression> = valueArguments
            .filterIsInstance<KtValueArgument>()
            .mapNotNull { argument: KtValueArgument -> argument.getArgumentExpression() }
            .filter { expression: KtExpression -> expression.isFunctionValue() }
        val trailing: List<KtExpression> = lambdaArguments.mapNotNull { it.getLambdaExpression() }
        return (inParentheses + trailing).distinct()
    }

    private fun KtExpression.isFunctionValue(): Boolean =
        this is KtLambdaExpression || this is KtCallableReferenceExpression

    private fun message(callee: String, argument: KtExpression): String {
        val kind: String = if (argument is KtCallableReferenceExpression) "a method reference" else "a lambda"
        return "'$callee' is given $kind. A class takes the objects it calls, not functions: give it a port " +
            "(an interface) and an adapter. Only where a library requires a function, list '$callee' under " +
            "'allowedConstructors' in detekt.yml with the reason."
    }

    internal companion object {
        private val DEFINITION_CALLEES: Set<String> = setOf("single", "factory")
        private const val ALLOWED_CONSTRUCTORS_KEY: String = "allowedConstructors"
    }
}
