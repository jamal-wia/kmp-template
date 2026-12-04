plugins {
    id("convention.kmp.library")
    id("convention.compose")
}

// Test tags only — string constants and one modifier. No test framework: production screens use it.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.ui)
        }
    }
}

android {
    namespace = "com.example.template.core.testing"
}
