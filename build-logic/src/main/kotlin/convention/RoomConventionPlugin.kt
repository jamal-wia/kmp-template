package convention

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.dsl.DependencyHandler

/**
 * `convention.room` — puts Room's KSP compiler on every KSP configuration of the module, and fails the build when
 * one is left without it. Applied next to `alias(libs.plugins.ksp)` in the module that holds the `@Database` class.
 *
 * Room needs its compiler in every KSP configuration of a module: the Kotlin Multiplatform plugin creates one per
 * compilation (`kspAndroid`, `kspIosSimulatorArm64`, `kspIosSimulatorArm64Test`, `kspCommonMainMetadata`, ...). The
 * compiler is added here, once, to each configuration at the moment it is created, so a new target or test
 * compilation gets it too. A hand-written list misses the next one, and the miss shows only at run time on iOS: the
 * Room-generated `RoomDatabaseConstructor` is missing.
 *
 * It must not wait for `afterEvaluate`: by then the KSP tasks have taken their processors, run with none, and the
 * generated code is missing. `configurations.configureEach` runs for the configurations that exist and for every one
 * created later.
 *
 * KSP's own tooling configurations (`ksp`, `kspPluginClasspath*`) are not processor configurations.
 */
class RoomConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            // withPlugin, so the order of the plugins block does not matter. It silently does nothing if the KSP
            // plugin never arrives, so the callback records that it ran and the guard below insists on it.
            var kspApplied = false
            val projectDependencies: DependencyHandler = dependencies
            pluginManager.withPlugin(KSP_PLUGIN_ID) {
                kspApplied = true
                configurations.configureEach {
                    if (name.isKspProcessorConfiguration()) {
                        projectDependencies.add(name, libs.library("room-compiler"))
                    }
                }
            }

            // Guard: a KSP configuration without the Room compiler fails the build here instead of surfacing at
            // run time. Checked after every project is evaluated, when no configuration can still be created.
            gradle.projectsEvaluated {
                check(kspApplied) {
                    "$path applies convention.room without the KSP plugin (${KSP_PLUGIN_ID}), so it did nothing. " +
                        "Add alias(libs.plugins.ksp)."
                }
                val roomCompiler = libs.library("room-compiler").get()
                val missing: List<String> = configurations
                    .filter { it.name.isKspProcessorConfiguration() }
                    .filter { configuration ->
                        configuration.dependencies.none { it.group == roomCompiler.group && it.name == roomCompiler.name }
                    }
                    .map { it.name }
                if (missing.isNotEmpty()) {
                    throw GradleException("$path: KSP configurations without the Room compiler: $missing")
                }
            }
        }
    }

    private fun String.isKspProcessorConfiguration(): Boolean =
        startsWith("ksp") && this != "ksp" && !contains("PluginClasspath")

    private companion object {
        const val KSP_PLUGIN_ID = "com.google.devtools.ksp"
    }
}
