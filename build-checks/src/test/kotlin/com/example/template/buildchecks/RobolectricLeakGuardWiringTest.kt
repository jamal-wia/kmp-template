package com.example.template.buildchecks

import java.io.File
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every Robolectric test class of the repository carries `MainDispatcherRule`, which fails a test that leaves a
 * coroutine running on `Dispatchers.Main` or on a tracked app dispatcher. There is no hook that applies it
 * automatically (core/test-utils/README.md, "Leaked coroutines"), so this test is what keeps the next class from
 * being written without it.
 *
 * Scope is a rule, not a list of modules: every `.kt` file under a `src` directory at any depth (see
 * [kotlinSourcesUnderSrc]), so a Robolectric test in a module added tomorrow is covered. The check is per class: each
 * `@RunWith(RobolectricTestRunner::class)` (or the parameterized runner, indented or not) needs a rule member before
 * the next such annotation: `@get:Rule` / `@Rule` on a property initialised with `MainDispatcherRule(...)`. A mention
 * in a comment, a string, or a plain property without the annotation does not count.
 */
class RobolectricLeakGuardWiringTest {

    private val root: File = File(requireNotNull(System.getProperty("template.repoRoot")) { "template.repoRoot is not set" })

    @Test
    fun `every Robolectric class has the leak rule`() {
        val sources: List<Pair<String, String>> =
            kotlinSourcesUnderSrc(root).map { (path, file) -> path to file.readText() }
        val classes: Map<String, List<DeclaredClass>> = declaredClasses(sources.map { (_, text) -> text })
        val lacking: List<String> = sources
            .filter { (path, text) ->
                path !in TESTS_OF_THE_RULE &&
                    "RobolectricTestRunner::class)" in text &&
                    RUNNER.containsMatchIn(stripKotlinComments(text))
            }
            .mapNotNull { (path, text) ->
                missingRules(text, classes).takeIf { it > 0 }?.let { "$path: $it class(es) without a rule" }
            }

        assertTrue(
            lacking.isEmpty(),
            "Add `@get:Rule(order = -1000) val mainLeakGuard = MainDispatcherRule()` (import " +
                "com.example.template.core.testutils.coroutines.MainDispatcherRule) to each class; if the class holds a " +
                "coroutine that outlives the test, fix the owner of that coroutine, do not drop the rule:\n" +
                lacking.joinToString("\n"),
        )
    }

    @Test
    fun `a rule in a comment or a plain property is not a rule, and each class counts on its own`() {
        // The annotation is interpolated so that no line of THIS file starts with it (the scan would take it for a
        // class).
        val runner = "@RunWith(RobolectricTestRunner::class)"
        val parameterized = "@RunWith(ParameterizedRobolectricTestRunner::class)"
        val text = """
            $runner
            class A {
                // @get:Rule val g = MainDispatcherRule()
                val notAGuard = MainDispatcherRule()
            }

                $runner
                class B {
                    @get:Rule(order = -1000)
                    val mainLeakGuard = MainDispatcherRule()
                }

            $parameterized
            class C
        """.trimIndent()

        assertEquals(2, missingRules(text, declaredClasses(listOf(text))))
    }

    @Test
    fun `a subclass is covered only when its base has the rule, directly or through its own base`() {
        val runner = "@RunWith(RobolectricTestRunner::class)"
        val text = """
            open class RuledBase {
                @get:Rule(order = -1000)
                val mainLeakGuard = MainDispatcherRule()
            }

            open class RuledMiddle : RuledBase()

            open class BareBase

            open class BareMiddle : BareBase()

            $runner
            class Direct : RuledBase()

            $runner
            class Transitive : RuledMiddle() {
            }

            $runner
            class NoRuleBase : BareBase() {
            }

            $runner
            class NoRuleTransitive : BareMiddle()

            $runner
            class UnknownBase : SomewhereElse()
        """.trimIndent()

        // Direct and Transitive inherit a rule; the other three would run without one.
        assertEquals(3, missingRules(text, declaredClasses(listOf(text))))
    }

    /** One class declared in the sources: whether its body carries the rule, and the class it extends with a call. */
    private data class DeclaredClass(val hasRule: Boolean, val base: String?)

    private fun declaredClasses(texts: List<String>): Map<String, List<DeclaredClass>> {
        val classes: MutableMap<String, MutableList<DeclaredClass>> = mutableMapOf()
        for (text in texts) {
            val code: String = stripKotlinComments(text)
            val matches: List<MatchResult> = CLASS_DECL.findAll(code).toList()
            for ((index, match) in matches.withIndex()) {
                val indent: Int = match.groupValues[1].replace("\t", "    ").length
                val end: Int = matches.drop(index + 1)
                    .firstOrNull { it.groupValues[1].replace("\t", "    ").length <= indent }
                    ?.range?.first ?: code.length
                val segment: String = code.substring(match.range.first, end)
                classes.getOrPut(match.groupValues[2]) { mutableListOf() }
                    .add(DeclaredClass(hasRule = REAL_RULE.containsMatchIn(segment), base = baseOf(segment)))
            }
        }
        return classes
    }

    /** The simple name of the class that the class declared at the start of [segment] extends with a call, if any. */
    private fun baseOf(segment: String): String? {
        val header: String = segment.substringBefore('{')
        val classAt: Int = header.indexOf("class ")
        if (classAt < 0) return null
        return INHERITS.find(header.substring(classAt))?.groupValues?.get(1)?.substringAfterLast('.')
    }

    /** Whether every class called [name] in the sources has the rule itself or extends one that does. */
    private fun resolvesToRule(
        name: String,
        classes: Map<String, List<DeclaredClass>>,
        seen: Set<String> = emptySet(),
    ): Boolean {
        val declared: List<DeclaredClass> = classes[name] ?: return false
        if (name in seen) return false
        return declared.all { declaredClass: DeclaredClass ->
            declaredClass.hasRule ||
                declaredClass.base?.let { base: String -> resolvesToRule(base, classes, seen + name) } == true
        }
    }

    private fun missingRules(text: String, classes: Map<String, List<DeclaredClass>>): Int {
        val code: String = stripKotlinComments(text)
        val starts: List<Int> = RUNNER.findAll(code).map { it.range.first }.toList()
        return starts.withIndex().count { (index, start) ->
            val end: Int = starts.getOrElse(index + 1) { code.length }
            needsRule(code.substring(start, end), classes)
        }
    }

    /** A class that extends another one inherits its rule field, and a second field would not compile. */
    private fun needsRule(segment: String, classes: Map<String, List<DeclaredClass>>): Boolean {
        if (REAL_RULE.containsMatchIn(segment)) return false
        val base: String = baseOf(segment) ?: return true
        return !resolvesToRule(base, classes)
    }

    private companion object {
        val RUNNER: Regex = Regex(
            """^[ \t]*@RunWith\((?:Parameterized)?RobolectricTestRunner::class\)[ \t\r]*$""",
            RegexOption.MULTILINE,
        )
        val REAL_RULE: Regex = Regex(
            """@(?:get:)?Rule(?:\([^)]*\))?\s+(?:@JvmField\s+)?(?:val|var)\s+\w+\s*(?::[^=\n]+)?=\s*MainDispatcherRule\(""",
        )

        val INHERITS: Regex = Regex("""(?:\)|\bclass\s+\w+)\s*:\s*([\w.]+)(?:<[^{]*?>)?\(""")
        val CLASS_DECL: Regex = Regex(
            """^([ \t]*)(?:(?:internal|private|public|open|abstract|sealed|final)\s+)*class\s+(\w+)""",
            RegexOption.MULTILINE,
        )

        /** Tests of the rule itself: they build it by hand inside `runUnderRule`, a field would nest two. */
        val TESTS_OF_THE_RULE: Set<String> = setOf(
            "core/test-utils/src/androidUnitTest/kotlin/com/example/template/core/testutils/MainDispatcherRuleTest.kt",
        )
    }
}
