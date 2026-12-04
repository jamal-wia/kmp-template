package com.example.template.core.logger

import kotlin.experimental.ExperimentalNativeApi

@OptIn(ExperimentalNativeApi::class)
internal actual val isDebugBinary: Boolean = Platform.isDebugBinary
