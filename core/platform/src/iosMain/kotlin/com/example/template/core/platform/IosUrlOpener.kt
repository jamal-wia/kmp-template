package com.example.template.core.platform

import com.example.template.core.logger.TagLogger
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

class IosUrlOpener : UrlOpener {
    private val log: TagLogger = TagLogger("UrlOpener")

    override fun openUrl(absoluteUrl: String) {
        val url: NSURL? = NSURL.URLWithString(absoluteUrl)
        if (url == null) {
            log.w { "Could not parse URL" }
            return
        }
        val app: UIApplication = UIApplication.sharedApplication
        if (app.canOpenURL(url)) {
            app.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
        } else {
            log.w { "UIApplication.canOpenURL returned false" }
        }
    }
}
