package com.example.template.buildinfo

/** A row of `buildTypeTraits` in `app/build.gradle.kts`. */
internal data class GradleTraits(
    val isDev: Boolean,
    val wireName: String,
)

/**
 * The build-type table of `app/build.gradle.kts` (`buildTypeTraits`), read as text.
 *
 * Build types are classified in Gradle and nowhere else, and a unit-test task cannot observe a Gradle script's
 * values per variant, so the guards read the table's rows from the script. One row per line is part of the table's
 * contract (see its comment in the script).
 */
internal object GradleBuildTypeTable {

    const val SCRIPT: String = "app/build.gradle.kts"

    fun script(): String = readRepoFile(SCRIPT)

    /** Build type name to its row. */
    fun rows(): Map<String, GradleTraits> {
        val parsed: Map<String, GradleTraits> = ROW.findAll(script()).associate { match: MatchResult ->
            val (name, dev, wire) = match.destructured
            name to GradleTraits(isDev = dev.toBoolean(), wireName = wire)
        }
        check(parsed.isNotEmpty()) {
            "no buildTypeTraits rows found in $SCRIPT; did the table's one-row-per-line shape change?"
        }
        return parsed
    }

    /** The build types the `android { buildTypes { ... } }` block declares. */
    fun declaredBuildTypes(): List<String> =
        BUILD_TYPE.findAll(script().substringAfter("\n    buildTypes {").substringBefore("\n    }\n"))
            .map { it.groupValues[1] }
            .toList()

    private val ROW: Regex = Regex(""""(\w+)" to BuildTypeTraits\(isDev = (true|false), wireName = "([^"]+)"\)""")
    private val BUILD_TYPE: Regex = Regex("""(?:getByName|create)\("(\w+)"\)\s*\{""")
}
