import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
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
//  - a worker that has run out of memory is ended at once and by that name. A full heap does not fail a test: the
//    worker spends its time collecting garbage, every test in it gets slower and slower, and the one that happens to
//    be running crosses the hang limit minutes later, although it left nothing behind itself (measured in a project
//    with 24,000 tests: a worker that held 497 of 512 MB after 1,745 classes spent 98% of five minutes in
//    collections, and a test that takes 8 s alone was called hung). So every worker logs its collections to <project>/build/test-memory/<task>/, and a
//    worker that over the last `-PtestMemoryWindowSeconds` (default 30) spent at least half of the time collecting
//    and got back less than 5% of its heap per collection is OUT OF MEMORY (how full the heap looks is no measure: a
//    64 MB heap refuses allocations at 45 MB): its class histogram is saved there, the classes after
//    which the memory stayed in use are named, and the worker is killed. At the end of every run summary.txt in that
//    folder says how full each worker got, and a worker that ended above 75% of its heap is reported as a warning
//    with the same list, before it becomes a failure on a machine with fewer workers.
//
// Calibration (taken from a project with 26,000 test results): the 99th percentile test takes one
// second; the longest legitimate one took 48 s alone and 102 s inside a full parallel run on a loaded machine. 300 s
// leaves room for a slower machine than that and still turns a hang into a failure in five minutes; raise it for one
// run with the property if a slow test needs it.

val hangLimitSeconds: Long = (findProperty("testHangLimitSeconds") as String?)?.toLongOrNull() ?: 300L
val slowLimitSeconds: Long = (findProperty("testSlowLimitSeconds") as String?)?.toLongOrNull() ?: 60L
val checkEverySeconds: Long = (findProperty("testHangCheckSeconds") as String?)?.toLongOrNull() ?: 5L
val memoryWindowSeconds: Long = (findProperty("testMemoryWindowSeconds") as String?)?.toLongOrNull() ?: 30L
val memoryWarnPercent: Int = (findProperty("testMemoryWarnPercent") as String?)?.toIntOrNull() ?: 75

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

/**
 * Runs [tool] (`jstack`, `jcmd`) of the worker's own JDK when it has one, else of the JDK that runs Gradle, on the
 * worker; the output goes to [target] and is returned.
 */
fun runJdkTool(worker: ProcessHandle, target: File, tool: String, vararg arguments: String): String {
    target.parentFile.mkdirs()
    val exe: String = if (isWindows) "$tool.exe" else tool
    val own: File? = worker.info().command().map { File(it).parentFile?.resolve(exe) }.orElse(null)
    val found: File? = listOfNotNull(own, File(System.getProperty("java.home"), "bin/$exe")).firstOrNull { it.canExecute() }
    if (found == null) {
        target.writeText("no $tool found for pid ${worker.pid()}\n")
        return target.readText()
    }
    val process: Process = ProcessBuilder(listOf(found.path, worker.pid().toString()) + arguments)
        .redirectErrorStream(true)
        .redirectOutput(target)
        .start()
    if (!process.waitFor(30, TimeUnit.SECONDS)) process.destroyForcibly()
    return target.readText()
}

fun dumpThreads(worker: ProcessHandle, target: File): String = runJdkTool(worker, target, "jstack")

/** One collection of a worker, as its log has it: when, how much stayed in use, the heap then, how long it took. */
class GcPause(val atMs: Long, val beforeMb: Int, val afterMb: Int, val heapMb: Int, val pauseMs: Double)

val gcPauseLine = Regex("""^\[(\d+)ms] GC\(\d+\) Pause .*? (\d+)M->(\d+)M\((\d+)M\) ([\d.,]+)ms$""")

fun gcPauseOf(line: String): GcPause? = gcPauseLine.matchEntire(line.trim())?.let { match: MatchResult ->
    val (at: String, before: String, after: String, heap: String, pause: String) = match.destructured
    GcPause(at.toLong(), before.toInt(), after.toInt(), heap.toInt(), pause.replace(',', '.').toDouble())
}

/** A test class a worker ran. [endedAt] is `0` while it runs. */
class ClassRun(val executor: String, val className: String, val startedAt: Long, @Volatile var endedAt: Long = 0L)

/**
 * The classes after which memory stayed in use, most first: "megabytes, class". A collection after which the heap
 * never again got as low is a step up; the step is shared by the classes that ran between it and the next collection.
 * A step is only as sharp as the collections are frequent, so a class named here ran when the memory was taken, it
 * is not proven to have taken it.
 */
fun memoryGrowthByClass(pauses: List<GcPause>, classes: List<ClassRun>): List<Pair<Double, String>> {
    val floors = IntArray(pauses.size)
    var floor: Int = Int.MAX_VALUE
    for (index in pauses.indices.reversed()) {
        floor = minOf(floor, pauses[index].afterMb)
        floors[index] = floor
    }
    val growth = HashMap<String, Double>()
    for (index in 0 until pauses.size - 1) {
        val step: Int = floors[index + 1] - floors[index]
        if (step <= 0) continue
        val from: Long = pauses[index].atMs
        val to: Long = pauses[index + 1].atMs
        val during: List<ClassRun> = classes
            .filter { it.startedAt <= to && (it.endedAt == 0L || it.endedAt >= from) }
            .ifEmpty { listOfNotNull(classes.filter { it.startedAt <= to }.maxByOrNull { it.startedAt }) }
        during.forEach { growth.merge(it.className, step.toDouble() / during.size, Double::plus) }
    }
    return growth.entries.sortedByDescending { it.value }.map { it.value to it.key }
}

/** What stays in use between collections: the highest level that 20 collections in a row did not get under. */
fun retainedMb(pauses: List<GcPause>): Int {
    if (pauses.isEmpty()) return 0
    val window: Int = minOf(20, pauses.size)
    return (0..pauses.size - window).maxOf { start: Int -> (start until start + window).minOf { pauses[it].afterMb } }
}

fun megabytesOf(heapSize: String?): Int? {
    val match: MatchResult = Regex("""(\d+)([kKmMgG]?)""").matchEntire(heapSize?.trim() ?: return null) ?: return null
    val number: Long = match.groupValues[1].toLong()
    return when (match.groupValues[2].lowercase()) {
        "g" -> number * 1024
        "m" -> number
        "k" -> number / 1024
        else -> number / (1024 * 1024)
    }.toInt()
}

tasks.withType<Test>().configureEach {
    val testTask: Test = this
    val running = ConcurrentHashMap<String, Long>()

    fun keyOf(descriptor: TestDescriptor): String = "${descriptor.className}.${descriptor.name}"

    // Every worker writes its garbage collections to <buildDir>/test-memory/<task>/gc-<pid>.log: how much of the heap
    // was still in use after each one, and how long it took. A relative path (the worker's directory is the
    // project's): an absolute one holds a colon on Windows, which the option reads as its own separator.
    val memoryDir: File = layout.buildDirectory.get().asFile.resolve("test-memory/$name")
    val memoryLog: String = memoryDir.resolve("gc-%p.log").relativeTo(workingDir).invariantSeparatorsPath
    jvmArgs("-Xlog:gc:file=$memoryLog:tm:filecount=0")
    doFirst {
        memoryDir.deleteRecursively()
        memoryDir.mkdirs()
    }

    val classRuns = CopyOnWriteArrayList<ClassRun>()
    val openClasses = ConcurrentHashMap<String, ClassRun>()
    val pausesByPid = ConcurrentHashMap<Long, MutableList<GcPause>>()
    val executorByPid = ConcurrentHashMap<Long, String>()
    val logOffsets = HashMap<Long, Long>()
    val outOfMemory: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    val logName = Regex("""gc-(\d+)\.log""")

    /** Reads what the workers have logged since the last call. Complete lines only: a half-written one waits. */
    fun readMemoryLogs() = synchronized(logOffsets) {
        memoryDir.listFiles().orEmpty().forEach { file: File ->
            val pid: Long = logName.matchEntire(file.name)?.groupValues?.get(1)?.toLong() ?: return@forEach
            val from: Long = logOffsets[pid] ?: 0L
            if (file.length() <= from) return@forEach
            val bytes: ByteArray = RandomAccessFile(file, "r").use { log: RandomAccessFile ->
                log.seek(from)
                ByteArray((log.length() - from).toInt()).also { log.readFully(it) }
            }
            val complete: Int = bytes.lastIndexOf('\n'.code.toByte()) + 1
            logOffsets[pid] = from + complete
            val pauses: MutableList<GcPause> = pausesByPid.getOrPut(pid) { CopyOnWriteArrayList() }
            pauses += String(bytes, 0, complete, Charsets.UTF_8).lineSequence().mapNotNull { gcPauseOf(it) }.toList()
        }
    }

    /** Which executor each logging worker is, asked while the worker lives: its command line ends with the name. */
    fun nameWorkers() {
        val unnamed: List<ProcessHandle> = pausesByPid.keys.filter { !executorByPid.containsKey(it) }
            .mapNotNull { pid: Long -> ProcessHandle.of(pid).orElse(null)?.takeIf { it.isAlive } }
        if (unnamed.isEmpty()) return
        val names = Regex("""Gradle Test Executor \d+""")
        commandLinesOf(unnamed).forEach { (pid: Long, line: String) ->
            names.findAll(line).lastOrNull()?.let { executorByPid[pid] = it.value }
        }
    }

    fun classesOf(pid: Long): List<ClassRun> =
        executorByPid[pid]?.let { executor: String -> classRuns.filter { it.executor == executor } } ?: classRuns

    fun growthLines(pid: Long, count: Int): String =
        memoryGrowthByClass(pausesByPid[pid].orEmpty(), classesOf(pid)).take(count)
            .joinToString("") { (megabytes: Double, name: String) -> "\n    %.0f MB  %s".format(Locale.ROOT, megabytes, name) }


    /** summary.txt: how full every worker got; a warning for one that ended close to its limit. */
    fun summariseMemory() {
        readMemoryLogs()
        // Read here, not when the task is configured: the project's own script sets it after this one is applied.
        val heapLimitMb: Int? = megabytesOf(testTask.maxHeapSize)
        val lines: List<String> = pausesByPid.entries.sortedBy { it.key }.map { (pid: Long, pauses: List<GcPause>) ->
            val retained: Int = retainedMb(pauses)
            val heap: Int = heapLimitMb ?: pauses.maxOfOrNull { it.heapMb } ?: 0
            // A worker that was ended as out of memory has been reported already, and louder.
            if (heapLimitMb != null && pid !in outOfMemory && retained * 100 >= heapLimitMb * memoryWarnPercent) {
                logger.warn(
                    "TEST MEMORY: worker pid $pid (${executorByPid[pid] ?: "unknown executor"}) of ${testTask.path} " +
                        "ended with $retained of $heapLimitMb MB still in use after a collection " +
                        "(warning at $memoryWarnPercent%). Memory stayed in use after:${growthLines(pid, 5)}\n" +
                        "  All workers: ${memoryDir.resolve("summary.txt")}",
                )
            }
            // A worker that lived for less than one check was never asked its name: its classes are not known.
            val ran: String = executorByPid[pid]?.let { "${classesOf(pid).size}" } ?: "?"
            "pid $pid  ${executorByPid[pid] ?: "?"}  classes $ran  in use after a collection " +
                "$retained of $heap MB  collecting ${"%.1f".format(Locale.ROOT, pauses.sumOf { it.pauseMs } / 1000)} s" +
                growthLines(pid, 10)
        }
        memoryDir.mkdirs()
        memoryDir.resolve("summary.txt").writeText(lines.joinToString("\n\n", postfix = "\n"))
    }

    addTestListener(object : TestListener {
        override fun beforeSuite(suite: TestDescriptor) {
            val className: String = suite.className ?: return
            val run = ClassRun(suite.parent?.name.orEmpty(), className, System.currentTimeMillis())
            openClasses["${run.executor}/$className"] = run
            classRuns += run
        }

        override fun afterSuite(suite: TestDescriptor, result: TestResult) {
            val className: String? = suite.className
            if (className != null) {
                openClasses.remove("${suite.parent?.name.orEmpty()}/$className")?.endedAt = System.currentTimeMillis()
            } else if (suite.parent == null) {
                try {
                    summariseMemory()
                } catch (failure: Throwable) {
                    logger.error("test-hang-guard failed to summarise memory: $failure")
                }
            }
        }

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
                if (!killed.get()) {
                    readMemoryLogs()
                    nameWorkers()
                    val wallNow: Long = System.currentTimeMillis()
                    val windowMs: Long = TimeUnit.SECONDS.toMillis(memoryWindowSeconds)
                    pausesByPid.forEach { (pid: Long, pauses: List<GcPause>) ->
                        val worker: ProcessHandle = ProcessHandle.of(pid).orElse(null)?.takeIf { it.isAlive }
                            ?: return@forEach
                        val recent: List<GcPause> = pauses.filter { it.atMs >= wallNow - windowMs }
                        if (killed.get() || recent.isEmpty() || pauses.first().atMs > wallNow - windowMs) return@forEach
                        val collecting: Double = recent.sumOf { it.pauseMs } / windowMs
                        // Much time collecting is not enough: a test that makes a lot of garbage collects often and
                        // gets most of the heap back each time. Out of memory is collecting that frees next to nothing.
                        val freedPercent: Double =
                            recent.sumOf { maxOf(0, it.beforeMb - it.afterMb) * 100.0 / it.heapMb } / recent.size
                        if (collecting < 0.5 || freedPercent >= 5.0) return@forEach
                        val histogram: File = memoryDir.resolve("histogram-pid$pid.txt")
                        runJdkTool(worker, histogram, "jcmd", "GC.class_histogram")
                        killed.set(true)
                        outOfMemory += pid
                        logger.error(
                            "TEST WORKER OUT OF MEMORY: pid $pid (${executorByPid[pid] ?: "unknown executor"}) of " +
                                "${testTask.path} spent ${(collecting * 100).toInt()}% of the last " +
                                "${memoryWindowSeconds}s collecting garbage, got back ${"%.1f".format(Locale.ROOT, freedPercent)}% of " +
                                "its heap per collection and holds ${recent.minOf { it.afterMb }} of " +
                                "${recent.last().heapMb} MB, after " +
                                "${classesOf(pid).size} classes. The tests running now are slowed by it, they did " +
                                "not fill it: ${running.keys.sorted().joinToString()}. Memory stayed in use after:" +
                                "${growthLines(pid, 10)}\n  What fills it: $histogram. Give a worker fewer classes " +
                                "(forkEvery) or free what the classes above leave behind. Killing the worker; the " +
                                "build fails.",
                        )
                        worker.destroyForcibly()
                    }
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
