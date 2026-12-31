package com.example.template.network

/**
 * The backends a build can talk to. Replace the URLs with the project's; [defaultFor] decides which one a
 * build starts on.
 *
 * Only debug builds have a dev menu, so only they can leave their default. // feature:dev-menu:line
 */
enum class BackendEnvironment(val url: String) {
    PRODUCTION("https://api.example.com"),
    STAGING("https://staging.api.example.com"),

    // feature:dev-menu:begin
    /** A backend on the developer's machine, as the Android emulator sees it. On iOS use the host's LAN address. */
    LOCAL("http://10.0.2.2:8080"),
    // feature:dev-menu:end
    ;

    companion object {
        fun defaultFor(isDebugBuild: Boolean): BackendEnvironment = if (isDebugBuild) STAGING else PRODUCTION

        // feature:dev-menu:begin
        /** The environment whose URL is exactly [url], or `null` for a custom address. */
        fun of(url: String): BackendEnvironment? = entries.firstOrNull { it.url == url }
        // feature:dev-menu:end
    }
}
