package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
// detekt runs on kotlin-compiler-embeddable, which relocates the IntelliJ PSI classes under
// `org.jetbrains.kotlin.` — the plain `com.intellij.psi` package is not on this classpath.
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtCatchClause
import org.jetbrains.kotlin.psi.KtClassInitializer
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtDestructuringDeclaration
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtForExpression
import org.jetbrains.kotlin.psi.KtFunctionLiteral
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtPropertyAccessor
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtThisExpression
import org.jetbrains.kotlin.psi.KtValueArgumentName
import org.jetbrains.kotlin.psi.psiUtil.startOffset

/**
 * Reports a property whose backing field is still unassigned at the moment something above it in the
 * class body already uses it.
 *
 * Kotlin compiles property initializers and `init` blocks into the constructor **in the order they
 * are written**. A property declared below an `init` block therefore holds the JVM default — `null`
 * for a reference, `0`/`false` for a primitive — for as long as that `init` block runs. Two things
 * go wrong, and both have shipped:
 *
 * - **A read sees `null`.** This crashed the chat list: `init` started a collector on a background
 *   dispatcher, the collector did `notifications.value = latest`, and `notifications` was declared
 *   ninety lines lower. The worker thread won the race against the rest of the constructor and
 *   dereferenced a null `MutableValue`.
 * - **A write is discarded.** `init { retryCount = 3 }` above `private var retryCount: Int = 0`
 *   assigns 3, and then the declaration's own initializer overwrites it with 0.
 *
 * Reported — the use runs before the declaration:
 * ```
 * init { observe() }                                   // reaches `items` through a member function
 * private fun observe() { scope.launch { items.value = load() } }
 * private val items = MutableValue(emptyList<Item>())  // still null while init runs
 * ```
 *
 * Not reported:
 * ```
 * private val items = MutableValue(emptyList<Item>())  // declared first — always assigned
 * init { observe() }
 *
 * init { lifecycle.doOnResume { items.refresh() } }    // lambda stored, invoked after construction
 * init { register(::onEvent) }                         // reference passed, not called
 * private lateinit var items: ItemStore                // no initializer, so no constructor code
 * private const val LIMIT = 20                         // compile-time constant, inlined
 * fun onClick() = items.refresh()                      // user event, long after construction
 * ```
 *
 * The fix is always the same and always cheap: move the declaration above the `init` block. Because
 * the fix costs so little, the rule does not try to prove the race is winnable — a coroutine
 * launched on a queueing dispatcher may well be safe today and stop being safe the day someone
 * changes the dispatcher.
 *
 * ## What it deliberately does not see
 *
 * The analysis is purely syntactic — it matches names and textual positions, never resolved symbols
 * — because this project runs detekt without a compile classpath. Three consequences worth knowing:
 *
 * - A lambda is followed only when it is handed to one of [IMMEDIATE_LAMBDA_CALLEES] (coroutine
 *   builders and the inline standard-library functions). Every other higher-order call is assumed to
 *   store its lambda for later, which is what `doOnResume { }`, `persistedSlice { }` and a callback
 *   passed to a constructor all do. A project-specific function that invokes its lambda immediately
 *   has to be added to `immediateLambdaCallees` in `detekt.yml`, or its body is not checked.
 * - A member function is followed only where it is actually called. `::handler` passed as a callback
 *   is not a call, so its body is not walked.
 * - A same-named overload is followed regardless of its signature, and a property shadowed by a
 *   local is recognised only when that local is visible in the enclosing PSI scopes.
 */
class PropertyUsedBeforeDeclaration(config: Config = Config.empty) : Rule(config) {

    override val issue: Issue = Issue(
        id = "PropertyUsedBeforeDeclaration",
        severity = Severity.Defect,
        description = "This property is used before its declaration has run, so the use sees the " +
            "JVM default instead of the assigned value. Move the declaration above the init block.",
        debt = Debt.FIVE_MINS,
    )

    /**
     * Callees that run their lambda argument during the call rather than storing it. Only these are
     * followed; see the class KDoc for why the allowlist points this way round.
     */
    private val immediateLambdaCallees: Set<String> by lazy {
        valueOrDefault(IMMEDIATE_LAMBDA_CALLEES_KEY, IMMEDIATE_LAMBDA_CALLEES.toList()).toSet()
    }

    override fun visitClassOrObject(classOrObject: KtClassOrObject) {
        super.visitClassOrObject(classOrObject)

        // Direct children only. A nested class has its own constructor and its own ordering, and the
        // visitor reaches it on its own turn.
        val declarations: List<PsiElement> = classOrObject.body?.declarations ?: return

        // Every property, not only the reportable ones: reading a getter-only `val` runs its getter,
        // which is how an init block reaches a field it never names itself.
        val propertiesByName: Map<String, KtProperty> = declarations
            .filterIsInstance<KtProperty>()
            .mapNotNull { property -> property.name?.let { it to property } }
            .toMap()
        if (propertiesByName.values.none { it.contributesConstructorCode() }) return

        val functionsByName: Map<String, List<KtNamedFunction>> = declarations
            .filterIsInstance<KtNamedFunction>()
            .groupBy { it.name ?: return@groupBy "" }

        val reported: MutableSet<KtProperty> = LinkedHashSet()

        executorsOf(declarations).forEach { executor: Executor ->
            val used: List<KtProperty> = MemberUseCollector(
                propertiesByName = propertiesByName,
                functionsByName = functionsByName,
                immediateLambdaCallees = immediateLambdaCallees,
            ).collectFrom(executor.body)

            used.filter { it.startOffset > executor.offset }
                .forEach { late: KtProperty ->
                    if (reported.add(late)) report(late, executor.describe())
                }
        }
    }

    /**
     * Everything in the class body that runs while the constructor runs, paired with the position it
     * runs at: the `init` blocks, and the initializer or delegate expression of each property.
     */
    private fun executorsOf(declarations: List<PsiElement>): List<Executor> = buildList {
        declarations.forEach { declaration: PsiElement ->
            when (declaration) {
                is KtClassInitializer ->
                    declaration.body?.let { add(Executor(it, declaration.startOffset, null)) }

                is KtProperty -> {
                    val value: KtExpression? = declaration.initializer
                        ?: declaration.delegateExpression
                    value?.let { add(Executor(it, declaration.startOffset, declaration.name)) }
                }
            }
        }
    }

    /**
     * Reports against the whole declaration, never its name alone: detekt derives the baseline
     * signature from the reported element's text, and a bare identifier yields `File.kt$items` — an
     * ID that would also suppress any later property named `items` in a same-named file.
     */
    private fun report(property: KtProperty, usedFrom: String) {
        report(
            CodeSmell(
                issue,
                Entity.from(property),
                "Property '${property.name}' is used from $usedFrom, which runs before this " +
                    "declaration, so the use sees ${property.defaultValueWord()} instead of the " +
                    "assigned value. Move the declaration above it.",
            ),
        )
    }

    private fun KtProperty.defaultValueWord(): String =
        if (typeReference?.text in PRIMITIVE_TYPES) "a zero/false default" else "null"

    /** One piece of constructor code, and the position in the class body where it runs. */
    private class Executor(
        val body: KtExpression,
        val offset: Int,
        private val propertyName: String?,
    ) {
        fun describe(): String =
            if (propertyName == null) "an init block" else "the initializer of '$propertyName'"
    }

    /**
     * Walks one piece of constructor code and collects the constructor-assigned properties of the
     * same class that it can reach, following calls to the class's own member functions and the
     * getters of the properties it reads.
     */
    private class MemberUseCollector(
        private val propertiesByName: Map<String, KtProperty>,
        private val functionsByName: Map<String, List<KtNamedFunction>>,
        private val immediateLambdaCallees: Set<String>,
    ) {
        private val found: MutableSet<KtProperty> = LinkedHashSet()
        private val visitedBodies: MutableSet<KtExpression> = HashSet()

        /** Reached properties, in source order — a stable list across runs, readable in a report. */
        fun collectFrom(root: KtExpression): List<KtProperty> {
            walk(root, root)
            return found.sortedBy { it.startOffset }
        }

        /**
         * [scopeRoot] is the declaration whose body is being walked, not the body expression: the
         * shadowing check stops at the scope root's parent, so handing it the body would hide that
         * declaration's own parameters from the check.
         */
        private fun walk(element: PsiElement, scopeRoot: PsiElement) {
            element.children.forEach { child: PsiElement ->
                if (child.isSkippable()) return@forEach
                if (child is KtNameReferenceExpression) visit(child, scopeRoot)
                walk(child, scopeRoot)
            }
        }

        /**
         * Subtrees that cannot contribute to this constructor's ordering: a lambda stored for later,
         * and a nested class or object, which has a constructor of its own.
         */
        private fun PsiElement.isSkippable(): Boolean = when (this) {
            is KtLambdaExpression -> !runsImmediately()
            is KtClassOrObject -> true
            else -> false
        }

        private fun visit(reference: KtNameReferenceExpression, scopeRoot: PsiElement) {
            val name: String = reference.getReferencedName()
            if (!reference.isOwnMemberAccess()) return
            if (reference.isShadowedBelow(scopeRoot, name)) return

            propertiesByName[name]?.let { property: KtProperty ->
                if (property.contributesConstructorCode()) found.add(property)
                // Reading a property runs its getter, which may reach further fields — a getter-only
                // `val` that names no field itself is exactly this case.
                property.getter?.let { walkBodyOf(it, it.bodyExpression) }
            }
            // Only an actual call runs a function body. `::handler` merely hands it over.
            if (reference.isCallee()) {
                functionsByName[name]?.forEach { function: KtNamedFunction ->
                    walkBodyOf(function, function.bodyExpression)
                }
            }
        }

        private fun walkBodyOf(declaration: PsiElement, body: KtExpression?) {
            if (body != null && visitedBodies.add(body)) walk(body, declaration)
        }

        /** Whether this lambda is the argument of a call that invokes it during the call. */
        private fun KtLambdaExpression.runsImmediately(): Boolean {
            val callee: String = enclosingCall()?.calleeName() ?: return false
            return callee in immediateLambdaCallees
        }

        /**
         * The call this lambda is an argument of, whether trailing (`launch { }`) or parenthesised
         * (`launch({ })`). A lambda that is not an argument at all — assigned to a property, or
         * returned — has no enclosing call.
         */
        private fun KtLambdaExpression.enclosingCall(): KtCallExpression? {
            var current: PsiElement? = parent
            // Walk out through the argument wrappers: KtLambdaArgument for the trailing form,
            // KtValueArgument + KtValueArgumentList for the parenthesised one.
            while (current != null && current !is KtCallExpression && current !is KtLambdaExpression) {
                if (current is KtBlockExpression || current is KtNamedFunction) return null
                current = current.parent
            }
            return current as? KtCallExpression
        }
    }

    private companion object {
        const val IMMEDIATE_LAMBDA_CALLEES_KEY: String = "immediateLambdaCallees"

        /**
         * Callees whose lambda runs during the call. Coroutine builders are in the list not because
         * they always run in place but because they may run on another thread while the constructor
         * is still going — which is the crash this rule exists for. Deliberately absent: `lazy`,
         * every lifecycle hook, and anything that registers a callback.
         */
        val IMMEDIATE_LAMBDA_CALLEES: Set<String> = setOf(
            // Coroutines
            "launch", "async", "runBlocking", "withContext", "coroutineScope", "supervisorScope",
            "collect", "collectLatest", "onEach", "flowOn", "transform",
            // Standard-library scope functions
            "let", "also", "apply", "run", "with", "takeIf", "takeUnless", "use", "runCatching",
            "synchronized", "repeat",
            // Standard-library collection operations
            "forEach", "forEachIndexed", "map", "mapNotNull", "mapIndexed", "mapValues", "filter",
            "filterNot", "filterIsInstance", "flatMap", "any", "all", "none", "count", "sumOf",
            "fold", "reduce", "first", "firstOrNull", "last", "lastOrNull", "find", "findLast",
            "groupBy", "associate", "associateBy", "associateWith", "sortedBy",
            "sortedByDescending", "maxByOrNull", "minByOrNull", "maxOfOrNull", "minOfOrNull",
            "partition", "takeWhile", "dropWhile", "joinToString", "buildList", "buildMap",
            "buildString", "onEachIndexed", "flatten", "distinctBy", "ifEmpty",
            // Contract helpers
            "requireNotNull", "checkNotNull", "require", "check",
        )

        val PRIMITIVE_TYPES: Set<String> = setOf(
            "Boolean", "Byte", "Char", "Double", "Float", "Int", "Long", "Short",
        )

        /**
         * Whether this property puts an assignment into the constructor, which is what makes its
         * position matter. A `lateinit var`, an abstract property and a getter-only `val` assign
         * nothing; a `const val` is a compile-time constant the compiler inlines at every use, so
         * there is no field to read too early.
         */
        fun KtProperty.contributesConstructorCode(): Boolean {
            if (hasModifier(KtTokens.CONST_KEYWORD)) return false
            return initializer != null || hasDelegate()
        }

        /**
         * Whether this name reads a member of the enclosing class rather than something else that
         * happens to share the name: a member of another object (`store.items`, `store.load()`), the
         * label of a named argument (`copy(items = …)`), or the referenced half of a callable
         * reference (`::load`). An explicit `this.` qualifier is a member access.
         */
        fun KtNameReferenceExpression.isOwnMemberAccess(): Boolean {
            if (parent is KtValueArgumentName) return false
            if (parent is KtCallableReferenceExpression) return false

            // `items` stands alone; `load()` is headed by its call. Either can be the selector of a
            // qualified expression, and it is the selector's receiver that decides ownership.
            val access: KtExpression = (parent as? KtCallExpression)
                ?.takeIf { it.calleeExpression === this }
                ?: this
            val qualified: KtQualifiedExpression =
                access.parent as? KtQualifiedExpression ?: return true
            if (qualified.selectorExpression !== access) return true
            return qualified.receiverExpression is KtThisExpression
        }

        /** Whether this name is the callee of a call, rather than a value being passed around. */
        fun KtNameReferenceExpression.isCallee(): Boolean =
            (parent as? KtCallExpression)?.calleeExpression === this

        fun KtCallExpression.calleeName(): String? =
            (calleeExpression as? KtNameReferenceExpression)?.getReferencedName()

        /**
         * Whether a local declaration named [name] — a local `val`/`var`, a lambda or function
         * parameter, a `for` variable, a destructured component or a `catch` parameter — shadows the
         * member property at this reference. Only scopes between the reference and [scopeRoot] are
         * examined, which is exactly where a local could hide the member.
         */
        fun KtNameReferenceExpression.isShadowedBelow(scopeRoot: PsiElement, name: String): Boolean {
            var current: PsiElement? = this
            val stop: PsiElement? = scopeRoot.parent
            while (current != null && current !== stop) {
                if (current.declaresLocal(name)) return true
                current = current.parent
            }
            return false
        }

        fun PsiElement.declaresLocal(name: String): Boolean = when (this) {
            is KtBlockExpression -> statements.any { statement ->
                statement is KtProperty && statement.name == name ||
                    statement is KtDestructuringDeclaration && statement.declaresName(name)
            }

            is KtFunctionLiteral -> valueParameters.any { parameter ->
                parameter.name == name ||
                    parameter.destructuringDeclaration?.declaresName(name) == true
            }

            is KtNamedFunction -> valueParameters.any { it.name == name }
            is KtPropertyAccessor -> valueParameters.any { it.name == name }
            is KtForExpression -> loopParameter?.name == name ||
                destructuringDeclaration?.declaresName(name) == true

            is KtCatchClause -> catchParameter?.name == name
            else -> false
        }

        fun KtDestructuringDeclaration.declaresName(name: String): Boolean =
            entries.any { it.name == name }
    }
}
