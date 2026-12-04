package com.example.template.tools.screenshot

import java.io.File

/**
 * What one `./gradlew screenshot` run renders in one module, as the Gradle wiring (screenshot.gradle.kts) wrote it:
 * the folder the pictures go to, the composables, and the variants each composable is rendered in.
 *
 * The file is tab-separated, one record per line:
 * ```
 * out      <absolute folder>
 * results  <absolute file prefix for the per-batch results>
 * item     <picture name>  <JVM class>  <method>
 * variant  <theme>  <locale>  <ltr|rtl>  <size name>  <width dp>  <height dp>  <dpi>  <font scale>
 * ```
 */
internal class ScreenshotSpec(
    val outDir: File,
    val resultsPrefix: String,
    val items: List<ScreenshotItem>,
    val variants: List<ScreenshotVariant>,
) {
    /** Every variant, with the items cut into groups small enough that one test stays far below the hang limit. */
    fun batches(): List<ScreenshotBatch> = variants.flatMap { variant: ScreenshotVariant ->
        items.chunked(BATCH_SIZE).map { chunk: List<ScreenshotItem> -> ScreenshotBatch(variant, chunk) }
    }

    companion object {
        const val SPEC_PROPERTY: String = "screenshot.spec"
        private const val BATCH_SIZE: Int = 10

        fun load(): ScreenshotSpec {
            val path: String = checkNotNull(System.getProperty(SPEC_PROPERTY)) {
                "No $SPEC_PROPERTY: run this through `./gradlew screenshot`, not as a test."
            }
            return parse(File(path).readLines())
        }

        fun parse(lines: List<String>): ScreenshotSpec {
            var outDir: File? = null
            var resultsPrefix: String? = null
            val items: MutableList<ScreenshotItem> = mutableListOf()
            val variants: MutableList<ScreenshotVariant> = mutableListOf()
            lines.filter { it.isNotBlank() }.forEach { line: String ->
                val cells: List<String> = line.split('\t')
                when (cells.first()) {
                    "out" -> outDir = File(cells[1])
                    "results" -> resultsPrefix = cells[1]
                    "item" -> items += ScreenshotItem(name = cells[1], className = cells[2], methodName = cells[3])
                    "variant" -> variants += ScreenshotVariant.fromCells(cells.drop(1))
                    else -> error("Unknown record in the screenshot spec: $line")
                }
            }
            return ScreenshotSpec(
                outDir = checkNotNull(outDir) { "The screenshot spec names no output folder" },
                resultsPrefix = checkNotNull(resultsPrefix) { "The screenshot spec names no results file" },
                items = items,
                variants = variants,
            )
        }
    }
}

/** A composable to render: the static JVM method [methodName] of [className], saved under [name]. */
internal data class ScreenshotItem(val name: String, val className: String, val methodName: String)

/** One variant with the items rendered in it by one test. */
internal data class ScreenshotBatch(val variant: ScreenshotVariant, val items: List<ScreenshotItem>)

/** The parameters of the generated runner class: one test per batch, named after its variant and its place. */
object ScreenshotRunnerSupport {
    fun parameters(): List<Array<Any>> {
        val batches: List<ScreenshotBatch> = ScreenshotSpec.load().batches()
        return batches.mapIndexed { index: Int, batch: ScreenshotBatch ->
            arrayOf<Any>(index, "${batch.variant.label} ${index + 1}/${batches.size}")
        }
    }
}
