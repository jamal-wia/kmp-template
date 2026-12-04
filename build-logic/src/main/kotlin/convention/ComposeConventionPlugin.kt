package convention

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

/**
 * `convention.compose` — Compose Multiplatform for a module that has UI: the two Compose plugins and one
 * shared Compose compiler configuration.
 *
 * The configuration is the reason this is a plugin and not two `alias(...)` lines: the stability file
 * changes the compiled output (types listed there count as stable, so composables taking them can
 * skip), and it must reach every module that compiles composables, not just the app.
 *
 * Declares no Compose runtime dependencies on purpose: modules need different sets, and a uniform set
 * would hand modules dependencies they do not use.
 */
class ComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.compose")
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

            extensions.configure<ComposeCompilerGradlePluginExtension> {
                // Read after a RELEASE build (debug uses the interpreted runtime) to see which
                // composables are skippable and which parameters are unstable.
                reportsDestination.set(layout.buildDirectory.dir("compose_compiler"))
                metricsDestination.set(layout.buildDirectory.dir("compose_compiler"))
                // feature:compose-stability:begin
                stabilityConfigurationFiles.add(
                    rootProject.layout.projectDirectory.file("compose-stability.conf"),
                )
                // feature:compose-stability:end
                includeSourceInformation.set(true)
            }
        }
    }
}
