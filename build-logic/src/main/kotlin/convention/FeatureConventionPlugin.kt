package convention

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.project
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * `convention.feature` — a `feature:*` module: a [KmpLibraryConventionPlugin] library with Compose,
 * kotlinx.serialization and the dependencies every feature screen is written against — Decompose and
 * DecomposeNavigator for screens, Koin for wiring, the design system, the shared test tags and the
 * test kit.
 *
 * What a feature needs beyond that (network, database, settings...) stays explicit in its own build
 * file, so the build file still says what the feature touches.
 */
class FeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("convention.kmp.library")
            pluginManager.apply("convention.compose")
            pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")

            extensions.configure<KotlinMultiplatformExtension> {
                sourceSets.getByName("commonMain").dependencies {
                    implementation(project(":core:coroutines"))
                    implementation(project(":core:designsystem"))
                    implementation(project(":core:logger"))
                    implementation(project(":core:testing"))
                    implementation(project(":core:util"))

                    implementation(libs.library("compose-runtime"))
                    implementation(libs.library("compose-foundation"))
                    implementation(libs.library("compose-material3"))
                    implementation(libs.library("compose-ui"))
                    implementation(libs.library("compose-components-resources"))
                    implementation(libs.library("compose-uiToolingPreview"))
                    implementation(libs.library("androidx-lifecycle-runtimeCompose"))

                    implementation(libs.library("decompose"))
                    implementation(libs.library("decompose-compose"))
                    implementation(libs.library("decomposeNavigator-core"))
                    implementation(libs.library("essenty-lifecycle-coroutines"))
                    implementation(libs.library("koin-core"))
                    implementation(libs.library("koin-compose"))
                    implementation(libs.library("kotlinx-coroutines-core"))
                    implementation(libs.library("kotlinx-serialization-json"))
                }
                sourceSets.getByName("commonTest").dependencies {
                    implementation(project(":core:test-utils"))
                    implementation(libs.library("kotlin-test"))
                    implementation(libs.library("kotlinx-coroutines-test"))
                }
            }

            // ui-tooling only in debug: its manifest exports PreviewActivity, which has no place in a
            // release APK. "Run preview on device" deploys the debug variant, so previews keep working.
            dependencies.add("debugImplementation", libs.library("compose-uiTooling"))
        }
    }
}
