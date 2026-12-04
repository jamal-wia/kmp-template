package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.RuleSet
import io.gitlab.arturbosch.detekt.api.RuleSetProvider

/**
 * Registers this project's own detekt rules. Discovered by detekt through the ServiceLoader entry
 * in `META-INF/services/io.gitlab.arturbosch.detekt.api.RuleSetProvider`.
 */
class ProjectRuleSetProvider : RuleSetProvider {

    override val ruleSetId: String = RULE_SET_ID

    override fun instance(config: Config): RuleSet = RuleSet(
        ruleSetId,
        listOf(
            ExplicitTypeAnnotation(config), // feature:rule-explicit-types:line
            KoinBindInsteadOfTypeArgument(config), // feature:rule-koin-bind-over-type-argument:line
            KoinFunctionArgumentToConstructor(config), // feature:rule-koin-no-function-arguments:line
            KoinInlineGetArgument(config), // feature:rule-koin-no-inline-get:line
            KoinSingleRequiresReason(config), // feature:rule-koin-single-reason:line
            KoinSingleTagOnFactory(config), // feature:rule-koin-single-reason:line
            NativeIllegalTestName(config), // feature:native-test-names:line
            PropertyUsedBeforeDeclaration(config), // feature:rule-property-before-declaration:line
        ),
    )

    companion object {
        const val RULE_SET_ID: String = "project"
    }
}
