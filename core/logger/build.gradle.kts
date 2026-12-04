plugins {
    id("convention.kmp.library")
    alias(libs.plugins.kotlinSerialization) // feature:crash-capture:line
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // api: AppLogging.loggerFactory hands kmptoolkit Loggers to other kmptoolkit libraries
            // (the uploader), and LogSink is what a crash reporter installs.
            api(libs.kmptoolkit.logging)
            implementation(libs.kotlinx.serialization.json) // feature:crash-capture:line
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

android {
    namespace = "com.example.template.core.logger"
    // isDebugBinary reads this module's BuildConfig.DEBUG, which follows the app's variant.
    buildFeatures {
        buildConfig = true
    }
}
