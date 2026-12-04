package com.example.template.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import platform.UIKit.UIDevice
import platform.posix.uname
import platform.posix.utsname

actual val DEVICE_OS_VERSION: String = UIDevice.currentDevice.systemVersion

/** The machine identifier, e.g. "iPhone15,2" — stable and precise, unlike the user-editable device name. */
@OptIn(ExperimentalForeignApi::class)
actual val DEVICE_MODEL: String = memScoped {
    val info = alloc<utsname>()
    uname(info.ptr)
    info.machine.toKString().ifEmpty { UIDevice.currentDevice.model }
}
