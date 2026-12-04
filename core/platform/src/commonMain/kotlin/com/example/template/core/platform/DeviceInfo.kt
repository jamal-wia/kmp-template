package com.example.template.core.platform

/** Operating system version, e.g. `"14"` / `"17.4"` — sent as the `X-Os-Version` header. */
expect val DEVICE_OS_VERSION: String

/** Device model, e.g. `"Google Pixel 7"` (Android manufacturer+model) / `"iPhone15,2"` (iOS machine id)
 *  — sent as the `X-Device-Model` header. */
expect val DEVICE_MODEL: String
