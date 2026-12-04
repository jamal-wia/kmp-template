package convention

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * `convention.robolectric` — JVM-side Android tests through Robolectric (`src/test/`, no emulator).
 *
 * `isIncludeAndroidResources` is the part that matters and the part that is easy to forget: without it
 * Robolectric cannot inflate Android resources, and Compose UI tests fail at runtime instead of at
 * compile time.
 *
 * Provides only what every Robolectric module needs. Compose UI test artifacts stay in the module that
 * uses them: a module may run Robolectric with no Compose UI at all.
 */
class RobolectricConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            // withPlugin, so the order of the plugins block does not matter. It silently does nothing if
            // the Android library plugin never arrives, so the callback records that it ran and
            // afterEvaluate insists on it.
            var configured = false
            pluginManager.withPlugin("com.android.library") {
                configured = true
                extensions.configure<LibraryExtension> {
                    testOptions {
                        unitTests {
                            isIncludeAndroidResources = true
                        }
                    }
                }
                dependencies {
                    add("testImplementation", libs.library("robolectric"))
                    add("testImplementation", libs.library("androidx-testExt-junit"))
                    add("testImplementation", libs.library("kotlin-testJunit"))
                }
            }
            afterEvaluate {
                check(configured) {
                    "$path applies convention.robolectric without an Android library plugin, so it did " +
                        "nothing. Apply convention.kmp.library as well."
                }
            }
        }
    }
}
