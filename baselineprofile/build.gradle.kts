// Generates the baseline profile shipped inside the release APK: Android compiles the code it lists
// ahead of time at install instead of interpreting it on the first launches. Run on a device or an
// emulator (API 28+):
//
//     ./gradlew :app:generateReleaseBaselineProfile
//
// The plugin builds a non-minified release of :app, runs BaselineProfileGenerator against it and writes
// baseline-prof.txt under app/src/release/generated/baselineProfiles/ — commit that file.

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidTest)
    alias(libs.plugins.kotlinAndroid)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.example.template.baselineprofile"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.java.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.java.get())
    }

    defaultConfig {
        // The macrobenchmark harness needs API 28+, whatever the app's own minSdk.
        minSdk = 28
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(libs.versions.java.get()))
    }
}

baselineProfile {
    // Measuring with the display off gives steadier numbers.
    enableEmulatorDisplay = false
}

dependencies {
    implementation(libs.androidx.testExt.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
