package convention

import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType

/**
 * The single `gradle/libs.versions.toml`, reached from inside a convention plugin. A convention never
 * hard-codes a version — that would quietly fork the catalog.
 */
internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

/** Fails with the missing key named, rather than an anonymous `NoSuchElementException`. */
internal fun VersionCatalog.version(alias: String): String = findVersion(alias)
    .orElseThrow { IllegalStateException("Version '$alias' missing from gradle/libs.versions.toml") }
    .requiredVersion

/** [version] for a key that must be a number. */
internal fun VersionCatalog.intVersion(alias: String): Int {
    val raw: String = version(alias)
    return raw.toIntOrNull()
        ?: error("Version '$alias' is '$raw', which is not an Int — expected an SDK level")
}

/** Same intent as [intVersion]: name the missing alias instead of failing anonymously. */
internal fun VersionCatalog.library(alias: String): Provider<MinimalExternalModuleDependency> =
    findLibrary(alias)
        .orElseThrow { IllegalStateException("Library '$alias' missing from gradle/libs.versions.toml") }
