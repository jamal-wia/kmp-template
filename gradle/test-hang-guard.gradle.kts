import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

// A test that does not end must not be able to stop a build. Gradle's Test task has no per-test timeout, so a test
// that blocks (a latch nobody opens, a join on a coroutine that never completes, a Room call waiting for a looper that
// is busy) holds its worker for ever and the run with it. Applied to every project by the root build.gradle.kts.
//
// For every Test task (JVM and Android unit tests; Kotlin/Native tests are another kind of task and are not covered):
//  - a test that has run for more than `-PtestHangLimitSeconds` (default 300) is a HANG. The watchdog saves a thread
//    dump of the worker that runs it under <project>/build/test-hang/, prints which test it was and where the dump is,
//    and kills that worker. Gradle then fails the task ("Process 'Gradle Test Executor N' finished with non-zero exit
//    value"), so the build ends with a failure that names the test, in about the limit, whatever the test was blocked on.
//    That includes a thread that interrupts cannot reach, which is why this is a process kill and not a timeout rule.
//  - a test that finished but took more than `-PtestSlowLimitSeconds` (default 60) is reported as SLOW, not failed.
//
// Calibration (taken from a project with 26,000 test results): the 99th percentile test takes one
// second; the longest legitimate one took 48 s alone and 102 s inside a full parallel run on a loaded machine. 300 s
// leaves room for a slower machine than that and still turns a hang into a failure in five minutes; raise it for one
// run with the property if a slow test needs it.

val hangLimitSeconds: Long = (findProperty("testHangLimitSeconds") as String?)?.toLongOrNull() ?: 300L
val slowLimitSeconds: Long = (findProperty("testSlowLimitSeconds") as String?)?.toLongOrNull() ?: 60L
val checkEverySeconds: Long = (findProperty("testHangCheckSeconds") as String?)?.toLongOrNull() ?: 5L

val isWindows: Boolean = System.getProperty("os.name").startsWith("Windows")

/**
 * The command line of every process in [handles], by pid. `ProcessHandle.Info` has the command line on Linux and
 * macOS but NOT on Windows (`commandLine()` and `arguments()` are empty there: verified on Windows 11, JDK 21), and a
 * guard that cannot tell whose worker a process is would find no worker and kill nothing, silently, on exactly the
 * machine where a hung build is most expensive. So the ones the JVM cannot answer are asked from the system: one
 * PowerShell call for all of them, made only when a hang is being handled, not on every check.
 */
fun commandLinesOf(handles: List<ProcessHandle>): Map<Long, String> {
    val known: MutableMap<Long, String> = handles.mapNotNull { handle: ProcessHandle ->
        val info: ProcessHandle.Info = handle.info()
        info.commandLine().orElse(null)?.let { handle.pid() to it }
    }.toMap().toMutableMap()
    val missing: List<Long> = handles.map { it.pid() }.filter { it !in known }
    if (!isWindows || missing.isEmpty()) return known
    // Single quotes only: Java escapes a double quote for CreateProcess in a way PowerShell reads differently.
    val script: String = "\$ids = @(${missing.joinToString(",")}); " +
        "Get-CimInstance Win32_Process | Where-Object { \$ids -contains \$_.ProcessId } | " +
        "ForEach-Object { '{0}|{1}' -f \$_.ProcessId, \$_.CommandLine }"
    val process: Process = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
        .redirectErrorStream(true)
        .start()
    process.outputStream.close()
    val output: String = process.inputStream.bufferedReader().readText()
    if (!process.waitFor(30, TimeUnit.SECONDS)) process.destroyForcibly()
    output.lineSequence().forEach { line: String ->
        val pid: Long? = line.substringBefore('|').trim().toLongOrNull()
        if (pid != null && '|' in line) known[pid] = line.substringAfter('|')
    }
    return known
}

/**
 * The test worker JVMs of ONE task. Gradle starts every worker with `-Dorg.gradle.internal.worker.tmpdir=` set to the
 * task's own `<buildDir>/tmp/<task name>/work`, so the command line tells whose worker it is; matching on "Gradle Test
 * Executor" alone would also catch the workers of other projects that the same daemon runs in parallel.
 */
fun testWorkersOf(testTask: Test): List<ProcessHandle> {
    val marker: String = "org.gradle.internal.worker.tmpdir=" +
        testTask.project.layout.buildDirectory.get().asFile.resolve("tmp/${testTask.name}/work").path
    val descendants: List<ProcessHandle> = ProcessHandle.current().descendants().toList()
    val lines: Map<Long, String> = commandLinesOf(descendants)
    return descendants.filter { handle: ProcessHandle ->
        (lines[handle.pid()] ?: "").replace('\\', '/').contains(marker.replace('\\', '/'))
    }
}

/** jstack of the worker's own JDK when it has one, else of the JDK that runs Gradle; the output goes to [target]. */
fun dumpThreads(worker: ProcessHandle, target: File): String {
    target.parentFile.mkdirs()
    val exe: String = if (isWindows) "jstack.exe" else "jstack"
    val own: File? = worker.info().command().map { File(it).parentFile?.resolve(exe) }.orElse(null)
    val jstack: File? = listOfNotNull(own, File(System.getProperty("java.home"), "bin/$exe")).firstOrNull { it.canExecute() }
    if (jstack == null) {
        target.writeText("no jstack found for pid ${worker.pid()}\n")
        return target.readText()
    }
    val process: Process = ProcessBuilder(jstack.path, worker.pid().toString())
        .redirectErrorStream(true)
        .redirectOutput(target)
        .start()
    if (!process.waitFor(30, TimeUnit.SECONDS)) process.destroyForcibly()
    return target.readText()
}

tasks.withType<Test>().configureEach {
    val testTask: Test = this
    val running = ConcurrentHashMap<String, Long>()

    fun keyOf(descriptor: TestDescriptor): String = "${descriptor.className}.${descriptor.name}"

    addTestListener(object : TestListener {
        override fun beforeSuite(suite: TestDescriptor) = Unit
        override fun afterSuite(suite: TestDescriptor, result: TestResult) = Unit
        override fun beforeTest(testDescriptor: TestDescriptor) {
            running[keyOf(testDescriptor)] = System.nanoTime()
        }

        override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) {
            running.remove(keyOf(testDescriptor))
            val seconds: Long = TimeUnit.MILLISECONDS.toSeconds(result.endTime - result.startTime)
            if (seconds >= slowLimitSeconds) {
                logger.warn("SLOW TEST: ${keyOf(testDescriptor)} took ${seconds}s (report limit ${slowLimitSeconds}s)")
            }
        }
    })

    doFirst {
        val killed = AtomicBoolean(false)
        var unlocatedChecks = 0
        val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "test-hang-guard:${testTask.path}").apply { isDaemon = true }
        }
        executor.scheduleWithFixedDelay({
            try {
                if (testTask.state.executed) {
                    executor.shutdown()
                    return@scheduleWithFixedDelay
                }
                val now: Long = System.nanoTime()
                val limitNanos: Long = TimeUnit.SECONDS.toNanos(hangLimitSeconds)
                val hung: Map.Entry<String, Long> = running.entries
                    .filter { (_, startedAt) -> now - startedAt > limitNanos }
                    .minByOrNull { it.value }
                    ?: return@scheduleWithFixedDelay
                if (killed.get()) return@scheduleWithFixedDelay

                val seconds: Long = TimeUnit.NANOSECONDS.toSeconds(now - hung.value)
                val workers: List<ProcessHandle> = testWorkersOf(testTask)
                val dumpFile: File = testTask.project.layout.buildDirectory.get().asFile
                    .resolve("test-hang/${testTask.name}-${System.currentTimeMillis()}.txt")
                val dumps: Map<ProcessHandle, String> = workers.associateWith { worker ->
                    dumpThreads(worker, dumpFile.resolveSibling("${dumpFile.nameWithoutExtension}-pid${worker.pid()}.txt"))
                }
                // The test may have ended while the dumps were taken: then nobody is hung and nothing is killed.
                if (!running.containsKey(hung.key)) return@scheduleWithFixedDelay
                val className: String = hung.key.substringBeforeLast('.')
                // The worker whose threads mention the test class runs it. When none does, the test is blocked in a
                // frame that does not name it (a rule's teardown, say): the second time this is seen, every worker of
                // THIS task is ended. A build that failed loudly is better than one that waits for ever, and the
                // workers of other tasks are never touched.
                val culprits: List<ProcessHandle> = dumps.filterValues { className in it }.keys.toList()
                    .ifEmpty { if (++unlocatedChecks >= 2) workers else emptyList() }
                if (culprits.isEmpty()) return@scheduleWithFixedDelay
                killed.set(true)
                logger.error(
                    "HUNG TEST: ${hung.key} has been running for ${seconds}s (limit ${hangLimitSeconds}s, " +
                        "-PtestHangLimitSeconds). Thread dumps: ${dumpFile.parentFile}. " +
                        "Killing test worker pid ${culprits.joinToString { it.pid().toString() }}; the build fails.",
                )
                culprits.forEach { it.destroyForcibly() }
            } catch (failure: Throwable) {
                logger.error("test-hang-guard failed: $failure")
            }
        }, checkEverySeconds, checkEverySeconds, TimeUnit.SECONDS)
    }
}
