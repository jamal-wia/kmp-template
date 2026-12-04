package com.example.template.core.testing

import androidx.compose.ui.Modifier

/**
 * On Android, exposes every `Modifier.testTag(...)` below this node as an accessibility resource-id, so
 * UI Automator, Appium and Maestro find elements by their Compose test tag. A no-op on iOS. Applied
 * once, at the root of the app.
 */
expect fun Modifier.testTagsAsResourceId(): Modifier
