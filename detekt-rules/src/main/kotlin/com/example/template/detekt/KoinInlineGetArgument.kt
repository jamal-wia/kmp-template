package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid

/**
 * Reports a Koin dependency lookup (`get`, `getAll`, `getOrNull`, `inject`, `injectOrNull`) that is used in place
 * inside a `single` / `factory` definition. A definition resolves what it needs into typed locals at its top and uses
 * the locals; the only places a lookup may stand are the initializer of a local `val` / `var`, and the whole result of
 * the definition (`factory { get<Impl>() }` is an alias). Anything else — an argument, the receiver of a `.`,
 * an operand, a condition — is reported.
 *
 * Reported:
 * ```
 * factory { UserRepository(dao = get(), api = get<Api>()) }              // two inline lookups
 * factory { Client(baseUrl = get<BackendEndpoint>().baseUrl) }           // an inline lookup, read through
 * factory { get<SessionManager>().handler }                  // read through, as the result
 * single { get<Settings>().value }
 * factory { if (get<BuildFlags>().isDev) A() else B() }                  // a condition
 * ```
 *
 * Not reported:
 * ```
 * factory {
 *     val dao: UserDao = get()
 *     val backend: BackendEndpoint = get()
 *     val client: HttpClient = get(named("device"))     // a qualified lookup into a local is fine too
 *     UserRepository(dao = dao, baseUrl = backend.baseUrl)
 * }
 * factory { get<UserRepositoryImpl>() }                  // an alias: the lookup is the whole definition
 * ```
 *
 * A delegated local (`val later: Lazy<T> by inject()`) is reported too: the form the project writes is the explicit
 * initializer, `val later: Lazy<T> = inject()`. A lookup in a member property of an object built inside the definition
 * is not a local and is reported. A definition whose lambda is a parenthesised argument
 * (`factory(named("x"), { … })`) and one followed by the infix `bind` are both found.
 *
 * Lambdas nested in the definition are followed: a lookup in them is held to the same rule (the lambda itself is
 * reported by [KoinFunctionArgumentToConstructor] when it is given to a constructor).
 *
 * Which calls count as Koin's is decided by [isKoinDefinition]; the lookups are told by name, without a receiver
 * (`params.getOrNull()` and `map.get(key)` are not the scope's lookups), since this project runs detekt without a
 * compile classpath.
 */
class KoinInlineGetArgument(config: Config = Config.empty) : Rule(config) {

    override val issue: Issue = Issue(
        id = "KoinInlineGetArgument",
        severity = Severity.Maintainability,
        description = "A Koin definition uses a dependency lookup in place. Resolve it into a typed local at the " +
            "top of the definition and use the local.",
        debt = Debt.FIVE_MINS,
    )

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (!expression.isKoinDefinition(DEFINITION_CALLEES)) return
        val body: KtLambdaExpression = expression.definitionBody() ?: return

        body.bodyExpression?.accept(
            object : KtTreeVisitorVoid() {
                override fun visitCallExpression(call: KtCallExpression) {
                    super.visitCallExpression(call)
                    if (call.calleeName() in LOOKUPS && !call.hasReceiver() && !call.isAllowedIn(body)) {
                        report(CodeSmell(issue, Entity.from(call), message(call)))
                    }
                }
            },
        )
    }

    /** `params.getOrNull<Int>()`, `map.get(key)`: a call on something, not the scope's own lookup. */
    private fun KtCallExpression.hasReceiver(): Boolean =
        (parent as? KtQualifiedExpression)?.selectorExpression === this

    /** The two places a lookup may stand: a local's initializer, or the whole result of the definition's own lambda. */
    private fun KtCallExpression.isAllowedIn(body: KtLambdaExpression): Boolean =
        isLocalInitializer() || isResultOf(body)

    private fun KtCallExpression.isLocalInitializer(): Boolean {
        val property: KtProperty = parent as? KtProperty ?: return false
        return property.isLocal && property.initializer === this
    }

    private fun KtCallExpression.isResultOf(body: KtLambdaExpression): Boolean {
        val block: KtBlockExpression = parent as? KtBlockExpression ?: return false
        return block.parent === body.functionLiteral && block.statements.lastOrNull() === this
    }

    private fun message(call: KtCallExpression): String {
        val shown: String = call.text.lines().first().take(MAX_SHOWN_CHARS)
        return "'$shown' is used in place. Resolve it into a typed local at the top of the " +
            "definition (`val x: Type = ${call.calleeName()}()`) and use the local."
    }

    internal companion object {
        private val DEFINITION_CALLEES: Set<String> = setOf("single", "factory")
        private val LOOKUPS: Set<String> = setOf("get", "getAll", "getOrNull", "inject", "injectOrNull")
        private const val MAX_SHOWN_CHARS: Int = 60
    }
}
