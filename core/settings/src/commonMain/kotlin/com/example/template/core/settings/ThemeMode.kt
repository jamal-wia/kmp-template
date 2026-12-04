package com.example.template.core.settings

/** The theme the user picked. [System] follows the device's light/dark setting. */
enum class ThemeMode(val key: String) {
    System("system"),
    Light("light"),
    Dark("dark"),
    ;

    companion object {
        /** An unknown or missing key — a value written by a newer build, a cleared store — is [System]. */
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: System
    }
}
