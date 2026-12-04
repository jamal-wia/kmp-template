package com.example.template.core.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlin.system.exitProcess

/** Relaunches the launcher activity in a fresh task, then ends this process. */
class AndroidAppRestarter(context: Context) : AppRestarter {
    private val appContext: Context = context.applicationContext

    override fun restart() {
        val launchIntent: Intent? = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
        val componentName: ComponentName? = launchIntent?.component
        if (componentName != null) {
            appContext.startActivity(Intent.makeRestartActivityTask(componentName))
        }
        exitProcess(0)
    }
}
