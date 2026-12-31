plugins {
    // Declared once here so every subproject shares one classloader for them; the convention plugins
    // in build-logic compile against these and apply them by id.
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.androidTest) apply false // feature:baseline-profile:line
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinAndroid) apply false // feature:baseline-profile:line
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.kotlinPowerAssert) apply false // feature:power-assert:line
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.baselineprofile) apply false // feature:baseline-profile:line
    alias(libs.plugins.googleServices) apply false
    alias(libs.plugins.firebaseCrashlytics) apply false
    alias(libs.plugins.detekt)
}

dependencies {
    detektPlugins(libs.detekt.formatting)
    // feature:custom-detekt-rules:begin
    // The project's own rules (rule set id `project`) — see detekt-rules/README.md.
    detektPlugins(project(":detekt-rules"))
    // feature:custom-detekt-rules:end
}

/** Paths the full and the scoped detekt runs both skip: generated code and test sources. */
val detektExcludedGlobs: List<String> = listOf(
    "**/build/**",
    "**/generated/**",
    "**/.gradle/**",
    // Both spellings: `src/test` is the Android unit-test directory, every KMP test source set is
    // `src/<target>Test` (commonTest, androidUnitTest, iosTest...).
    "**/src/test/**",
    "**/src/*Test/**",
    "**/src/androidTest/**",
)

detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("$rootDir/detekt.yml"))
    baseline = file("$rootDir/detekt-baseline.xml")
    source.setFrom(
        fileTree(rootDir) {
            include("**/*.kt")
            exclude(detektExcludedGlobs)
            exclude("build-logic/**")
        },
    )
    basePath = rootDir.absolutePath
    parallel = true
}

// feature:native-test-names:begin
// Test names are checked here, not by the full detekt run, which skips test sources. Only the NativeIllegalTestName
// rule runs (detekt-tests.yml), over the sources a Kotlin/Native test compilation compiles.
val detektTestNames: TaskProvider<io.gitlab.arturbosch.detekt.Detekt> =
    tasks.register<io.gitlab.arturbosch.detekt.Detekt>("detektTestNames") {
        group = "verification"
        description = "Fails when a test function name contains a character Kotlin/Native rejects."
        // Without buildUponDefaultConfig only the rules listed in detekt-tests.yml are active.
        buildUponDefaultConfig = false
        config.setFrom(files("$rootDir/detekt-tests.yml"))
        // The source directories are set in gradle.projectsEvaluated below, from the Kotlin Gradle model.
        basePath = rootDir.absolutePath
        parallel = true
        reports {
            html.required.set(false)
            xml.required.set(false)
            txt.required.set(false)
            sarif.required.set(false)
            md.required.set(false)
        }
    }

// feature:native-test-names:end

// `lifecycle-base` gives the root project a `check` task; detekt's own plugin already hooks `detekt` into it.
apply(plugin = "lifecycle-base")

// feature:native-test-names:begin
// Every module's check and allTests run the test-name check, so a rejected character in a test name fails the same
// build that runs the tests. The iOS test compile that rejects such a name is not part of the Android gate (and does
// not run on Windows at all), so without this edge `:<module>:check` stays green with an illegal name.
allprojects {
    tasks.matching { it.name == "check" || it.name == "allTests" }.configureEach {
        dependsOn(detektTestNames)
    }
}

// The directories the test-name check reads are the source sets that a Kotlin/Native test compilation really
// compiles: for every native target, the test compilation's source sets and every set they depend on (commonTest,
// iosTest, nativeTest, ...). Read from the Kotlin Gradle model, so a module that gains an iOS target is covered
// without an edit here, and a module without one is not scanned.
gradle.projectsEvaluated {
    val nativeTestDirectories: List<java.io.File> = rootProject.allprojects.flatMap { project ->
        val kotlin = project.extensions
            .findByType(org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension::class.java)
        if (kotlin == null) {
            emptyList()
        } else {
            kotlin.targets
                .filterIsInstance<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>()
                .flatMap { target ->
                    val testCompilation = target.compilations.findByName("test")
                    val reached = mutableSetOf<org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet>()
                    val pending = ArrayDeque(testCompilation?.kotlinSourceSets?.toList().orEmpty())
                    while (pending.isNotEmpty()) {
                        val sourceSet = pending.removeFirst()
                        if (reached.add(sourceSet)) pending.addAll(sourceSet.dependsOn)
                    }
                    reached.flatMap { it.kotlin.srcDirs }
                }
        }
    }.filter { dir ->
        // invariantSeparatorsPath: on Windows File.path uses backslashes, so a "/build/" test would never match.
        dir.isDirectory && !dir.invariantSeparatorsPath.contains("/build/") &&
            !dir.invariantSeparatorsPath.contains("/generated/")
    }
        .distinct()

    val hasNativeTarget: Boolean = rootProject.allprojects.any { project ->
        project.extensions.findByType(org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension::class.java)
            ?.targets?.any { it is org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget } == true
    }

    // An empty list must not look like a clean run: Detekt skips a task without sources (NO-SOURCE) and it is green.
    // If the model walk above stops finding the "test" compilation (a rename, a Kotlin plugin change), the check would
    // pass while scanning nothing. A project with a native target proves there is something to scan. A separate task,
    // because the skip happens before any action of detektTestNames itself would run.
    val verifyTestNameSources = tasks.register("verifyTestNameSources") {
        group = "verification"
        description = "Fails when detektTestNames has no Kotlin/Native test sources to scan."
        val directories: List<java.io.File> = nativeTestDirectories
        doLast {
            val scanned: Int = directories.sumOf { directory -> directory.walkTopDown().count { it.extension == "kt" } }
            check(!hasNativeTarget || scanned > 0) {
                "detektTestNames has no Kotlin/Native test sources to scan, although a module has a native target: " +
                    "the walk over the Kotlin Gradle model in the root build.gradle.kts no longer finds them."
            }
        }
    }

    detektTestNames.configure {
        dependsOn(verifyTestNameSources)
        setSource(nativeTestDirectories)
    }
}
// feature:native-test-names:end

// feature:detekt-diff:begin
// detekt over an explicit file list — the per-change check before a commit:
//   ./gradlew detektDiff -PdetektFiles=path/to/A.kt,path/to/B.kt
//   ./gradlew detektDiff -PdetektFilesFile=changed.txt      (one path per line)
// Paths are relative to the repo root. Same config, baseline and plugins as :detekt, so findings match
// 1:1, just scoped to the files being committed. The file form is for a long changeset: cmd.exe (the
// Windows shell) refuses a command line of about 8000 characters, which a hundred paths exceed. A relative
// file name is read from the repo root. The file may be UTF-8, with or without a byte order mark, or UTF-16
// with one (what Windows shells write). Both properties may be given, and their lists are joined.
tasks.register<io.gitlab.arturbosch.detekt.Detekt>("detektDiff") {
    // Filtered in code: Gradle's exclude() patterns match an explicitly passed file by its NAME (every
    // file is its own source root), so path patterns like **/src/test/** would silently not apply.
    val exemptPathFragments: List<String> = listOf("/build/", "/generated/", "/.gradle/", "/src/test/", "/build-logic/")
    val exemptTestSourceSet = Regex("/src/[^/]+Test/")
    val listFileName: String? = project.findProperty("detektFilesFile") as String?
    val listFile: File? = listFileName?.let { rootDir.resolve(it) }
    require(listFile == null || listFile.isFile) {
        "detektDiff: -PdetektFilesFile=$listFileName is not a file (a relative name is read from ${rootDir.path})"
    }
    // A Windows shell can write a byte order mark (UTF-8, or UTF-16 from a `>` redirect). It is decoded and
    // removed here; left in place it becomes part of the first path, which then silently matches no file.
    fun readPathLines(file: File): List<String> {
        val bytes: ByteArray = file.readBytes()
        fun marked(vararg mark: Int): Boolean =
            bytes.size >= mark.size && mark.indices.all { (bytes[it].toInt() and 0xFF) == mark[it] }
        val text: String = when {
            marked(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            marked(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            marked(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            else -> String(bytes, Charsets.UTF_8)
        }
        return text.split('\n', '\r')
    }
    // A file line names one path. A line with commas is split at the commas only when the whole line names no existing
    // file, so a file name that contains a comma stays whole, and an older comma-separated line still works.
    val fromFile: List<String> = listFile?.let { readPathLines(it) }.orEmpty().flatMap { line: String ->
        val whole: String = line.trim()
        if (whole.isEmpty() || rootDir.resolve(whole).exists()) listOf(whole) else whole.split(',')
    }
    // A comma separates paths in -PdetektFiles.
    val named: List<File> = (
        (project.findProperty("detektFiles") as String?).orEmpty().split(',') + fromFile
    )
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { rootDir.resolve(it) }

    // A list built from `git status` includes deletions; a file no longer on disk has nothing to
    // analyse, so it is dropped (and said so) rather than failing the run. A list whose paths all fail
    // to exist still fails: a wholly wrong list must never read as "clean".
    val (existing: List<File>, missing: List<File>) = named.partition { it.exists() }
    // A list must name files: the exemptions below match file paths, and how Gradle expands a directory source was not
    // checked, so a directory line fails the run instead of being analysed.
    val directories: List<File> = existing.filter { it.isDirectory }
    require(directories.isEmpty()) {
        "detektDiff: a list names a directory, not a file (list its files instead): " +
            directories.joinToString { it.toRelativeString(rootDir) }
    }
    val present: List<File> = existing
    if (missing.isNotEmpty()) {
        logger.lifecycle(
            "detektDiff: skipping ${missing.size} path(s) not on disk:\n" +
                missing.joinToString("\n") { "  - ${it.toRelativeString(rootDir)}" },
        )
    }
    require(named.isEmpty() || present.isNotEmpty()) {
        "detektDiff: none of the ${named.size} requested path(s) exist — paths must be relative to ${rootDir.path}"
    }

    // Matched against the path RELATIVE to the repo root: a checkout that itself sits under a
    // directory a fragment names (a worktree under some `build/`) must not exempt its own files.
    val requested: List<File> = present
        // Forward slashes whatever the OS: the fragments above are written with them, and on Windows
        // toRelativeString yields backslashes, so no fragment matched and test sources were analysed.
        .map { file -> file to "/${file.toRelativeString(rootDir).replace('\\', '/')}" }
        .filter { (_, path: String) -> exemptPathFragments.none { path.contains(it) } }
        .filter { (_, path: String) -> !exemptTestSourceSet.containsMatchIn(path) }
        .map { (file: File, _) -> file }
    setSource(requested)
    include("**/*.kt")
    buildUponDefaultConfig = true
    config.setFrom(files("$rootDir/detekt.yml"))
    baseline.set(file("$rootDir/detekt-baseline.xml"))
    basePath = rootDir.absolutePath
}
// feature:detekt-diff:end

// feature:screenshots:begin
// `./gradlew screenshot -Psource=...`: renders Compose code into PNG files; see tools/screenshot/README.md.
apply(from = "tools/screenshot/screenshot.gradle.kts")
// feature:screenshots:end

// feature:hang-guard:begin
// A test that never ends must not hold a build for ever: every Test task gets a watchdog that kills a worker whose
// test has run past the limit and names the test; see gradle/test-hang-guard.gradle.kts.
allprojects {
    apply(from = rootProject.file("gradle/test-hang-guard.gradle.kts"))
}
// feature:hang-guard:end

// feature:windows-host:begin
// Kotlin's default module name is `<root project>:<project>[_<variant>]`, and the module name ends up in file names
// (the Compose compiler's reports, for one). Windows does not allow `:` in a file name, so the compile fails there
// with `Invalid file path`. The colon is replaced here for every module's JVM compile task (Android included), so the
// Compose reports stay on and are written under the same names on every OS. Kotlin/Native and common (metadata)
// compiles keep their module name: Windows does not build the iOS targets, and no Compose report from the common
// compile is known.
subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile>().configureEach {
        compilerOptions.moduleName.orNull?.let { compilerOptions.moduleName.set(it.replace(':', '_')) }
    }
}

// The Apple (iOS) tasks need a macOS host: the iOS test binaries, the iOS compilations and the cinterop. On any other
// host those tasks are disabled, so a task that depends on them (allTests through iosSimulatorArm64Test, for one) runs
// its Android and JVM part only, with no flag to remember. macOS is unchanged. Gradle has no public API to remove an
// existing task dependency, which is why the tasks are disabled instead of removed from the graph.
// The name match is on a CamelCase word part: `Ios` or `Apple` begins a part (after a lowercase letter or a digit, or
// at the start of the name, as in `iosSimulatorArm64Test`) and is not followed by a lowercase letter. So `forIosMain`
// and `generateIosIdentityXcconfig` match, while `Biosphere` or `Appleseed` do not.
// `generateIosIdentityXcconfig` and `generateIosToolchainXcconfig` have the name but not the need: they only write a
// text file, which any host can do, so they stay enabled (the unit tests depend on the second one).
if (!System.getProperty("os.name").startsWith("Mac")) {
    val appleTask = Regex("(?:ios(?![a-z]).*)|(?:.*[a-z0-9](?:Ios|Apple)(?![a-z]).*)")
    val hostIndependent: Set<String> = setOf("generateIosIdentityXcconfig", "generateIosToolchainXcconfig")
    allprojects {
        tasks.configureEach {
            if (appleTask.matches(name) && name !in hostIndependent) enabled = false
        }
    }
}
// feature:windows-host:end

// feature:build-checks:begin
// The repo-wide source guards (:build-checks: flaky test patterns, Dispatchers.setMain outside MainDispatcherGuard,
// low-level sync without a proof) run in the ordinary gate. `:app:testDebugUnitTest` / `:app:allTests` reach no other
// module, and `check` of one module does not either, so the app's test entry points and the root `check` depend on
// the guards explicitly: running the app's tests cannot skip them. Without this edge a guard is a test nobody runs.
project(":app").tasks.matching { it.name in setOf("allTests", "testDebugUnitTest", "check") }.configureEach {
    dependsOn(":build-checks:test")
}
tasks.matching { it.name == "check" }.configureEach {
    dependsOn(":build-checks:test")
}
// feature:build-checks:end

// feature:template-only:begin
// The feature catalog (scripts/features) says what a project created from this template may be made without. It must
// match the repository: every marker names a known feature, every listed path exists, and the README list is the one
// generated from it. Checked in the ordinary gate, so a feature added without its catalog entry does not get through.
val verifyTemplateFeatures = tasks.register<Exec>("verifyTemplateFeatures") {
    group = "verification"
    description = "Checks the template's feature catalog against the repository."
    commandLine("python3", "scripts/features/features.py", "check")
}
tasks.named("check") { dependsOn(verifyTemplateFeatures) }
// feature:template-only:end
