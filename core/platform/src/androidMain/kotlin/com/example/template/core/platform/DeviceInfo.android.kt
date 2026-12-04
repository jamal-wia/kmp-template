package com.example.template.core.platform

import android.os.Build

/** Android reports the user-visible release, e.g. "14". */
actual val DEVICE_OS_VERSION: String = Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT.toString()

/** "Google Pixel 7" — manufacturer prefixed unless the model already starts with it (some OEMs do). */
actual val DEVICE_MODEL: String = run {
    val manufacturer: String = Build.MANUFACTURER.orEmpty().trim()
    val model: String = Build.MODEL.orEmpty().trim()
    when {
        model.isEmpty() -> manufacturer.ifEmpty { "unknown" }
        manufacturer.isEmpty() || model.startsWith(manufacturer, ignoreCase = true) -> model
        else -> "${manufacturer.replaceFirstChar { it.uppercaseChar() }} $model"
    }
}
