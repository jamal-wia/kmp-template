package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.RuleSet
import io.gitlab.arturbosch.detekt.api.RuleSetProvider
import java.io.File // feature:rule-koin-support:line
import java.util.ServiceLoader
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Guards the wiring rather than the behaviour. Every rule test can stay green while the ruleset
 * id drifts from the `project:` block in `detekt.yml`, or the rule is dropped from the provider —
 * in either case the rule silently stops running in every real detekt invocation.
 */
class ProjectRuleSetProviderTest {

    private val provider: ProjectRuleSetProvider = ProjectRuleSetProvider()

    @Test
    fun `ruleset id matches the section name used in detekt yml`() {
        assertEquals("project", provider.ruleSetId)
    }

    @Test
    fun `provides every rule this module defines`() {
        val ruleSet: RuleSet = provider.instance(Config.empty)

        assertEquals(
            listOf<String>(
                "ExplicitTypeAnnotation", // feature:rule-explicit-types:line
                "KoinBindInsteadOfTypeArgument", // feature:rule-koin-bind-over-type-argument:line
                "KoinFunctionArgumentToConstructor", // feature:rule-koin-no-function-arguments:line
                "KoinInlineGetArgument", // feature:rule-koin-no-inline-get:line
                "KoinSingleRequiresReason", // feature:rule-koin-single-reason:line
                "KoinSingleTagOnFactory", // feature:rule-koin-single-reason:line
                "NativeIllegalTestName", // feature:native-test-names:line
                "PropertyUsedBeforeDeclaration", // feature:rule-property-before-declaration:line
            ),
            ruleSet.rules.map { it.ruleId },
        )
    }

    // feature:rule-koin-support:begin
    /**
     * A rule that is in the provider but not `active: true` in `detekt.yml` is a rule that never runs: detekt
     * switches third-party rules off unless the config turns them on. The Koin rules are checked here by id, in the
     * file the build reads, so dropping or typing the flag wrong cannot pass unnoticed.
     */
    @Test
    fun `every Koin rule is switched on in detekt yml and honours NoDetekt`() {
        val config: String = File(repoRoot(), "detekt.yml").readText()

        listOf<String>(
            "KoinSingleRequiresReason", // feature:rule-koin-single-reason:line
            "KoinSingleTagOnFactory", // feature:rule-koin-single-reason:line
            "KoinBindInsteadOfTypeArgument", // feature:rule-koin-bind-over-type-argument:line
            "KoinInlineGetArgument", // feature:rule-koin-no-inline-get:line
            "KoinFunctionArgumentToConstructor", // feature:rule-koin-no-function-arguments:line
        ).forEach { ruleId: String ->
            val block: String = ruleBlock(config, ruleId)
            assertTrue(Regex("""(?m)^\s+active:\s*true\s*$""").containsMatchIn(block), "$ruleId is not active: true")
            assertTrue(block.contains("- 'NoDetekt'"), "$ruleId does not honour @NoDetekt")
        }
    }

    @Test
    fun `the block scan finds only the named rule`() {
        val config = "project:\n  A:\n    active: true\n  B:\n    active: false\n"

        assertTrue(ruleBlock(config, "A").contains("true"))
        assertTrue(!ruleBlock(config, "A").contains("false"))
        assertTrue(ruleBlock(config, "B").contains("false"))
    }

    /** The lines of the rule's entry: from `  Id:` to the next entry at the same indent. */
    private fun ruleBlock(config: String, ruleId: String): String {
        val lines: List<String> = config.lines()
        val start: Int = lines.indexOfFirst { it == "  $ruleId:" }
        require(start >= 0) { "$ruleId has no entry in detekt.yml" }
        val end: Int = (start + 1 until lines.size).firstOrNull { index ->
            lines[index].matches(Regex("""^  \S.*:\s*$"""))
        } ?: lines.size
        return lines.subList(start, end).joinToString("\n")
    }

    private fun repoRoot(): File {
        var dir: File = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("no settings.gradle.kts above ${File("").absolutePath}")
        }
        return dir
    }
    // feature:rule-koin-support:end

    @Test
    fun `is discoverable through the ServiceLoader entry detekt uses`() {
        // detekt finds third-party rules only via META-INF/services; a missing or misspelled
        // resource file leaves the module compiled, tested and completely inert.
        val discovered: List<RuleSetProvider> = ServiceLoader
            .load(RuleSetProvider::class.java, ProjectRuleSetProvider::class.java.classLoader)
            .toList()

        assertTrue(
            discovered.any { it is ProjectRuleSetProvider },
            "ProjectRuleSetProvider not registered; found: ${discovered.map { it.ruleSetId }}",
        )
    }
}
