import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The renderer of `./gradlew screenshot` (README.md next to this file). A library that only ever lands on the
// unit-test classpath of the module being rendered, and only in a build that runs the screenshot task: the wiring in
// screenshot.gradle.kts adds it there, so no application, test run or APK carries it otherwise.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(libs.versions.java.get()))
        }
    }

    sourceSets {
        androidMain.dependencies {
            // api: a snippet is compiled in the rendered module with star imports of these packages (Compose,
            // Material 3, the project's theme), so they must be on its test compile classpath whatever it declares.
            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.ui)
            api(libs.compose.material3)
            api(project(":core:designsystem"))
            // The app's way of switching the language: the platform locale and the reading direction together.
            implementation(libs.kmptoolkit.language)
            implementation(libs.kmptoolkit.language.compose)

            // api: the generated runner class in the rendered module is a JUnit class run by Robolectric, and the
            // module may not have either on its own test classpath.
            api(libs.junit)
            api(libs.robolectric)
            api(libs.compose.uiTest)
            // ComponentActivity: the renderer starts it, and this module's manifest declares it for a rendered
            // module whose own manifest has none.
            implementation(libs.androidx.activity.compose)
        }
    }
}

android {
    namespace = "com.example.template.tools.screenshot"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.java.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.java.get())
    }
}

// feature:compose-stability:begin
composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose-stability.conf"))
}
// feature:compose-stability:end
