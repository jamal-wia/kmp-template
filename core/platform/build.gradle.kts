plugins {
    id("convention.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.logger)
            api(libs.kotlinx.coroutines.core)
        }
    }
}

android {
    namespace = "com.example.template.core.platform"
}
