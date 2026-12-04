package com.example.template.buildchecks

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The scanner behind [LowLevelSyncGuardTest], on in-memory fixtures: what it finds, what it must not, how it judges a proof. */
class LowLevelSyncScannerTest {

    private fun found(source: String): Set<SyncPrimitive> = syncPrimitivesIn(source)

    // ---- each banned token, in every form ----

    @Test
    fun `volatile is found as annotation and as fully qualified annotation and as import`() {
        assertEquals(setOf(SyncPrimitive.VOLATILE), found("@Volatile private var x = 0"))
        assertEquals(setOf(SyncPrimitive.VOLATILE), found("@kotlin.concurrent.Volatile var x = 0"))
        assertEquals(setOf(SyncPrimitive.VOLATILE), found("@kotlin.jvm.Volatile var x = 0"))
        assertEquals(setOf(SyncPrimitive.VOLATILE), found("import kotlin.concurrent.Volatile\nclass A"))
        assertEquals(setOf(SyncPrimitive.VOLATILE), found("import kotlin.jvm.Volatile"))
    }

    @Test
    fun `an identifier that merely contains volatile is not the annotation`() {
        assertEquals(emptySet(), found("val isVolatile = true\nval volatileCount = 1\nfun volatile() = Unit"))
    }

    @Test
    fun `atomic types are found by name and by import and fully qualified`() {
        listOf("AtomicInteger", "AtomicInt", "AtomicLong", "AtomicBoolean", "AtomicReference<String>", "AtomicIntArray").forEach { type ->
            assertEquals(setOf(SyncPrimitive.ATOMIC), found("val a = $type()"), type)
        }
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("import java.util.concurrent.atomic.AtomicInteger"))
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("import java.util.concurrent.atomic.*"))
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("import kotlin.concurrent.atomics.AtomicInt"))
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("val a = java.util.concurrent.atomic.AtomicLong(0)"))
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("import kotlinx.atomicfu.atomic\nval n = atomic(0)"))
    }

    @Test
    fun `words that start with atomic but are not atomics are not found`() {
        assertEquals(emptySet(), found("val x = Atomically()\nval y = Atomicity\nfun atomicMove() = Unit\nval f = AtomicFile(file)"))
    }

    @Test
    fun `synchronized is found as call and as annotation and as fully qualified`() {
        assertEquals(setOf(SyncPrimitive.SYNCHRONIZED), found("fun f() = synchronized(lock) { 1 }"))
        assertEquals(setOf(SyncPrimitive.SYNCHRONIZED), found("@Synchronized fun f() = Unit"))
        assertEquals(setOf(SyncPrimitive.SYNCHRONIZED), found("@kotlin.jvm.Synchronized fun f() = Unit"))
        assertEquals(setOf(SyncPrimitive.SYNCHRONIZED), found("import kotlin.synchronized"))
        assertEquals(setOf(SyncPrimitive.SYNCHRONIZED), found("val m = Collections.synchronizedMap(HashMap<String, Int>())"))
        assertEquals(setOf(SyncPrimitive.SYNCHRONIZED), found("val l = java.util.Collections.synchronizedList(mutableListOf<Int>())"))
    }

    @Test
    fun `an identifier that merely contains synchronized is not found`() {
        assertEquals(emptySet(), found("val isSynchronizedWithServer = true\nfun synchronizedAt() = Unit"))
    }

    @Test
    fun `locks and latches are found by name and by import`() {
        assertEquals(setOf(SyncPrimitive.LOCK), found("private val lock = ReentrantLock()"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("val l = java.util.concurrent.locks.ReentrantLock()"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("import java.util.concurrent.locks.ReentrantReadWriteLock"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("import java.util.concurrent.locks.*"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("val s = StampedLock()"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("import kotlin.concurrent.withLock"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("val latch = CountDownLatch(1)"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("val s = java.util.concurrent.Semaphore(1)"))
    }

    @Test
    fun `a coroutine mutex and a coroutine semaphore are not low level`() {
        assertEquals(
            emptySet(),
            found("import kotlinx.coroutines.sync.Mutex\nimport kotlinx.coroutines.sync.Semaphore\nimport kotlinx.coroutines.sync.withLock\nval m = Mutex()"),
        )
    }

    @Test
    fun `a synchronized object is found as its own family`() {
        assertEquals(setOf(SyncPrimitive.SYNCHRONIZED_OBJECT), found("private val lock = SynchronizedObject()"))
        assertEquals(
            setOf(SyncPrimitive.ATOMIC, SyncPrimitive.LOCK, SyncPrimitive.SYNCHRONIZED_OBJECT),
            found("import kotlinx.atomicfu.locks.SynchronizedObject"),
        )
    }

    @Test
    fun `several families in one file are all reported`() {
        val source = "@Volatile var a = 0\nval b = AtomicInteger()\nfun c() = synchronized(this) { }\nval d = ReentrantLock()"

        assertEquals(setOf(SyncPrimitive.VOLATILE, SyncPrimitive.ATOMIC, SyncPrimitive.SYNCHRONIZED, SyncPrimitive.LOCK), found(source))
    }

    @Test
    fun `a clean coroutine file has nothing`() {
        val source = """
            import kotlinx.coroutines.flow.MutableStateFlow
            import kotlinx.coroutines.flow.update
            import kotlinx.coroutines.sync.Mutex
            import kotlinx.coroutines.sync.withLock

            class Counter {
                private val mutex = Mutex()
                private val state = MutableStateFlow(0)
                suspend fun bump() = mutex.withLock { state.update { it + 1 } }
            }
        """.trimIndent()

        assertEquals(emptySet(), found(source))
    }

    // ---- comments and strings ----

    @Test
    fun `a token in a line comment or a block comment or a KDoc is not a use`() {
        assertEquals(emptySet(), found("// @Volatile is banned\nval a = 1"))
        assertEquals(emptySet(), found("/* synchronized(lock) */ val a = 1"))
        assertEquals(emptySet(), found("/**\n * Do not use @Volatile, AtomicInteger or ReentrantLock here.\n */\nclass A"))
        assertEquals(emptySet(), found("/* outer /* inner */ AtomicBoolean still a comment */ val a = 1"))
    }

    @Test
    fun `a token in a string or a raw string is not a use`() {
        assertEquals(emptySet(), found("val s = \"@Volatile\""))
        assertEquals(emptySet(), found("val s = \"\"\"\nsynchronized(x) { }\nReentrantLock()\n\"\"\""))
        assertEquals(emptySet(), found("val s = \"say \\\"AtomicInteger\\\" please\""))
    }

    @Test
    fun `a use after a comment mark inside a string is still found`() {
        assertEquals(setOf(SyncPrimitive.VOLATILE), found("val url = \"http://x\"; @Volatile var a = 0"))
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("val g = \"/*\"\nval a = AtomicInt(0)\nval h = \"*/\""))
    }

    @Test
    fun `a use after a quote char literal or an escaped quote is still found`() {
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("val q = '\"'; val a = AtomicInt(0)"))
        assertEquals(setOf(SyncPrimitive.SYNCHRONIZED), found("val s = \"a\\\"b\"; synchronized(this) { }"))
    }

    @Test
    fun `an unterminated string ends at its line and hides nothing after it`() {
        assertEquals(setOf(SyncPrimitive.LOCK), found("val broken = \"abc\nval l = ReentrantLock()"))
    }

    @Test
    fun `stripping keeps the length and the line breaks`() {
        val source = "val a = \"x\" // c\n/* b\nc */ val d = 1\r\n"

        val stripped: String = stripCommentsAndStrings(source)

        assertEquals(source.length, stripped.length)
        assertEquals(source.count { it == '\n' }, stripped.count { it == '\n' })
        assertTrue("val d = 1" in stripped)
        assertFalse("x" in stripped)
    }

    @Test
    fun `apple locks are found by name and by import`() {
        assertEquals(setOf(SyncPrimitive.LOCK), found("private val lock = NSLock()"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("import platform.Foundation.NSLock"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("val l = platform.Foundation.NSRecursiveLock()"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("val c = NSCondition()"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("val c = NSConditionLock(condition = 0)"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("val s = dispatch_semaphore_create(0)"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("pthread_mutex_lock(m.ptr)"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("pthread_cond_wait(c.ptr, m.ptr)"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("os_unfair_lock_lock(p)"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("objc_sync_enter(obj)"))
    }

    @Test
    fun `a name that merely starts with an apple lock name is not found`() {
        assertEquals(emptySet(), found("class NSLockable\nval x = NSLockScreen()\nval y = NSConditional"))
    }

    @Test
    fun `native atomics and the java util concurrent wildcard are found`() {
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("val r = FreezableAtomicReference(x)"))
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("val p = AtomicNativePtr(null)"))
        assertEquals(setOf(SyncPrimitive.ATOMIC), found("import kotlin.concurrent.AtomicNativePtr"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("import java.util.concurrent.*\nval s = Semaphore(1)"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("LockSupport.park()"))
    }

    @Test
    fun `phaser and exchanger count only with their java util concurrent name`() {
        assertEquals(setOf(SyncPrimitive.LOCK), found("import java.util.concurrent.Phaser"))
        assertEquals(setOf(SyncPrimitive.LOCK), found("val e = java.util.concurrent.Exchanger<String>()"))
        assertEquals(emptySet(), found("class Phaser : AudioEffect\nval x = Exchanger(rate)\nclass CurrencyExchanger"))
    }

    @Test
    fun `thread safe collections are not banned`() {
        val source = "import java.util.concurrent.ConcurrentHashMap\nimport java.util.concurrent.CopyOnWriteArraySet\n" +
            "val a = ConcurrentHashMap<String, Int>()\nval b = CopyOnWriteArraySet<String>()\nval c = ConcurrentLinkedQueue<Int>()"

        assertEquals(emptySet(), found(source))
    }

    @Test
    fun `a template without quotes is blanked with its string and one with quotes shows inner literals`() {
        assertEquals(emptySet(), found("val s = \"value \${synchronized}\""))
        // The documented limit: inner quotes toggle the state, so the inner literal is read as code. Accepted, unrealistic.
        assertEquals(setOf(SyncPrimitive.SYNCHRONIZED), found("val s = \"\${\"synchronized\"}\""))
        // ... and it never leaks past the end of the outer literal.
        assertEquals(emptySet(), found("val s = \"\${if (a) \"x\" else \"y\"}\"\nval t = 1"))
    }


    // ---- which files are production ----

    @Test
    fun `production paths include every main style source set and exclude tests and excluded modules`() {
        listOf(
            "app/src/commonMain/kotlin/A.kt",
            "app/src/androidMain/kotlin/a/B.kt",
            "app/src/iosMain/kotlin/C.kt",
            "core/logger/src/jvmMain/kotlin/E.kt",
            "app/src/jvmMain/kotlin/G.kt",
        ).forEach { path -> assertTrue(isProductionSourcePath(path), path) }
        listOf(
            "app/src/test/kotlin/A.kt",
            "app/src/commonTest/kotlin/A.kt",
            "app/src/iosTest/kotlin/A.kt",
            "core/auth-token/src/androidUnitTest/kotlin/A.kt",
            "core/test-utils/src/commonMain/kotlin/A.kt",
            "core/test-utils/src/jvmSharedMain/kotlin/A.kt",
            "build-checks/src/test/kotlin/A.kt",
            "baselineprofile/src/main/kotlin/A.kt",
            "tools/screenshot/src/main/kotlin/A.kt",
            "NotUnderSrc/A.kt",
            "app/src/File.kt",
        ).forEach { path -> assertFalse(isProductionSourcePath(path), path) }
    }


    // ---- the proof above a use ----

    private val proof: String =
        "`available` is written on the ConnectivityManager callback thread and read from a coroutine on Default; " +
            "a Mutex would need a suspend callback."

    private fun problems(source: String): List<String?> = syncUsesIn(source.trimIndent()).map { it.problem }

    @Test
    fun `a use with a valid tag directly above is accepted`() {
        assertEquals(listOf(null), problems("// sync: CALLBACK — $proof\n@Volatile var available = 0"))
        assertEquals(listOf(null), problems("// sync: ONCE — $proof\nval flag = AtomicBoolean(false)"))
        assertEquals(listOf(null), problems("// sync: PRIMITIVE — $proof\nfun f() = synchronized(lock) { 1 }"))
        assertEquals(listOf(null), problems("// sync: NON_SUSPENDING — $proof\n@Volatile var a = 0"))
    }

    @Test
    fun `the proof may go on in more comment lines after the tag line`() {
        val source = "// sync: CALLBACK — `available` is written on the callback thread and\n" +
            "// read from a coroutine on Default; a Mutex would need a suspend callback.\n@Volatile var available = 0"

        assertEquals(listOf(null), problems(source))
    }

    @Test
    fun `a KDoc or block comment directly above counts when its first text line is the tag`() {
        assertEquals(listOf(null), problems("/**\n * sync: CALLBACK — $proof\n */\n@Volatile var a = 0"))
        assertEquals(listOf(null), problems("/* sync: CALLBACK — $proof */\n@Volatile var a = 0"))
    }

    @Test
    fun `a bare comment line at the top of the block is spacing`() {
        assertEquals(listOf(null), problems("//\n// sync: CALLBACK — $proof\n@Volatile var a = 0"))
    }

    @Test
    fun `a use without any comment is rejected`() {
        assertEquals(listOf(NO_TAG_MESSAGE), problems("@Volatile var a = 0"))
        assertEquals(listOf(NO_TAG_MESSAGE), problems("val a = 1\n@Volatile var b = 0"))
    }

    @Test
    fun `a description that is not a tag is rejected`() {
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// Written from the callback thread.\n@Volatile var a = 0"))
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// low-level sync: $proof\n@Volatile var a = 0"))
    }

    @Test
    fun `the tag has to be the first line of the block`() {
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// see below\n// sync: CALLBACK — $proof\n@Volatile var a = 0"))
    }

    @Test
    fun `a reason outside the fixed set is rejected`() {
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// sync: OTHER — $proof\n@Volatile var a = 0"))
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// sync: callback — $proof\n@Volatile var a = 0"))
    }

    @Test
    fun `only the em dash with spaces separates the reason from the proof`() {
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// sync: CALLBACK - $proof\n@Volatile var a = 0"))
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// sync: CALLBACK – $proof\n@Volatile var a = 0"))
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// sync: CALLBACK— $proof\n@Volatile var a = 0"))
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// sync: CALLBACK: $proof\n@Volatile var a = 0"))
    }

    @Test
    fun `a blank line breaks the association`() {
        assertEquals(listOf(NO_TAG_MESSAGE), problems("// sync: CALLBACK — $proof\n\n@Volatile var a = 0"))
    }

    @Test
    fun `a trailing comment of the previous statement is not the block`() {
        assertEquals(listOf(NO_TAG_MESSAGE), problems("val x = 1 // sync: CALLBACK — $proof\n@Volatile var a = 0"))
    }

    @Test
    fun `a tag on the same line or below the use does not count`() {
        assertEquals(listOf(NO_TAG_MESSAGE), problems("@Volatile var a = 0 // sync: CALLBACK — $proof"))
        assertEquals(listOf(NO_TAG_MESSAGE), problems("@Volatile var a = 0\n// sync: CALLBACK — $proof"))
    }

    @Test
    fun `a tag does not cover the next declaration after the one it sits on`() {
        val source = "// sync: CALLBACK — $proof\n@Volatile var a = 0\n@Volatile var b = 0"

        assertEquals(listOf(null, NO_TAG_MESSAGE), problems(source))
    }

    @Test
    fun `a proof that names no member in backticks is rejected`() {
        val message: String? = problems(
            "// sync: CALLBACK — the flag is written on the callback thread and read from a coroutine on Default\n" +
                "@Volatile var a = 0",
        ).single()

        assertTrue(message!!.contains("names no member"), message)
    }

    @Test
    fun `a proof that is too short is rejected`() {
        val message: String? = problems("// sync: CALLBACK — `a` from a callback\n@Volatile var a = 0").single()

        assertTrue(message!!.contains("shorter than"), message)
    }

    @Test
    fun `a proof that postpones the fix is rejected`() {
        listOf(
            "TODO: `available` should move to a StateFlow, it is written on the callback thread and read elsewhere",
            "for now `available` is written on the callback thread and read from a coroutine on Default",
            "temporary: `available` is written on the callback thread and read from a coroutine on Default",
            "a workaround, `available` is written on the callback thread and read from a coroutine on Default",
            "FIXME `available` is written on the callback thread and read from a coroutine on Default",
        ).forEach { text ->
            val message: String? = problems("// sync: CALLBACK — $text\n@Volatile var available = 0").single()

            assertTrue(message!!.contains("postpones"), "$text -> $message")
        }
    }

    @Test
    fun `a proof that explains a race is not taken for a postponed fix`() {
        assertNull(problems("// sync: CALLBACK — $proof\n@Volatile var available = 0").single())
        assertNull(
            problems(
                "// sync: ONCE — `started` is claimed by whichever of the application and the process-start " +
                    "callback runs first, and the loser must see it later without suspending.\nval started = AtomicBoolean(false)",
            ).single(),
        )
    }

    @Test
    fun `an import is not a use and the declaration below it is`() {
        val source = "import kotlin.concurrent.Volatile\n\nclass A {\n    @Volatile var a = 0\n}"

        val uses: List<SyncUse> = syncUsesIn(source)

        assertEquals(listOf(4), uses.map { it.line })
    }

    @Test
    fun `a primitive named only in a comment or a string needs no tag`() {
        assertEquals(emptyList(), syncUsesIn("// @Volatile is banned\nval s = \"synchronized(x)\""))
    }

    @Test
    fun `every use in a file is reported with its own line`() {
        val source = "// sync: CALLBACK — $proof\n@Volatile var a = 0\n\nfun f() = synchronized(lock) { 1 }"

        val uses: List<SyncUse> = syncUsesIn(source)

        assertEquals(listOf(2, 4), uses.map { it.line })
        assertEquals(listOf(null, NO_TAG_MESSAGE), uses.map { it.problem })
    }

    @Test
    fun `windows line endings do not hide the tag`() {
        assertEquals(listOf(null), problems("// sync: CALLBACK — $proof\r\n@Volatile var a = 0"))
    }

    @Test
    fun `every reason says what its proof needs`() {
        assertEquals(SyncReason.entries.map { it.name }.toSet(), SyncReason.IDS.split("|").toSet())
        SyncReason.entries.forEach { assertTrue(it.proofNeeded.isNotBlank(), it.name) }
    }
}
