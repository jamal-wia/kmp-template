package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Finding
import io.gitlab.arturbosch.detekt.test.TestConfig
import io.gitlab.arturbosch.detekt.test.lint
import kotlin.test.assertEquals
import org.junit.Test

class KoinFunctionArgumentToConstructorTest {

    private fun findings(
        body: String,
        config: Config = Config.empty,
        imports: String = KOIN_IMPORT,
    ): List<Finding> = KoinFunctionArgumentToConstructor(config).lint("$imports\n${body.trimIndent()}")

    private fun reportedLines(body: String, config: Config = Config.empty, imports: String = KOIN_IMPORT): List<Int> =
        findings(body, config, imports).map { it.entity.location.source.line }.sorted()

    @Test
    fun `issue id is the name detekt config and baseline entries key on`() {
        assertEquals("KoinFunctionArgumentToConstructor", KoinFunctionArgumentToConstructor().issue.id)
    }

    // ── Reported ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `reports a lambda handed to a constructor`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    factory { RestartButton(restart = { restarter.restart() }) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a method reference`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    single { Player(onEnd = controller::stop) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a trailing lambda and a positional lambda`() {
        assertEquals(
            listOf(3, 4),
            reportedLines(
                """
                val m = module {
                    factory { Mapper(clock) { it.toDomain() } }
                    factory { Other({ 1 }) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports every function argument of one constructor`() {
        assertEquals(
            listOf(3, 3),
            reportedLines(
                """
                val m = module {
                    factory { Handler(onOk = { a() }, onFail = ::fail) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a constructor nested in another call and one inside a lambda in the definition`() {
        assertEquals(
            listOf(3, 6, 7),
            reportedLines(
                """
                val m = module {
                    factory { Outer(inner = Inner(go = { 1 })) }
                    factory {
                        val x: Dep = get()
                        Wrapper(x) {
                            Inner2(go = { 2 })
                        }
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a SAM constructor written with a trailing lambda`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    factory { SileroLoadProbe { probe.load() } }
                }
                """,
            ),
        )
    }

    @Test
    fun `the finding says what was passed and how to fix it`() {
        val messages: List<String> = findings(
            """
            val m = module {
                factory { RestartButton(restart = { r() }, stop = controller::stop) }
            }
            """,
        ).map { it.message }

        assertEquals(
            listOf(
                "'RestartButton' is given a lambda. A class takes the objects it calls, not functions: give it a " +
                    "port (an interface) and an adapter. Only where a library requires a function, list " +
                    "'RestartButton' under 'allowedConstructors' in detekt.yml with the reason.",
                "'RestartButton' is given a method reference. A class takes the objects it calls, not functions: " +
                    "give it a port (an interface) and an adapter. Only where a library requires a function, " +
                    "list 'RestartButton' under 'allowedConstructors' in detekt.yml with the reason.",
            ),
            messages,
        )
    }

    // ── Not reported ────────────────────────────────────────────────────────────────────────────

    @Test
    fun `accepts a constructor given objects only`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    factory {
                        val restarter: Restarter = get()
                        RestartButton(restarter = restarter, retries = 3, name = "x")
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `leaves a factory function that takes a function alone`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    single { createAlarmScheduler(handlerProvider = handlers::all) }
                    factory { applicationScope { io } }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a constructor listed in allowedConstructors`() {
        val config: Config = TestConfig("allowedConstructors" to listOf("AlarmSoundResolver"))

        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    factory { AlarmSoundResolver(AlertChannels::iosSoundFileFor) }
                }
                """,
                config,
            ),
        )
        // The allowance is by name: another constructor with a function is still reported.
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    factory { Other(AlertChannels::iosSoundFileFor) }
                }
                """,
                config,
            ),
        )
    }

    @Test
    fun `ignores lambdas outside a single or factory body`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    scoped { Holder(go = { 1 }) }
                }
                val standalone = Holder(go = { 1 })
                """,
            ),
        )
    }

    @Test
    fun `ignores a bare factory in a file that imports nothing from Koin`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                fun build() = with(registry) {
                    factory { Holder(go = { 1 }) }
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
