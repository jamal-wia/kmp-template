plugins {
    id("convention.feature")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.settings)
        }
        commonTest.dependencies {
            implementation(libs.kmptoolkit.storage.testing)
        }
    }
}

compose.resources {
    packageOfResClass = "com.example.template.feature.settings.resources"
}

android {
    namespace = "com.example.template.feature.settings"
}
