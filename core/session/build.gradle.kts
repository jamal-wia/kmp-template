plugins {
    id("convention.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.coroutines)
            implementation(projects.core.logger)
        }
        commonTest.dependencies {
            implementation(projects.core.testUtils)
        }
    }
}

android {
    namespace = "com.example.template.core.session"
}
