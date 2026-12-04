plugins {
    id("convention.feature")
    id("convention.robolectric")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.database)
            implementation(projects.core.network)
            implementation(projects.core.outbox)
            implementation(projects.core.session)
        }
        commonTest.dependencies {
            implementation(libs.kmptoolkit.uploader.testing)
        }
    }
}

compose.resources {
    packageOfResClass = "com.example.template.feature.sample.resources"
}

android {
    namespace = "com.example.template.feature.sample"
}

dependencies {
    testImplementation(libs.compose.uiTestJunit4)
}
