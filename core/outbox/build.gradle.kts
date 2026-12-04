plugins {
    id("convention.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.coroutines)
            implementation(projects.core.logger)
            implementation(projects.core.network)
            implementation(projects.core.platform)
            implementation(projects.core.session)
            // api: features implement OutboxHandler (a kmptoolkit UploaderHandler) and enqueue through
            // the library's Uploader.
            api(libs.kmptoolkit.uploader)
            api(libs.room.runtime)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(projects.core.testUtils)
            implementation(libs.kmptoolkit.uploader.testing)
            implementation(libs.kmptoolkit.storage.testing)
        }
    }
}

android {
    namespace = "com.example.template.core.outbox"
}
