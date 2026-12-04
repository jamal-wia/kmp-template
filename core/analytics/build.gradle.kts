plugins {
    id("convention.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.logger)
            implementation(projects.core.session)
        }
    }
}

android {
    namespace = "com.example.template.core.analytics"
}
