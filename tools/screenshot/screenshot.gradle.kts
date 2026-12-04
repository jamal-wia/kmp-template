// `./gradlew screenshot -Psource=<what>`: renders real Compose code of this project into PNG files, with no emulator.
// How to use it, the flags and the limits: tools/screenshot/README.md. Applied from the root build.gradle.kts.
//
// How it works. The renderer (this module's library) runs in the unit-test runtime of the module that holds the code,
// through Robolectric, because only there are that module's classes, resources and dependencies all present (the
// app is an application, which no other module can depend on). So, in a build that runs `screenshot`, and only in
// one, this script:
//  1. resolves `source` to modules and composables (a function name, a snippet file, or the @Preview functions found
//     in the sources), and the flags to a list of variants;
//  2. in each of those modules writes a small runner class (and the snippet) into build/generated/screenshot, adds that
//     folder and :tools:screenshot to the module's Android unit-test source set, and writes the spec the renderer reads;
//  3. runs only that runner class through the module's testDebugUnitTest;
//  4. prints where the pictures are and what failed.
// Every other build is untouched: no source folder, no dependency, no task setting is added unless `screenshot` was
// asked for, so the generated files of an earlier run are never compiled into a normal build or test run.

val screenshotTaskName = "screenshot"
val screenshotProps: Map<String, String> = gradle.startParameter.projectProperties
val screenshotRequested: Boolean = gradle.startParameter.taskNames.any { it.substringAfterLast(':') == screenshotTaskName }

/** A composable the renderer calls: saved as [name], the static method [method] of the JVM class [jvmClass]. */
data class ShotItem(val name: String, val jvmClass: String, val method: String)

/** What one module renders: its composables and, for a snippet, the generated source of the snippet. */
data class ShotModule(val path: String, val items: List<ShotItem>, val snippetSource: String?)

// ---- Reading the sources

/** The source folders whose code the Android unit tests of a module see: common, Android, and a plain `main`. */
fun mainSourceRoots(project: Project): List<File> =
    listOf("commonMain", "androidMain", "main").flatMap { set ->
        listOf("kotlin", "java").map { project.projectDir.resolve("src/$set/$it") }
    }.filter { it.isDirectory }

fun kotlinFiles(project: Project): Sequence<File> =
    mainSourceRoots(project).asSequence().flatMap { root -> root.walkTopDown().filter { it.extension == "kt" } }

val packageRegex = Regex("""(?m)^package\s+([\w.]+)""")
val jvmNameRegex = Regex("""@file:JvmName\("([^"]+)"\)""")

/** The JVM class that holds the top-level functions of a Kotlin file: `<package>.<File>Kt`, or its @file:JvmName. */
fun facadeClass(file: File, text: String): String {
    val pkg: String? = packageRegex.find(text)?.groupValues?.get(1)
    val simple: String = jvmNameRegex.find(text)?.groupValues?.get(1)
        // `Foo.android.kt` -> `Foo_androidKt`: a character that cannot be in a JVM name becomes `_`.
        ?: (file.nameWithoutExtension.replaceFirstChar { it.uppercaseChar() }.replace(Regex("""[^\w$]"""), "_") + "Kt")
    return if (pkg == null) simple else "$pkg.$simple"
}

// A top-level @Preview function: the annotation at the start of a line, then other annotations and modifiers, then
// `fun Name(<parameters>)`. A function taking a @PreviewParameter is skipped: the renderer has no provider to call.
val previewRegex = Regex(
    """(?m)^@Preview\b(?:\([^)]*\))?(?:\s*@[\w.]+(?:\([^)]*\))?)*\s*(?:(?:private|internal|public)\s+)?fun\s+(\w+)\s*\(([^)]*)\)""",
)
// A top-level @Composable function without parameters (used for a snippet file that declares functions but no preview).
val noArgComposableRegex = Regex(
    """(?m)^@Composable\b(?:\s*@[\w.]+(?:\([^)]*\))?)*\s*(?:(?:private|internal|public)\s+)?fun\s+(\w+)\s*\(\s*\)""",
)

fun previewFunctions(text: String): List<String> = previewRegex.findAll(text)
    .filter { "@PreviewParameter" !in it.groupValues[2] }
    .map { it.groupValues[1] }
    .distinct()
    .toList()

fun pictureName(raw: String): String = raw.replace(Regex("""[^\w.\-]"""), "_")

fun previewsOf(project: Project, filter: String?): List<ShotItem> = kotlinFiles(project).flatMap { file ->
    val text: String = file.readText()
    if ("@Preview" !in text) {
        emptySequence()
    } else {
        val owner: String = facadeClass(file, text)
        previewFunctions(text).asSequence().map { fn ->
            ShotItem(pictureName("${file.nameWithoutExtension}.$fn"), owner, fn)
        }
    }
}.filter { filter == null || it.name.contains(filter, ignoreCase = true) }
    .sortedBy { it.name }
    .toList()

/** The module and file of the top-level @Composable function [fqName] (`package.Function`), from the sources. */
fun findComposable(fqName: String): ShotModule {
    val pkg: String = fqName.substringBeforeLast('.', "")
    val fn: String = fqName.substringAfterLast('.')
    val declaration = Regex("""(?m)^(?:(?:private|internal|public)\s+)?fun\s+$fn\s*\(""")
    val found: List<Pair<Project, File>> = rootProject.subprojects.flatMap { project ->
        kotlinFiles(project).filter { file ->
            val text: String = file.readText()
            packageRegex.find(text)?.groupValues?.get(1).orEmpty() == pkg &&
                declaration.findAll(text).any { match -> "@Composable" in text.substring(maxOf(0, match.range.first - 400), match.range.first) }
        }.map { project to it }.toList()
    }
    val modules: List<Project> = found.map { it.first }.distinct()
    if (modules.isEmpty()) {
        throw GradleException(
            "screenshot: no top-level @Composable function `$fn` in package `$pkg` in the common or Android sources " +
                "of any module. Give the full name, package and function (com.example.template.x.MyComposable); a function " +
                "inside a class or object is rendered through a snippet file.",
        )
    }
    if (modules.size > 1) {
        throw GradleException("screenshot: `$fqName` is declared in several modules (${modules.joinToString { it.path }}); render it through a snippet with -Pmodule=")
    }
    val file: File = found.first().second
    return ShotModule(modules.single().path, listOf(ShotItem(pictureName(fn), facadeClass(file, file.readText()), fn)), null)
}

// ---- Snippets

/**
 * Packages every snippet can use without importing them: Compose layout, foundation, runtime, ui, graphics, units,
 * Material 3 and the project's theme. Star imports, so an explicit import in the snippet always wins over them.
 */
val snippetDefaultImports: List<String> = listOf(
    "androidx.compose.foundation.*",
    "androidx.compose.foundation.layout.*",
    "androidx.compose.foundation.shape.*",
    "androidx.compose.material3.*",
    "androidx.compose.runtime.*",
    "androidx.compose.ui.*",
    "androidx.compose.ui.graphics.*",
    "androidx.compose.ui.unit.*",
    "com.example.template.core.designsystem.theme.*",
)
val snippetPackage = "screenshot.generated"
val snippetBodyFunction = "ScreenshotSnippet"

/**
 * A snippet file becomes `Snippet.kt` of the rendered module's generated test sources. Its imports are kept and its
 * package is dropped. A file that declares top-level functions renders its @Preview functions, or, with none, its
 * @Composable functions without parameters. Any other file is a body: it becomes the inside of one @Composable.
 */
fun snippetModule(file: File, modulePath: String): ShotModule {
    val lines: List<String> = file.readLines()
    val imports: List<String> = lines.filter { it.trimStart().startsWith("import ") }.map { it.trim() }
    val rest: String = lines.filterNot { it.trimStart().startsWith("import ") || it.trimStart().startsWith("package ") }
        .joinToString("\n")
    val declaresFunctions: Boolean = Regex("""(?m)^(?:@\w+.*\n)*(?:(?:private|internal|public)\s+)?fun\s+\w+""").containsMatchIn(rest)
    val stem: String = pictureName(file.nameWithoutExtension)
    val owner = "$snippetPackage.SnippetKt"
    val header: String = "@file:Suppress(\"unused\")\n\npackage $snippetPackage\n\n" +
        (snippetDefaultImports.map { "import $it" } + imports).joinToString("\n") + "\n\n"
    return if (declaresFunctions) {
        val functions: List<String> = previewFunctions(rest).ifEmpty {
            noArgComposableRegex.findAll(rest).map { it.groupValues[1] }.distinct().toList()
        }
        if (functions.isEmpty()) {
            throw GradleException("screenshot: $file declares functions, but none is a @Preview or a @Composable without parameters to render.")
        }
        ShotModule(modulePath, functions.map { ShotItem(pictureName("$stem.$it"), owner, it) }, header + rest + "\n")
    } else {
        val source: String = header + "@Composable\nfun $snippetBodyFunction() {\n" + rest + "\n}\n"
        ShotModule(modulePath, listOf(ShotItem(stem, owner, snippetBodyFunction)), source)
    }
}

// ---- Variants

fun listProp(name: String, default: List<String>): List<String> =
    screenshotProps[name]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.ifEmpty { null } ?: default

val namedSizes: Map<String, Pair<Int, Int>> = mapOf(
    "phone" to (412 to 915),
    "narrow" to (320 to 640),
    "tablet" to (800 to 1280),
)
val namedDensities: Map<String, Int> = mapOf("mdpi" to 160, "hdpi" to 240, "xhdpi" to 320, "xxhdpi" to 480, "xxxhdpi" to 640)
val rtlLanguages: Set<String> = setOf("ar", "fa", "he", "iw", "ur", "ps", "sd", "ug", "yi", "dv", "ckb")

fun parseSize(value: String): Triple<String, Int, Int> {
    namedSizes[value]?.let { (w, h) -> return Triple(value, w, h) }
    val parts: List<Int>? = value.lowercase().split('x').map { it.toIntOrNull() ?: return@map null }.takeIf { null !in it }
        ?.filterNotNull()
    return when (parts?.size) {
        1 -> Triple("${parts[0]}x915", parts[0], 915)
        2 -> Triple("${parts[0]}x${parts[1]}", parts[0], parts[1])
        else -> throw GradleException("screenshot: size `$value` is not phone, narrow, tablet, <width> or <width>x<height> in dp")
    }
}

fun parseDensity(value: String): Int {
    namedDensities[value]?.let { return it }
    val number: Double = value.removeSuffix("dpi").toDoubleOrNull()
        ?: throw GradleException("screenshot: density `$value` is not a dpi (420), a factor (2.625) or a name (xxhdpi)")
    // A small number is a density factor (2.625), a large one is dots per inch (420).
    return if (number <= 10.0) Math.round(number * 160).toInt() else number.toInt()
}

/** The variants as the `variant` records of the spec (see ScreenshotSpec in this module). */
fun variantRecords(): List<String> {
    val themes: List<String> = listProp("theme", listOf("light", "dark"))
    themes.forEach { if (it != "light" && it != "dark") throw GradleException("screenshot: theme `$it` is not light or dark") }
    val locales: List<String> = listProp("locale", listOf("en", "ar"))
    val dirs: List<String> = listProp("dir", listOf("auto"))
    dirs.forEach { if (it !in setOf("auto", "ltr", "rtl")) throw GradleException("screenshot: dir `$it` is not ltr, rtl or auto") }
    val sizes: List<Triple<String, Int, Int>> = listProp("size", listOf("phone", "narrow")).map(::parseSize)
    val dpis: List<Int> = listProp("density", listOf("420")).map(::parseDensity)
    val fontScales: List<String> = listProp("fontScale", listOf("1")).map {
        (it.toFloatOrNull() ?: throw GradleException("screenshot: fontScale `$it` is not a number")).toString()
    }
    return themes.flatMap { theme ->
        locales.flatMap { locale ->
            dirs.map { dir ->
                if (dir == "auto") (if (locale.substringBefore('-').lowercase() in rtlLanguages) "rtl" else "ltr") else dir
            }.distinct().flatMap { dir ->
                sizes.flatMap { (sizeName, w, h) ->
                    dpis.flatMap { dpi ->
                        fontScales.map { scale -> listOf("variant", theme, locale, dir, sizeName, w, h, dpi, scale).joinToString("\t") }
                    }
                }
            }
        }
    }
}

// ---- The run

val screenshotOutDir: File = screenshotProps["out"]?.let { File(it).let { f -> if (f.isAbsolute) f else rootDir.resolve(it) } }
    ?: rootProject.layout.buildDirectory.dir("screenshots").get().asFile
val screenshotResultsDir: File = rootProject.layout.buildDirectory.dir("screenshot-results").get().asFile

val screenshotUsage: String = """
    |Usage: ./gradlew screenshot -Psource=<what> [flags]   (see tools/screenshot/README.md)
    |  <what>: com.example.template.x.MyComposable | path/to/snippet.kt | :module (its @Preview functions) | previews (all)
    |  flags:  -Pmodule=:app (snippet)  -Pfilter=<text> (previews)  -Ptheme=light,dark  -Plocale=en,ar
    |          -Pdir=auto|ltr|rtl  -Psize=phone,narrow|tablet|360x800  -Pdensity=420  -PfontScale=1  -Pout=<folder>
""".trimMargin()

fun resolveSource(source: String): List<ShotModule> {
    val filter: String? = screenshotProps["filter"]
    val asFile: File = File(source).let { if (it.isAbsolute) it else rootDir.resolve(source) }
    return when {
        source == "previews" -> rootProject.subprojects.filter { it.path != ":tools:screenshot" }
            .map { ShotModule(it.path, previewsOf(it, filter), null) }
            .filter { it.items.isNotEmpty() }
        source.startsWith(":") -> {
            val project: Project = rootProject.findProject(source)
                ?: throw GradleException("screenshot: there is no module `$source`")
            listOf(ShotModule(project.path, previewsOf(project, filter), null))
        }
        asFile.isFile -> listOf(snippetModule(asFile, screenshotProps["module"] ?: ":app"))
        Regex("""[\w.]+\.\w+""").matches(source) -> listOf(findComposable(source))
        else -> throw GradleException("screenshot: `$source` is not a file, a module, `previews` or a function name.\n$screenshotUsage")
    }
}

/** The runner class written into the rendered module: one JUnit test per batch of the spec, run by Robolectric. */
val runnerSource: String
    get() = """
        |package $snippetPackage
        |
        |import com.example.template.tools.screenshot.ScreenshotRenderer
        |import com.example.template.tools.screenshot.ScreenshotRunnerSupport
        |import org.junit.Test
        |import org.junit.runner.RunWith
        |import org.robolectric.ParameterizedRobolectricTestRunner
        |import org.robolectric.annotation.Config
        |import org.robolectric.annotation.GraphicsMode
        |
        |// GENERATED by tools/screenshot/screenshot.gradle.kts for one `./gradlew screenshot` run. Not a test.
        |@RunWith(ParameterizedRobolectricTestRunner::class)
        |@GraphicsMode(GraphicsMode.Mode.NATIVE)
        |@Config(sdk = [34], application = android.app.Application::class)
        |class ScreenshotRun(private val batch: Int, @Suppress("unused") private val label: String) {
        |    @Test
        |    fun render() {
        |        ScreenshotRenderer.render(batch)
        |    }
        |
        |    companion object {
        |        @JvmStatic
        |        @ParameterizedRobolectricTestRunner.Parameters(name = "{1}")
        |        fun batches(): List<Array<Any>> = ScreenshotRunnerSupport.parameters()
        |    }
        |}
        |""".trimMargin()

val screenshotTask = tasks.register(screenshotTaskName) {
    group = "help"
    description = "Renders Compose code into PNG files: -Psource=<function | snippet file | :module | previews>. " +
        "See tools/screenshot/README.md."
}

if (screenshotRequested) {
    val source: String = screenshotProps["source"] ?: throw GradleException("screenshot: no -Psource.\n$screenshotUsage")
    val modules: List<ShotModule> = resolveSource(source)
    val itemCount: Int = modules.sumOf { it.items.size }
    if (itemCount == 0) throw GradleException("screenshot: `$source` has no @Preview function to render (filter: ${screenshotProps["filter"]})")
    val variants: List<String> = variantRecords()
    logger.lifecycle("screenshot: $itemCount composable(s) x ${variants.size} variant(s) in ${modules.joinToString { it.path }}")

    val prepare = tasks.register("screenshotPrepare") {
        doLast {
            // The default folder holds only this tool's pictures, so it is emptied; a folder given with -Pout is not.
            if (screenshotProps["out"] == null) screenshotOutDir.deleteRecursively()
            screenshotOutDir.mkdirs()
            screenshotResultsDir.deleteRecursively()
        }
    }

    modules.forEach { module ->
        val target: Project = rootProject.project(module.path)
        val generatedDir: File = target.layout.buildDirectory.dir("generated/screenshot/kotlin").get().asFile
        val specFile: File = target.layout.buildDirectory.file("screenshot/spec.tsv").get().asFile
        val resultsPrefix: String = screenshotResultsDir.resolve(module.path.trim(':').replace(':', '_') + "_").path

        generatedDir.deleteRecursively()
        val packageDir: File = generatedDir.resolve(snippetPackage.replace('.', '/')).apply { mkdirs() }
        packageDir.resolve("ScreenshotRun.kt").writeText(runnerSource)
        module.snippetSource?.let { packageDir.resolve("Snippet.kt").writeText(it) }
        specFile.parentFile.mkdirs()
        specFile.writeText(
            (
                listOf("out\t${screenshotOutDir.path}", "results\t$resultsPrefix") +
                    module.items.map { "item\t${it.name}\t${it.jvmClass}\t${it.method}" } +
                    variants
                ).joinToString("\n", postfix = "\n"),
        )

        // The Kotlin plugin's types are not on the classpath of an applied script, so the source set is reached by
        // name: its `kotlin` folder set is a plain Gradle SourceDirectorySet.
        target.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            val kotlinSourceSets = target.extensions.getByName("kotlin")
                .withGroovyBuilder { getProperty("sourceSets") } as NamedDomainObjectContainer<*>
            kotlinSourceSets.matching { (it as Named).name == "androidUnitTest" }.configureEach {
                (withGroovyBuilder { getProperty("kotlin") } as SourceDirectorySet).srcDir(generatedDir)
            }
        }
        target.afterEvaluate {
            dependencies.add("androidUnitTestImplementation", project(":tools:screenshot"))
            // The renderer reads Compose resources and Android resources; a module whose tests do not need them has
            // the switch off.
            extensions.findByName("android")?.withGroovyBuilder {
                "testOptions" { "unitTests" { setProperty("includeAndroidResources", true) } }
            }
        }
        // AGP creates the unit-test task after the module's evaluation, so it is configured when it appears.
        target.tasks.withType(Test::class.java).matching { it.name == "testDebugUnitTest" }.configureEach {
            dependsOn(prepare)
            filter.includeTestsMatching("$snippetPackage.ScreenshotRun")
            filter.isFailOnNoMatchingTests = true
            systemProperty("screenshot.spec", specFile.path)
            outputs.upToDateWhen { false }
            // A composable that does not render is reported by the screenshot task, after every other picture.
            ignoreFailures = true
            testLogging { events("passed", "failed") }
        }
        screenshotTask.configure { dependsOn("${module.path}:testDebugUnitTest") }
    }

    screenshotTask.configure {
        doLast {
            val results: List<String> = screenshotResultsDir.listFiles().orEmpty().sortedBy { it.name }
                .flatMap { it.readLines() }.filter { it.isNotBlank() }
            val failures: List<String> = results.filter { it.startsWith("fail\t") }.map { it.removePrefix("fail\t") }
            val written: Int = results.count { it.startsWith("ok\t") }
            val expected: Int = itemCount * variants.size
            val failuresFile: File = screenshotOutDir.resolve("failures.txt")
            if (failures.isEmpty()) failuresFile.delete() else failuresFile.writeText(failures.joinToString("\n", postfix = "\n"))
            logger.lifecycle("screenshot: $written of $expected picture(s) written")
            failures.take(20).forEach { logger.lifecycle("  FAILED $it") }
            if (failures.size > 20) logger.lifecycle("  ... ${failures.size - 20} more in $failuresFile")
            logger.lifecycle("screenshot: folder ${screenshotOutDir.path}")
            if (written + failures.size < expected) {
                throw GradleException("screenshot: ${expected - written - failures.size} picture(s) were not attempted; see the test output above")
            }
            if (failures.isNotEmpty()) throw GradleException("screenshot: ${failures.size} picture(s) failed; see $failuresFile")
        }
    }
}
