# build-logic

The project's convention plugins. Every module's `plugins { }` block names what the module **is**;
target lists, SDK levels, the Java level (`java` in the catalog) and the Compose compiler setup live here, once.

| Plugin id | What it applies | Use for |
|---|---|---|
| `convention.kmp.library` | KMP + `com.android.library`, Android + iOS targets, SDK levels and Java level from the catalog, Power-Assert in tests, a check that `src/test/` comes with `convention.robolectric` | every `core:*` module |
| `convention.compose` | the Compose Multiplatform + Compose compiler plugins, compiler reports, `compose-stability.conf` | any module with composables |
| `convention.feature` | `convention.kmp.library` + `convention.compose` + serialization + the dependencies every screen uses | every `feature:*` module |
| `convention.room` | Room's KSP compiler on every KSP configuration of the module (also those of targets and test compilations added later), and a build failure when one has none | the module with the `@Database` class, next to `alias(libs.plugins.ksp)` |
| `convention.robolectric` | `isIncludeAndroidResources = true` + Robolectric test dependencies | any module with `src/test/` |

## Rules

- No versions here. Everything comes from `gradle/libs.versions.toml` through `Catalog.kt`, which
  names the missing alias when one is absent.
- `namespace` stays in each module's build file.
- Plugins are `Plugin<Project>` classes, not precompiled `*.gradle.kts` scripts — see the KDoc of
  `KmpLibraryConventionPlugin` for the AGP 9 reason.
- `build-logic/gradle.properties` repeats the two AGP 9 compatibility flags of the root
  `gradle.properties`, because a composite build does not inherit them.
