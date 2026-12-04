plugins {
    `kotlin-dsl`
}

group = "convention"

dependencies {
    // compileOnly: the plugins are applied to the consuming project, which brings its own copy through
    // the root build's classpath. `implementation` would put two copies of AGP/KGP on one classpath.
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.composeCompiler.gradlePlugin)
    compileOnly(libs.powerAssert.gradlePlugin) // feature:power-assert:line
}

// Ids are `convention.<what the module is>`, so a module's plugins block says what the module is
// instead of restating target lists and SDK levels.
gradlePlugin {
    plugins {
        register("kmpLibrary") {
            id = "convention.kmp.library"
            implementationClass = "convention.KmpLibraryConventionPlugin"
        }
        register("compose") {
            id = "convention.compose"
            implementationClass = "convention.ComposeConventionPlugin"
        }
        register("feature") {
            id = "convention.feature"
            implementationClass = "convention.FeatureConventionPlugin"
        }
        register("room") {
            id = "convention.room"
            implementationClass = "convention.RoomConventionPlugin"
        }
        register("robolectric") {
            id = "convention.robolectric"
            implementationClass = "convention.RobolectricConventionPlugin"
        }
    }
}
