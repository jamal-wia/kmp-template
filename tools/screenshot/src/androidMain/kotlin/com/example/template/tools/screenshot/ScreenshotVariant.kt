package com.example.template.tools.screenshot

import java.util.Locale

/**
 * The look and the window of one picture: theme, language and reading direction, window size in dp, density and font
 * scale. [label] is how the picture's file name says which variant it is.
 */
internal data class ScreenshotVariant(
    val dark: Boolean,
    val locale: String,
    val ltr: Boolean,
    val sizeName: String,
    val widthDp: Int,
    val heightDp: Int,
    val dpi: Int,
    val fontScale: Float,
) {
    val label: String
        get() = listOf(
            if (dark) "dark" else "light",
            locale,
            if (ltr) "ltr" else "rtl",
            sizeName,
            "${dpi}dpi",
            "fs${fontScale.toString().removeSuffix(".0")}",
        ).joinToString("_")

    /**
     * The Robolectric qualifiers of the window, in the order Android requires: locale, layout direction, width,
     * height, night mode, density. A locale with a region (`pt-BR`) is written in the BCP 47 form (`b+pt+BR`).
     */
    val qualifiers: String
        get() {
            val localeQualifier: String = if ('-' in locale) "b+" + locale.replace('-', '+') else locale
            return listOf(
                localeQualifier,
                if (ltr) "ldltr" else "ldrtl",
                "w${widthDp}dp",
                "h${heightDp}dp",
                if (dark) "night" else "notnight",
                "${dpi}dpi",
            ).joinToString("-")
        }

    val javaLocale: Locale get() = Locale.forLanguageTag(locale)

    companion object {
        private const val CELLS: Int = 8

        fun fromCells(cells: List<String>): ScreenshotVariant {
            require(cells.size == CELLS) { "A screenshot variant has $CELLS cells, not ${cells.size}: $cells" }
            return ScreenshotVariant(
                dark = cells[0] == "dark",
                locale = cells[1],
                ltr = cells[2] == "ltr",
                sizeName = cells[3],
                widthDp = cells[4].toInt(),
                heightDp = cells[5].toInt(),
                dpi = cells[6].toInt(),
                fontScale = cells[7].toFloat(),
            )
        }
    }
}
