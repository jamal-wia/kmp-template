package convention

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.powerassert.gradle.PowerAssertGradleExtension // feature:power-assert:line

/**
 * `convention.kmp.library` — a Kotlin Multiplatform library for the app: Android + iOS (arm64 device,
 * arm64 simulator), Java bytecode level and compile/min SDK from the catalog, and Power-Assert messages in
 * tests.
 *
 * `namespace` deliberately stays in each module's own build file: it is not mechanically derivable
 * from the Gradle path, and a wrong guess surfaces later as a resource-merging failure that is tedious
 * to trace back here.
 *
 * These are `Plugin<Project>` classes rather than precompiled `*.gradle.kts` script plugins for a hard
 * reason: a precompiled script plugin makes Gradle generate accessors by applying the plugins in a
 * synthetic project that reads no Gradle properties, so `android.builtInKotlin=false` cannot reach it,
 * and AGP 9 then refuses `com.android.library` next to `kotlin.multiplatform`.
 */
class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("com.android.library")
            pluginManager.apply("org.jetbrains.kotlin.plugin.power-assert") // feature:power-assert:line

            extensions.configure<KotlinMultiplatformExtension> {
                androidTarget {
                    compilerOptions {
                        jvmTarget.set(JvmTarget.fromTarget(libs.version("java")))
                    }
                }
                iosArm64()
                iosSimulatorArm64()
                // Declared directly in every module's commonTest: KGP picks kotlin-test's JUnit variant
                // for the Android unit tests only from a direct dependency, not from one that arrives
                // through :core:test-utils.
                sourceSets.getByName("commonTest").dependencies {
                    implementation(libs.library("kotlin-test"))
                }
            }

            extensions.configure<LibraryExtension> {
                compileSdk = libs.intVersion("android-compileSdk")
                defaultConfig {
                    minSdk = libs.intVersion("android-minSdk")
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.toVersion(libs.version("java"))
                    targetCompatibility = JavaVersion.toVersion(libs.version("java"))
                }
            }

            configurePowerAssert() // feature:power-assert:line
            requireRobolectricForSrcTest()
        }
    }
}

// feature:power-assert:begin
/**
 * Power-Assert rewrites the failure message of a bare boolean assertion to show every sub-expression's
 * value. It changes no verdict. `assertEquals` is deliberately absent: it already prints both sides.
 * The source sets are named so that a production source set can never pick the rewrite up.
 */
internal fun Project.configurePowerAssert() {
    extensions.configure<PowerAssertGradleExtension> {
        functions.set(listOf("kotlin.test.assertTrue", "kotlin.test.assertFalse", "kotlin.assert"))
        includedSourceSets.set(listOf("commonTest", "androidUnitTest", "iosTest"))
    }
}
// feature:power-assert:end

/**
 * A `src/test/` directory holds Robolectric tests, which fail at RUNTIME with a resource-not-found when
 * `isIncludeAndroidResources` is off. Make the build say so instead.
 */
private fun Project.requireRobolectricForSrcTest() {
    afterEvaluate {
        val hasSrcTest: Boolean = layout.projectDirectory.dir("src/test").asFile.isDirectory
        if (hasSrcTest) {
            check(pluginManager.hasPlugin("convention.robolectric")) {
                "$path has a src/test/ source set but does not apply convention.robolectric, so " +
                    "isIncludeAndroidResources is off and Robolectric tests will fail at runtime. " +
                    "Add id(\"convention.robolectric\")."
            }
        }
    }
}
