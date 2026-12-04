package com.example.template.tools.screenshot

import android.graphics.Bitmap
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.reflect.ComposableMethod
import androidx.compose.runtime.reflect.asComposableMethod
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.Locale

/**
 * Renders the composables of one batch into PNG files. Called by the runner class that the Gradle wiring generates in
 * the rendered module; each call is one JUnit test, so a batch is a unit of progress and of the hang watchdog.
 *
 * Every composable gets a fresh activity: one that fails (it needs Koin, a server, a parameter) is written down as a
 * failure and cannot break the ones after it. The batch fails at the end when any of its composables did.
 */
object ScreenshotRenderer {
    private const val FULL_QUALITY: Int = 100
    private const val KOIN_HINT: String = "it needs Koin: render its @Preview, or a snippet that calls its *Content " +
        "composable with a ready state (tools/screenshot/README.md, Limits)"

    fun render(batchIndex: Int) {
        val spec: ScreenshotSpec = ScreenshotSpec.load()
        val batch: ScreenshotBatch = spec.batches()[batchIndex]
        val variant: ScreenshotVariant = batch.variant
        val savedLocale: Locale = Locale.getDefault()
        val savedLocaleList: LocaleList = LocaleList.getDefault()
        RuntimeEnvironment.setQualifiers(variant.qualifiers)
        RuntimeEnvironment.setFontScale(variant.fontScale)
        Locale.setDefault(variant.javaLocale)
        val results: MutableList<String> = mutableListOf()
        try {
            batch.items.forEach { item: ScreenshotItem ->
                val file = File(spec.outDir, "${item.name}__${variant.label}.png")
                results += runCatching { renderOne(item, variant, file) }.fold(
                    onSuccess = { "ok\t${file.name}" },
                    onFailure = { error: Throwable -> "fail\t${item.name}\t${variant.label}\t${error.describe()}" },
                )
            }
        } finally {
            Locale.setDefault(savedLocale)
            LocaleList.setDefault(savedLocaleList)
            File("${spec.resultsPrefix}$batchIndex.txt").apply { parentFile?.mkdirs() }
                .writeText(results.joinToString("\n", postfix = "\n"))
        }
        val failures: List<String> = results.filter { it.startsWith("fail") }
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    /**
     * Renders [item] and writes [file] only when the whole render succeeded, also its end: a composable that throws
     * after the first frame leaves no half-drawn picture behind.
     *
     * The picture is the content box, cut to the content. When the content draws nothing in the activity's window but
     * opens a dialog or a popup (a window of its own), that window is the picture instead.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun renderOne(item: ScreenshotItem, variant: ScreenshotVariant, file: File) {
        val composable: ComposableMethod = findComposable(item)
        var bitmap: Bitmap? = null
        runAndroidComposeUiTest<ComponentActivity> {
            setContent { ScreenshotFrame(variant) { Invoke(composable) } }
            waitForIdle()
            val content: SemanticsNodeInteraction = onNodeWithTag(SCREENSHOT_CONTENT_TAG)
            val drawn: Boolean = content.fetchSemanticsNode().size.let { it.width > 0 && it.height > 0 }
            val window: SemanticsNodeInteraction? = if (drawn) null else ownWindow()
            bitmap = (window ?: content).captureToImage().asAndroidBitmap()
            waitForIdle()
        }
        val picture: Bitmap = checkNotNull(bitmap)
        file.parentFile?.mkdirs()
        file.outputStream().use { stream -> picture.compress(Bitmap.CompressFormat.PNG, FULL_QUALITY, stream) }
    }

    /** The first dialog, or else the first popup, on screen; null when there is neither. */
    @OptIn(ExperimentalTestApi::class)
    private fun ComposeUiTest.ownWindow(): SemanticsNodeInteraction? =
        listOf(isDialog(), isPopup()).firstNotNullOfOrNull { matcher: SemanticsMatcher ->
            onAllNodes(matcher).takeIf { it.fetchSemanticsNodes().isNotEmpty() }?.onFirst()
        }

    /**
     * The composable method of [item]. Private functions (most previews are) are opened for reflection. Of several
     * overloads the one with the fewest parameters wins; parameters are passed as "use the default", so a function
     * with a parameter that has no default fails here and is rendered through a snippet instead.
     */
    private fun findComposable(item: ScreenshotItem): ComposableMethod {
        val owner: Class<*> = Class.forName(item.className, true, Thread.currentThread().contextClassLoader)
        val composable: ComposableMethod = owner.declaredMethods
            // A function with a value-class parameter (Color, Dp) has a mangled JVM name: `Name-<hash>`.
            .filter { it.name == item.methodName || it.name.startsWith("${item.methodName}-") }
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .mapNotNull { it.asComposableMethod() }
            .minByOrNull { it.parameterCount }
            ?: error("${item.className} has no top-level @Composable function ${item.methodName}")
        composable.asMethod().isAccessible = true
        return composable
    }

    private fun Throwable.describe(): String {
        val root: Throwable = generateSequence(this) { it.cause }.last()
        val text: String = if (root === this) toString() else "$this (cause: $root)"
        val hint: String = if ("Koin" in root.toString()) " -- $KOIN_HINT" else ""
        return (text + hint).replace('\n', ' ').replace('\t', ' ')
    }
}

@Composable
private fun Invoke(composable: ComposableMethod) {
    composable.invoke(currentComposer, null)
}
