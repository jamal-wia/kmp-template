package com.example.template.buildchecks

import java.io.File
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Production code solves concurrency with the coroutine API, not with low-level synchronisation: no `@Volatile`,
 * `Atomic*`, `@Synchronized` / `synchronized`, `ReentrantLock` and the other `java.util.concurrent` locks, no
 * `SynchronizedObject` (see [SyncPrimitive]). When nothing in the coroutine API fits, the use stays, with a written
 * proof right above it, in the same form as the project's Koin rule (`KoinSingleRequiresReason`):
 *
 *     // sync: CALLBACK — `available` is written from the ConnectivityManager callback thread and read by ...
 *
 * See [SyncReason] for the fixed set of reasons and [syncUsesIn] for what the proof has to contain. The rule starts
 * from an empty baseline: there is no baseline file and no regenerate mode, so a new use cannot be waved through by
 * regenerating a list.
 *
 * Scope, stated once: every `.kt` file under `src/<set>/` of every module of the repository, where `<set>` is not a
 * test source set (`test`, `*Test`), that is `commonMain`, `androidMain`, `iosMain`, `debug` and so on. Not scanned:
 * test source sets, build output, hidden directories (`.claude`, `.git`), and the modules that are not production
 * code: `core/test-utils` (the test infrastructure), `build-checks` (this module), `detekt-rules` (runs inside the
 * build), `baselineprofile` and `tools`. Tests and test doubles follow [FlakyPatternGuardTest] instead; this guard is
 * about code that ships. Comments and string literals are blanked before matching ([stripCommentsAndStrings]).
 *
 * The Test task declares the scanned sources as inputs (build.gradle.kts).
 */
class LowLevelSyncGuardTest {

    private val root: File = File(requireNotNull(System.getProperty("template.repoRoot")) { "template.repoRoot is not set" })

    private fun productionSources(): List<Pair<String, File>> =
        kotlinSourcesUnderSrc(root).filter { (path, _) -> isProductionSourcePath(path) }

    @Test
    fun `every use of low level sync in a production source carries its proof`() {
        val problems: List<String> = productionSources().flatMap { (path, file) ->
            syncUsesIn(file.readText()).filter { it.problem != null }.map { use ->
                "$path:${use.line}  ${use.primitives.joinToString { it.id }}: ${use.problem}"
            }
        }

        assertTrue(
            problems.isEmpty(),
            "Low-level synchronisation is not how this project does concurrency. Use the coroutine API first: " +
                "confine the state to one dispatcher (limitedParallelism(1) or main), guard it with a Mutex, hold " +
                "it in a MutableStateFlow (update, compareAndSet), or use a Channel; making the function suspend " +
                "is fine.\n" +
                "Only when nothing else fits, put this as the FIRST line of the comment block directly above the " +
                "use (a blank line breaks the association), em dash with a space on each side:\n" +
                "    // sync: <REASON> — <proof>\n" +
                "REASON is one of:\n" +
                SyncReason.entries.joinToString("\n") { "  ${it.name}: ${it.proofNeeded}" } + "\n" +
                "The proof is at least $MIN_PROOF_LENGTH characters, names the shared member in backticks and says " +
                "why a Mutex, a confined dispatcher or a StateFlow does not fit; it does not postpone the fix.\n\n" +
                problems.joinToString("\n"),
        )
    }

    @Test
    fun `the scan reaches every production source set and skips the excluded modules`() {
        val paths: List<String> = productionSources().map { it.first }

        listOf(
            "app/src/commonMain/",
            "app/src/androidMain/",
            "app/src/iosMain/",
            "core/logger/src/commonMain/",
            "core/network/src/commonMain/",
            "core/coroutines/src/commonMain/",
            "feature/sample/src/commonMain/", // feature:sample-feature:line
        ).forEach { prefix: String ->
            assertTrue(paths.any { it.startsWith(prefix) }, "the guard scanned nothing under $prefix: has the module moved?")
        }
        listOf("core/test-utils/", "detekt-rules/", "build-checks/", "baselineprofile/", "tools/").forEach { prefix: String ->
            assertFalse(paths.any { it.startsWith(prefix) }, "$prefix is not production code and must not be scanned")
        }
        assertFalse(paths.any { "/src/commonTest/" in it || "/src/test/" in it }, "a test source set was scanned")
        assertTrue(paths.size > 100, "the guard scanned only ${paths.size} production files")
    }

    @Test
    fun `the scan finds the uses the project is known to have`() {
        // Positive control: if the scanner or the path rule silently stopped seeing code, "no problems" would pass.
        val withUses: Int = productionSources().count { (_, file) -> syncPrimitivesIn(file.readText()).isNotEmpty() }

        assertTrue(withUses > 0, "no production source uses any primitive: the scanner is blind")
    }
}
