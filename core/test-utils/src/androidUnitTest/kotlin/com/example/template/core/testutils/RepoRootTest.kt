package com.example.template.core.testutils

import com.example.template.core.testutils.source.kotlinFilesUnder
import com.example.template.core.testutils.source.readRepoFile
import com.example.template.core.testutils.source.readSourceText
import com.example.template.core.testutils.source.repoRoot
import com.example.template.core.testutils.source.sliceBetween
import com.example.template.core.testutils.source.sliceFrom
import com.example.template.core.testutils.source.sourceNamed
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RepoRootTest {

    @Test
    fun `repoRoot finds the checkout the test is running out of`() {
        val root: File = repoRoot()

        assertTrue(File(root, "settings.gradle.kts").isFile)
    }

    @Test
    fun `repoRoot finds THIS checkout not an enclosing one`() {
        // A git worktree lives INSIDE the main checkout, so a walk that overshot would land on the
        // main repository's settings.gradle.kts and guard a different branch — silently, and passing.
        // Asserting the exact directory is what makes an overshoot fail: tests run with the module
        // directory as the working directory, so the root is always exactly two levels above it.
        val moduleDir: File = File("").absoluteFile

        assertEquals(
            moduleDir.parentFile.parentFile.canonicalPath,
            repoRoot().canonicalPath,
            "repoRoot() did not stop at the checkout that contains ${moduleDir.path}",
        )
        assertTrue(File(repoRoot(), "settings.gradle.kts").isFile)
    }

    @Test
    fun `repoRoot returns the same directory every time`() {
        assertEquals(repoRoot().canonicalPath, repoRoot().canonicalPath)
    }

    @Test
    fun `readRepoFile reads a file by its path relative to the root`() {
        val text: String = readRepoFile("core/test-utils/build.gradle.kts")

        assertContains(text, "com.example.template.core.testutils")
    }

    @Test
    fun `readSourceText turns CRLF line ends into LF and leaves no carriage return`() {
        val file: File = File.createTempFile("source-text", ".kt")
        try {
            file.writeBytes("a\r\n    }\r\nb\r\n".toByteArray(Charsets.UTF_8))

            val text: String = file.readSourceText()

            assertEquals("a\n    }\nb\n", text)
            assertTrue('\r' !in text)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `readSourceText leaves LF text and an empty file as they are`() {
        val file: File = File.createTempFile("source-text", ".kt")
        try {
            file.writeBytes("a\nb\n".toByteArray(Charsets.UTF_8))
            assertEquals("a\nb\n", file.readSourceText())

            file.writeBytes(ByteArray(0))
            assertEquals("", file.readSourceText())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `readRepoFile names the missing path rather than throwing a machine-specific IO error`() {
        val failure: IllegalStateException = assertFailsWith { readRepoFile("core/test-utils/Gone.kt") }

        assertContains(failure.message.orEmpty(), "core/test-utils/Gone.kt is gone")
    }

    @Test
    fun `kotlinFilesUnder walks a real source root`() {
        val files: List<File> = kotlinFilesUnder("core/test-utils/src/commonMain")

        assertTrue(files.isNotEmpty())
        assertTrue(files.all { it.extension == "kt" })
        assertTrue(files.any { it.name == "TestClocks.kt" })
    }

    @Test
    fun `kotlinFilesUnder refuses a root that has been renamed away`() {
        // The failure this exists to prevent: a guard sweeps a directory that no longer exists,
        // finds nothing to object to, and passes — so the day the code moved is the day the guard
        // stopped guarding, without saying so.
        val failure: IllegalArgumentException = assertFailsWith {
            kotlinFilesUnder("core/test-utils/src/renamedAway")
        }

        assertContains(failure.message.orEmpty(), "has it been renamed?")
    }

    @Test
    fun `kotlinFilesUnder refuses a root that holds no Kotlin at all`() {
        val failure: IllegalArgumentException = assertFailsWith { kotlinFilesUnder("gradle") }

        assertContains(failure.message.orEmpty(), "this guard would pass vacuously")
    }

    @Test
    fun `kotlinFilesUnder can skip directories by name`() {
        val all: List<File> = kotlinFilesUnder("core/test-utils/src")
        val withoutCommon: List<File> = kotlinFilesUnder("core/test-utils/src", skipDirs = setOf("commonMain"))

        assertTrue(withoutCommon.size < all.size)
        assertTrue(withoutCommon.none { it.path.contains("commonMain") })
    }

    @Test
    fun `sourceNamed finds the one file with that name`() {
        val file: File = sourceNamed("TestClocks.kt", "core/test-utils/src/commonMain")

        assertEquals("TestClocks.kt", file.name)
        assertTrue(file.isFile)
    }

    @Test
    fun `sourceNamed refuses a name that matches nothing`() {
        val failure: IllegalStateException = assertFailsWith {
            sourceNamed("NotHere.kt", "core/test-utils/src/commonMain")
        }

        assertContains(failure.message.orEmpty(), "no file named NotHere.kt")
    }

    @Test
    fun `sourceNamed refuses an ambiguous name rather than picking whichever came first`() {
        // Naming the same root twice is the cheapest genuine ambiguity: the file is found twice.
        // Picking the first would mean the guard checks whichever copy the filesystem listed first.
        val root = "core/test-utils/src/commonMain"

        val failure: IllegalStateException = assertFailsWith { sourceNamed("TestClocks.kt", root, root) }

        assertContains(failure.message.orEmpty(), "TestClocks.kt is ambiguous")
    }

    @Test
    fun `sliceBetween returns the text from the first marker up to the second`() {
        assertEquals("fun a() { 1 }\n", "x\nfun a() { 1 }\nfun b()".sliceBetween("fun a", "fun b"))
    }

    @Test
    fun `sliceBetween fails on a missing start marker instead of returning the whole text`() {
        val failure: IllegalStateException = assertFailsWith { "fun b()".sliceBetween("fun a", "fun b") }

        assertContains(failure.message.orEmpty(), "marker not found: fun a")
    }

    @Test
    fun `sliceBetween fails on a missing end marker instead of returning the rest`() {
        val failure: IllegalStateException = assertFailsWith { "fun a()".sliceBetween("fun a", "fun b") }

        assertContains(failure.message.orEmpty(), "marker not found after")
    }

    @Test
    fun `sliceBetween ignores an end marker that sits before the start marker`() {
        assertEquals("fun a() ", "fun b() fun a() fun b()".sliceBetween("fun a", "fun b"))
    }

    @Test
    fun `sliceFrom fails on a missing marker`() {
        assertFailsWith<IllegalStateException> { "text".sliceFrom("fun a") }
        assertEquals("fun a()", "x fun a()".sliceFrom("fun a"))
    }
}
