import org.gradle.api.tasks.Internal
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Plain JVM module: build tooling, nothing here ships in an app. Its tests scan the Kotlin sources of every module as
// text and fail the build when a rule that used to hold by convention is broken. See README.md.
plugins {
    alias(libs.plugins.kotlinJvm)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(libs.versions.java.get()))
    }
}

java {
    sourceCompatibility = JavaVersion.toVersion(libs.versions.java.get())
    targetCompatibility = JavaVersion.toVersion(libs.versions.java.get())
}

// feature:hang-guard:begin
// Gradle TestKit (part of Gradle itself, not a library from the version catalog) is for the guards that run a script
// of `gradle/` against a small fixture build: TestHangGuardTest.
// feature:hang-guard:end
dependencies {
    testImplementation(gradleTestKit()) // feature:hang-guard:line
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.testJunit)
}

/** `-Dname=path` arguments for the test JVM, deliberately untracked (see the use below). */
class AbsolutePathArguments(@get:Internal val properties: Map<String, String>) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = properties.map { (name, value) -> "-D$name=$value" }
}

tasks.withType<Test>().configureEach {
    useJUnit()

    // The guards explain themselves in the assertion message (which pattern, which file, what to use instead); without
    // the full format the console shows only "AssertionError at ...".
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }

    // feature:hang-guard:begin
    // The script under test. A path as a system property (not a relative guess from the working directory), and an
    // input of the task, so editing the script reruns the test instead of leaving it UP-TO-DATE. A guard for another
    // `gradle/*.gradle.kts` script is declared the same way: an `inputs.file(...)` and one more "template.<name>" entry in
    // the AbsolutePathArguments below.
    val hangGuardScript = rootProject.layout.projectDirectory.file("gradle/test-hang-guard.gradle.kts")
    inputs.file(hangGuardScript).withPropertyName("hangGuardScript")
    // feature:hang-guard:end

    // The guards read the Kotlin of EVERY module at any depth (core/<module>/src as well as <module>/src) as text.
    // Declared as inputs (hidden directories and build output pruned), so an edit in any module reruns the guards
    // instead of leaving the task UP-TO-DATE. The pattern equals the area the tests walk. Relative path sensitivity
    // keeps the task cacheable across checkouts.
    inputs.files(
        rootProject.layout.projectDirectory.asFileTree.matching {
            include("**/src/**/*.kt")
            exclude(".*/**", "**/build/**")
        },
    )
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("moduleSourcesScannedByTheGuards")

    // feature:hang-guard:begin
    // TestKit's own Gradle user home and project cache: the compiled fixture scripts are reused between the runs of one
    // test class, which is what keeps it fast, and nothing is written into the developer's ~/.gradle.
    //
    // feature:hang-guard:end
    // The absolute paths reach the test as JVM arguments that are NOT task inputs: as systemProperty values they
    // would be part of the cache key, and the same sources in another checkout would never hit the cache.
    jvmArgumentProviders += AbsolutePathArguments(
        mapOf(
            "template.hangGuardScript" to hangGuardScript.asFile.absolutePath, // feature:hang-guard:line
            "template.repoRoot" to rootProject.layout.projectDirectory.asFile.absolutePath,
            "template.testKitDir" to layout.buildDirectory.dir("testkit").get().asFile.absolutePath, // feature:hang-guard:line
        ),
    )
}
