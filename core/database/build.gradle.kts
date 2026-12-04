plugins {
    id("convention.kmp.library")
}

// Room helpers shared by the app's database. The @Database class itself lives in :app, because it
// lists the entities of every feature, and a core module must not depend on features.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.room.runtime)
            api(libs.sqlite.bundled)
            api(libs.kotlinx.coroutines.core)
        }
    }
}

android {
    namespace = "com.example.template.core.database"
}
