package com.example.template.core.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.template.core.logger.TagLogger

class AndroidUrlOpener(private val context: Context) : UrlOpener {
    private val log: TagLogger = TagLogger("UrlOpener")

    override fun openUrl(absoluteUrl: String) {
        runCatching {
            val intent: Intent = Intent(Intent.ACTION_VIEW, Uri.parse(absoluteUrl)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }.onFailure { t -> log.e(t) { "Failed to open URL" } }
    }
}
