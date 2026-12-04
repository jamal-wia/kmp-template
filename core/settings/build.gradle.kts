plugins {
    id("convention.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            // api: the language bridge returns the library's AppLanguage, which the app's root hands
            // to kmptoolkit-language-compose's AppLocale.
            api(libs.kmptoolkit.language)
            api(libs.kmptoolkit.storage)
        }
        commonTest.dependencies {
            implementation(libs.kmptoolkit.storage.testing)
        }
    }
}

android {
    namespace = "com.example.template.core.settings"
}
