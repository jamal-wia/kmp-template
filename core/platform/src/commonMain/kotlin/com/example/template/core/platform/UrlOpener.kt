package com.example.template.core.platform

/**
 * Hands an absolute URL to the platform: the browser, or whichever app owns the link (a PDF viewer,
 * the mail app for `mailto:`). `Intent.ACTION_VIEW` on Android, `UIApplication.openURL` on iOS.
 */
interface UrlOpener {
    fun openUrl(absoluteUrl: String)
}
