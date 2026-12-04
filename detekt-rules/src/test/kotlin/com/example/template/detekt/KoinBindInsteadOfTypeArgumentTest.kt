package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.Finding
import io.gitlab.arturbosch.detekt.test.lint
import kotlin.test.assertEquals
import org.junit.Test

class KoinBindInsteadOfTypeArgumentTest {

    private val rule: KoinBindInsteadOfTypeArgument = KoinBindInsteadOfTypeArgument()

    private fun findings(body: String, imports: String = KOIN_IMPORT): List<Finding> =
        rule.lint("$imports\n${body.trimIndent()}")

    /** Source lines of the reported definitions (1-based; the Koin import is line 1). */
    private fun reportedLines(body: String, imports: String = KOIN_IMPORT): List<Int> =
        findings(body, imports).map { it.entity.location.source.line }

    // ── The rule's identity ─────────────────────────────────────────────────────────────────────

    @Test
    fun `issue id is the name detekt config and baseline entries key on`() {
        assertEquals("KoinBindInsteadOfTypeArgument", rule.issue.id)
    }

    @Test
    fun `finding signature is the whole definition, not just the callee`() {
        val signature: String = findings(
            """
            val m = module {
                single<Api> { Impl(get()) }
            }
            """,
        ).single().entity.signature

        assertEquals("Test.kt${'$'}single<Api> { Impl(get()) }", signature)
    }

    // ── Reported ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `reports single and factory with a type argument, and spells out the replacement`() {
        val messages: List<String> = findings(
            """
            val m = module {
                single<UserRepository> { UserRepositoryImpl(get()) }
                factory<AudioRecorder> { createAudioRecorder(config) }
            }
            """,
        ).map { it.message }

        assertEquals(
            listOf(
                "'single<UserRepository>' names the type with a type argument. Drop it; if the " +
                    "lambda does not already return that type, write " +
                    "'single { … } bind UserRepository::class'.",
                "'factory<AudioRecorder>' names the type with a type argument. Drop it; if the " +
                    "lambda does not already return that type, write " +
                    "'factory { … } bind AudioRecorder::class'.",
            ),
            messages,
        )
    }

    @Test
    fun `suggests a class literal that compiles for generic and nullable type arguments`() {
        val messages: List<String> = findings(
            """
            val m = module {
                single<Map<String, List<Int>>> { emptyMap() }
                single<Api?> { null }
                single<List<*>> { emptyList<Int>() }
            }
            """,
        ).map { it.message.substringAfter("write ") }

        assertEquals(
            listOf(
                "'single { … } bind Map::class'.",
                "'single { … } bind Api::class'.",
                "'single { … } bind List::class'.",
            ),
            messages,
        )
    }

    @Test
    fun `reports inside a Koin scope block`() {
        assertEquals(
            listOf(4),
            reportedLines(
                """
                val m = module {
                    scope(named("session")) {
                        factory<Api> { Impl() }
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `recognises a star import from Koin and rejects a lookalike package`() {
        val body = """
            fun Module.a() {
                single<Api> { Impl() }
            }
        """
        assertEquals(listOf(3), reportedLines(body, imports = "import org.koin.dsl.*"))
        assertEquals(emptyList(), reportedLines(body, imports = "import org.koinx.Thing"))
        assertEquals(emptyList(), reportedLines(body, imports = ""))
    }

    @Test
    fun `reports the type argument whatever else the definition carries`() {
        assertEquals(
            listOf(3, 4, 5, 6, 7, 9),
            reportedLines(
                """
                val m = module {
                    single<Api>(named("x")) { Impl() }
                    factory<Api>(named("x")) { Impl() }
                    single<Api>(createdAtStart = true) { Impl() }
                    single<Api> { Impl() } bind Other::class
                    single<Map<String, List<Int>>> { emptyMap() }
                    // Documented, still the wrong form.
                    single<Api> { Impl() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports inside a Module extension and a nested block`() {
        assertEquals(
            listOf(3, 7),
            reportedLines(
                """
                fun Module.audio() {
                    factory<Recorder> { create() }
                }
                val m = module {
                    if (debug) {
                        single<Overlay> { create() }
                    }
                }
                """,
                imports = "import org.koin.core.module.Module",
            ),
        )
    }

    // ── Not reported ────────────────────────────────────────────────────────────────────────────

    @Test
    fun `accepts definitions without a type argument, bound or not`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    single { Impl() } bind Api::class
                    factory(named("x")) { Impl() } bind Api::class
                    single { Impl() }.bind(Api::class)
                    single { Mapper() }
                    factory { Mapper() }
                }
                """,
            ),
        )
    }

    @Test
    fun `ignores type arguments on lookups and on the definitions the rule does not cover`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    single { Impl(get<Dep>(), getOrNull<Other>()) }
                    scoped<Api> { Impl() }
                    viewModel<Screen> { Screen() }
                    single { Impl() } withOptions { bind<Api>() }
                }
                """,
            ),
        )
    }

    @Test
    fun `ignores a single with a receiver and a type argument`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                fun pick(items: Items, scope: Scope) {
                    items.single<Int> { it > 0 }
                    scope.factory<Api> { Impl() }
                }
                """,
            ),
        )
    }

    @Test
    fun `ignores a bare generic single in a file that imports nothing from Koin`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                fun pick(items: List<Int>): Int = with(items) {
                    single<Int> { it > 0 }
                }
                """,
                imports = "import kotlin.collections.List",
            ),
        )
    }

    private companion object {
        const val KOIN_IMPORT: String = "import org.koin.dsl.module"
    }
}
