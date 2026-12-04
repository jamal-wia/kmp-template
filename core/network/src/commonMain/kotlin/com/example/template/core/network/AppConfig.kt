package com.example.template.core.network

/**
 * What the process was started with — an immutable snapshot built once by the platform entry point
 * (`TemplateApplication` / `IosAppStartup`) before Koin starts. Nothing changes it in place.
 * The dev menu changes the stored values and restarts the app. // feature:dev-menu:line
 *
 * @param baseUrl the backend origin, without a trailing path: `https://api.example.com`.
 * @param isDebugBuild the platform's debug flag, read once.
 * @param isMockEnabled requests go to the in-process mock backend instead of [baseUrl]. // feature:mock-backend:line
 */
data class AppConfig(
    val baseUrl: String,
    val isDebugBuild: Boolean,
    val isMockEnabled: Boolean, // feature:mock-backend:line
)
