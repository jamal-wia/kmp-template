package com.example.template.core.util

/**
 * The installed app's version, as the build generated it from `gradle/libs.versions.toml`
 * (`app-versionName` / `app-versionCode`). Bound once by the app shell; a settings or about screen
 * shows it, and the network layer can send it to the backend.
 */
data class AppVersion(val name: String, val code: Int)
