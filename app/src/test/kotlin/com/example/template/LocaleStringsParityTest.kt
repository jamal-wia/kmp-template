package com.example.template

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every translation carries exactly the strings of the default language, in every module with Compose
 * resources. A key missing from one language silently falls back to English on screen; a key that exists
 * only in a translation is dead. Adding a language means adding `values-<code>/strings.xml` everywhere.
 */
class LocaleStringsParityTest {

    private val nameAttribute: Regex = Regex("""<(?:string|plurals)\s+name="([^"]+)"""")

    private fun repoRoot(): File {
        var dir: File = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("no settings.gradle.kts above ${File("").absolutePath}")
        }
        return dir
    }

    private fun keysOf(file: File): Set<String> = nameAttribute.findAll(file.readText()).map { it.groupValues[1] }.toSet()

    @Test
    fun `every language has the same strings as the default one`() {
        val resourceDirs: List<File> = repoRoot().walkTopDown()
            .onEnter { dir: File -> dir.name != "build" && !dir.name.startsWith(".") }
            .filter { it.isDirectory && it.name == "composeResources" }
            .toList()
        assertTrue(resourceDirs.isNotEmpty(), "found no composeResources directory")

        resourceDirs.forEach { resources: File ->
            val default: File = File(resources, "values/strings.xml")
            if (!default.exists()) return@forEach
            val expected: Set<String> = keysOf(default)
            resources.listFiles { file: File -> file.isDirectory && file.name.startsWith("values-") }
                .orEmpty()
                .forEach { localized: File ->
                    val actual: Set<String> = keysOf(File(localized, "strings.xml"))
                    assertEquals(expected, actual, "${localized.relativeTo(repoRoot())} differs from values/")
                }
        }
    }
}
