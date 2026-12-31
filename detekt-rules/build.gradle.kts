import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Plain JVM module — this is a build-time detekt plugin, not app code. It is loaded into
// detekt's own classloader when the :detekt / :detektDiff tasks run, so it must not depend on
// Android or Kotlin Multiplatform machinery.
plugins {
    alias(libs.plugins.kotlinJvm)
}

kotlin {
    compilerOptions {
        // Matches the JVM target of the rest of the project's JVM output.
        jvmTarget.set(JvmTarget.fromTarget(libs.versions.java.get()))
    }
}

java {
    sourceCompatibility = JavaVersion.toVersion(libs.versions.java.get())
    targetCompatibility = JavaVersion.toVersion(libs.versions.java.get())
}

dependencies {
    // compileOnly: detekt provides its own API at analysis time. Bundling it would put a second
    // copy of the API (and the embedded Kotlin compiler it pulls in) on detekt's classpath.
    compileOnly(libs.detekt.api)

    testImplementation(libs.detekt.test)
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.testJunit)
    // detekt-test needs the API on the test runtime classpath, which compileOnly does not provide.
    testImplementation(libs.detekt.api)
}

tasks.withType<Test>().configureEach {
    useJUnit()
}
