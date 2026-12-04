package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.Finding
import io.gitlab.arturbosch.detekt.test.lint
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class ExplicitTypeAnnotationTest {

    private val rule: ExplicitTypeAnnotation = ExplicitTypeAnnotation()

    /**
     * Names of the declarations reported, in source order — asserted instead of a bare count, so
     * a test cannot pass with the right number of findings pointing at the wrong declarations.
     * The name is read back out of the message, since `Entity.name` is deprecated in detekt 1.23.
     */
    private fun reported(code: String): List<String> = rule.lint(code).map { finding ->
        QUOTED_NAME.find(finding.message)?.groupValues?.get(1)
            ?: error("message does not name a declaration: ${finding.message}")
    }

    // ── The rule's identity ─────────────────────────────────────────────────────────────────
    // These bind the rule to detekt.yml and to every baseline entry. Renaming either silently
    // deactivates the rule repo-wide while every behavioural test below still passes.

    @Test
    fun `issue id is the name detekt config and baseline entries key on`() {
        assertEquals("ExplicitTypeAnnotation", rule.issue.id)
    }

    @Test
    fun `finding signature carries the declaration, not just its name`() {
        // Regression guard. Reporting `Entity.from(nameIdentifier)` yields the signature
        // `Test.kt$repository`, which as a baseline ID suppresses every future declaration
        // named `repository` in any file of that name — including code written afterwards.
        val findings: List<Finding> = rule.lint(
            """
            fun createRepository() = Any()
            val repository = createRepository()
            """.trimIndent(),
        )

        val signature: String = findings.single().entity.signature
        assertTrue(
            signature.contains("val repository = createRepository()"),
            "signature must contain the declaration text, was: $signature",
        )
    }

    // ── Properties: type is invisible → must report ──────────────────────────────────────────

    @Test
    fun `reports a property initialized from a function call`() {
        assertEquals(listOf("repository"), reported("val repository = createRepository()"))
    }

    @Test
    fun `reports a local variable initialized from a function call`() {
        assertEquals(
            listOf("result"),
            reported(
                """
                fun outer() {
                    val result = process()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a var property, not only a val`() {
        assertEquals(
            listOf("mutable"),
            reported(
                """
                fun read(): Int = 0
                var mutable = read()
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a property declared in a class body`() {
        assertEquals(
            listOf("value"),
            reported(
                """
                fun read(): Int = 0
                class Holder {
                    private val value = read()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a property inside a companion object`() {
        assertEquals(
            listOf("shared"),
            reported(
                """
                class Holder {
                    companion object {
                        val shared = build()
                    }
                }
                fun build(): Int = 0
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a bare name reference initializer`() {
        // `val alias = existing` and `val mode = Mode.STRICT` hide their type exactly like a
        // call does. Accepting name references would gut the rule for every aliasing declaration.
        assertEquals(
            listOf("alias", "mode"),
            reported(
                """
                fun outer(existing: String) {
                    val alias = existing
                    val mode = Mode.STRICT
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports expressions whose type is evident but not written out`() {
        // Deliberate strictness: the convention's exception is for literals, not for anything a
        // reader could infer. Arithmetic, concatenation and qualified references all report.
        assertEquals(
            listOf("total", "greeting", "dispatcher", "negated"),
            reported(
                """
                fun outer(name: String, flag: Boolean) {
                    val total = 1 + 2
                    val greeting = "a " + name
                    val dispatcher = Dispatchers.IO
                    val negated = !flag
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports if and when expression bodies`() {
        assertEquals(
            listOf("sign", "label"),
            reported(
                """
                fun sign(x: Int) = if (x > 0) 1 else -1
                fun label(x: Int) = when (x) {
                    0 -> "zero"
                    else -> "other"
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a property initialized to null`() {
        assertEquals(listOf("nothing"), reported("val nothing = null"))
    }

    @Test
    fun `reports a property whose expression-body getter hides the type`() {
        assertEquals(
            listOf("cached"),
            reported(
                """
                fun compute(): Int = 0
                val cached get() = compute()
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `prefers the initializer over a custom getter when a property has both`() {
        // The initializer decides the property's type; the getter is a separate concern. A
        // self-evident initializer must win even when the getter body is not self-evident.
        assertEquals(
            emptyList(),
            reported(
                """
                class Holder {
                    val count = 0
                        get() = compute()
                }
                fun compute(): Int = 0
                """.trimIndent(),
            ),
        )
    }

    // ── Properties: type is written on the line → must stay silent ──────────────────────────

    @Test
    fun `does not report a property with an explicit type`() {
        assertEquals(emptyList(), reported("val repository: Any = createRepository()"))
    }

    @Test
    fun `does not report primitive literals whose type the literal already names`() {
        assertEquals(
            emptyList(),
            reported(
                """
                val count = 0
                val flag = false
                val name = "Alice"
                val ratio = 0.5f
                val big = 1_000_000L
                val letter = 'c'
                val precise = 0.5
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report a string template`() {
        assertEquals(
            emptyList(),
            reported(
                """
                fun outer(name: String) {
                    val greeting = "Hello ${'$'}name"
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report a signed numeric literal`() {
        assertEquals(
            emptyList(),
            reported(
                """
                val below = -1
                val above = +2.5
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report a constructor call`() {
        assertEquals(emptyList(), reported("val matcher = SlidingWindowMatcher(0)"))
    }

    @Test
    fun `treats a safe-qualified call exactly like its dot-qualified twin`() {
        // KtSafeQualifiedExpression is a sibling of KtDotQualifiedExpression, not a subclass, so
        // matching only the latter judged `a.B()` and `a?.B()` differently.
        assertEquals(
            listOf("factoryDot", "factorySafe"),
            reported(
                """
                fun outer(outer: Outer?, holder: Holder) {
                    val nestedDot = Outer.Nested()
                    val nestedSafe = outer?.Nested()
                    val factoryDot = holder.build()
                    val factorySafe = outer?.build()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report a call with an explicit type argument`() {
        // `emptyList<Ayah>()` writes its type out in full, lowercase callee notwithstanding.
        assertEquals(
            listOf("inferred"),
            reported(
                """
                fun outer() {
                    val empty = emptyList<String>()
                    val inferred = emptyList()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report a cast`() {
        assertEquals(
            emptyList(),
            reported(
                """
                fun outer(context: Any) {
                    val activity = context as Activity
                    val text = context as? CharSequence
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report an object literal that names a supertype`() {
        assertEquals(
            listOf("bare"),
            reported(
                """
                fun outer() {
                    val task = object : Runnable {
                        override fun run() {}
                    }
                    val bare = object {
                        val x = 0
                    }
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report a parenthesized literal`() {
        assertEquals(emptyList(), reported("val count = (0)"))
    }

    @Test
    fun `does not report a const property with a literal`() {
        assertEquals(emptyList(), reported("const val LIMIT = 10"))
    }

    // ── Declarations the rule deliberately does not visit ────────────────────────────────────

    @Test
    fun `does not report a destructuring declaration`() {
        // Known, accepted false negative: Kotlin does allow `val (a: Int, b: String) = pair()`,
        // but a destructuring declaration is not a KtProperty, so visitProperty never sees it.
        assertEquals(
            listOf("pair"),
            reported(
                """
                fun outer() {
                    val (first, second) = pair()
                }
                fun pair() = 1 to 2
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report a loop variable`() {
        assertEquals(
            emptyList(),
            reported(
                """
                fun outer(items: List<String>, pairs: Map<String, Int>) {
                    for (item in items) {
                        println(item)
                    }
                    for ((key, value) in pairs) {
                        println(key)
                    }
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report a catch parameter`() {
        assertEquals(
            emptyList(),
            reported(
                """
                fun outer() {
                    try {
                        println("x")
                    } catch (e: Exception) {
                        println(e)
                    }
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report lambda parameters`() {
        assertEquals(
            emptyList(),
            reported(
                """
                fun outer(items: List<String>) {
                    items.forEach { item -> println(item) }
                }
                """.trimIndent(),
            ),
        )
    }

    // ── Delegated properties — checked, not exempt ──────────────────────────────────────────

    @Test
    fun `reports a delegated property`() {
        // `by inject()` / `by remember` is the case the rule exists for: the type lives in
        // another file. Delegates annotate like any other property.
        assertEquals(
            listOf("repo", "cached", "state"),
            reported(
                """
                class Holder {
                    val repo by inject()
                    val cached by lazy { compute() }
                }
                fun outer() {
                    val state by remember { mutableStateOf(0) }
                }
                fun compute(): Int = 0
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report a delegated property that already has an explicit type`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class Holder {
                    val repo: Repository by inject()
                    val cached: Int by lazy { compute() }
                }
                fun compute(): Int = 0
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `uses the delegate wording for a delegated property`() {
        val findings: List<Finding> = rule.lint("class Holder { val repo by inject() }")

        assertEquals("Delegated property 'repo' has no explicit type.", findings.single().message)
    }

    // ── Functions ───────────────────────────────────────────────────────────────────────────

    @Test
    fun `reports an expression-body function without a return type`() {
        assertEquals(
            listOf("computeScore"),
            reported("fun computeScore(words: List<Word>) = words.sumOf { it.confidence }"),
        )
    }

    @Test
    fun `does not report an expression-body function with a return type`() {
        assertEquals(
            emptyList(),
            reported("fun computeScore(words: List<Word>): Double = words.sumOf { it.confidence }"),
        )
    }

    @Test
    fun `does not report an expression-body function returning a constructor call`() {
        assertEquals(emptyList(), reported("fun buildMatcher(config: Int) = SlidingWindowMatcher(config)"))
    }

    @Test
    fun `does not report an expression-body function returning a literal`() {
        assertEquals(emptyList(), reported("fun answer() = 42"))
    }

    @Test
    fun `does not report a block-body function without a return type`() {
        assertEquals(
            emptyList(),
            reported(
                """
                fun perform() {
                    println("done")
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not report an abstract function without a body`() {
        assertEquals(
            emptyList(),
            reported(
                """
                interface Port {
                    fun perform()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports an overriding expression-body function without a return type`() {
        assertEquals(
            listOf("compute"),
            reported(
                """
                class Impl : Port {
                    override fun compute() = read()
                }
                fun read(): Int = 0
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports modified expression-body functions the same as plain ones`() {
        assertEquals(
            listOf("load", "plus", "combine"),
            reported(
                """
                suspend fun load() = fetch()
                operator fun Int.plus(other: String) = concat(other)
                infix fun Int.combine(other: Int) = merge(other)
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a local function without a return type`() {
        assertEquals(
            listOf("inner"),
            reported(
                """
                fun outer(): Int {
                    fun inner() = read()
                    return inner()
                }
                fun read(): Int = 0
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a try expression body`() {
        assertEquals(
            listOf("load"),
            reported("fun load() = try { read() } catch (e: Exception) { null }"),
        )
    }

    // ── Compounding and degenerate input ────────────────────────────────────────────────────

    @Test
    fun `reports nothing for an empty file`() {
        assertEquals(emptyList(), reported(""))
    }

    @Test
    fun `reports nothing for a file with only a package and imports`() {
        assertEquals(
            emptyList(),
            reported(
                """
                package com.example.template.sample

                import kotlin.math.max
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports every offending declaration, identified individually`() {
        assertEquals(
            listOf("read", "first", "second"),
            reported(
                """
                fun read() = source()
                val first = read()
                val second = read()
                fun source(): Int = 0
                """.trimIndent(),
            ),
        )
    }

    private companion object {
        private val QUOTED_NAME: Regex = Regex("'([^']+)'")
    }

    @Test
    fun `reports a nested declaration as well as the function containing it`() {
        // Findings compound rather than shadow. The order is inner-first: the visitor descends
        // into children before reporting the declaration it is visiting.
        assertEquals(
            listOf("inner", "outer"),
            reported(
                """
                fun outer() = run {
                    val inner = compute()
                    inner
                }
                fun compute(): Int = 0
                """.trimIndent(),
            ),
        )
    }
}
