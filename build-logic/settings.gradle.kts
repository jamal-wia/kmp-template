// A composite build included via `pluginManagement { includeBuild("build-logic") }` in the root
// settings, rather than `buildSrc`: a change to one convention plugin invalidates only the modules
// that apply it, while buildSrc is an implicit dependency of every project and invalidates them all.
dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
    // The one version catalog, shared with the main build: a convention must never pin a version of
    // its own, or the catalog stops being the single source of truth.
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"
