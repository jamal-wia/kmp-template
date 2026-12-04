plugins {
    id("convention.kmp.library")
    id("convention.compose")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.util)
            implementation(projects.core.settings)
            implementation(projects.core.testing)

            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.material3)
            api(libs.compose.ui)
            api(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.coil.compose) // feature:user-avatar:line
        }
    }
}

compose.resources {
    // Public: features and the app reach the shared strings (Retry, error messages...) through it.
    publicResClass = true
    packageOfResClass = "com.example.template.core.designsystem.resources"
}

android {
    namespace = "com.example.template.core.designsystem"
}

dependencies {
    "debugImplementation"(libs.compose.uiTooling)
}
