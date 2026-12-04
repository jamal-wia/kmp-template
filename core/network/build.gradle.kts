plugins {
    id("convention.kmp.library")
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.logger)
            implementation(projects.core.platform)
            // TokenRefreshCoordinator ends a rejected session through SessionManager.
            implementation(projects.core.session)
            // api: ApiErrorKind (errorKind()) is part of this module's public surface.
            api(projects.core.util)

            // api: every feature's API class is written against HttpClient and ApiResult.
            api(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.client.logging)
            implementation(libs.ktor.client.auth)
            implementation(libs.ktor.serialization.kotlinx.json)
            // feature:mock-backend:begin
            // The mock backend engine. It ships in every build and is switched on at runtime only,
            // from the dev menu of a debug build (AppConfig.isMockEnabled).
            api(libs.ktor.client.mock)
            // feature:mock-backend:end
            api(libs.kotlinx.serialization.json)
            // api: KeyValueStorage is the parameter type of KeyValueTokenStorage.
            api(libs.kmptoolkit.storage)
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(projects.core.testUtils)
            implementation(libs.kmptoolkit.storage.testing)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}

android {
    namespace = "com.example.template.core.network"
}
