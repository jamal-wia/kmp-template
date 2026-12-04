package com.example.template.devmenu

import com.example.template.network.BackendEnvironment
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch // feature:mock-backend:line
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.template.core.designsystem.component.textfield.AppTextField
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.testing.TestTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Wraps the app's content with the dev menu of a debug build: a small DEV badge in the corner that opens
 * it. Draws nothing extra in a release build. Its texts are English on purpose — a developer tool,
 * never seen by users, not translated.
 */
@Composable
fun DevMenuHost(controller: DevMenuController, content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        content()
        if (controller.isAvailable) {
            Text(
                text = "DEV",
                style = AppTheme.typography.labelSmall,
                color = AppTheme.colors.onWarning,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .safeDrawingPadding()
                    .padding(AppTheme.spacing.xs)
                    .background(AppTheme.colors.warning, AppTheme.shapes.small)
                    .clickable(onClick = controller::open)
                    .padding(horizontal = AppTheme.spacing.sm, vertical = AppTheme.spacing.xxs)
                    .testTag(TestTags.DevMenu.BADGE),
            )
            val isOpen: State<Boolean> = controller.isOpen.collectAsStateWithLifecycle()
            if (isOpen.value) DevMenuDialog(controller)
        }
    }
}

@Composable
private fun DevMenuDialog(controller: DevMenuController) {
    val scope: CoroutineScope = rememberCoroutineScope()
    var baseUrl: String by remember { mutableStateOf(controller.currentBaseUrl) }
    var mockEnabled: Boolean by remember { mutableStateOf(controller.isMockEnabled) } // feature:mock-backend:line
    val isValid: Boolean = controller.isValidBaseUrl(baseUrl)

    AlertDialog(
        onDismissRequest = controller::close,
        modifier = Modifier.testTag(TestTags.DevMenu.DIALOG),
        title = { Text("Dev menu") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.sm)) {
                BackendEnvironment.entries.forEach { environment: BackendEnvironment ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = baseUrl == environment.url,
                                onClick = { baseUrl = environment.url },
                                role = Role.RadioButton,
                            )
                            .testTag(TestTags.DevMenu.backendOption(environment.name)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = baseUrl == environment.url, onClick = null)
                        Text(environment.name, modifier = Modifier.padding(start = AppTheme.spacing.sm))
                    }
                }
                AppTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = "Base URL",
                    error = if (isValid) null else "scheme://host[:port]",
                    modifier = Modifier.testTag(TestTags.DevMenu.CUSTOM_URL_FIELD),
                )
                // feature:mock-backend:begin
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mock backend", modifier = Modifier.weight(1f))
                    Switch(
                        checked = mockEnabled,
                        onCheckedChange = { mockEnabled = it },
                        modifier = Modifier.testTag(TestTags.DevMenu.MOCK_SWITCH),
                    )
                }
                // feature:mock-backend:end
                Text(
                    text = "Applying signs out and restarts the app.",
                    style = AppTheme.typography.bodySmall,
                    color = AppTheme.colors.textSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = isValid,
                // feature:mock-backend:begin
                onClick = { scope.launch { controller.applyAndRestart(baseUrl = baseUrl, mockEnabled = mockEnabled) } },
                // feature:mock-backend:else
                // onClick = { scope.launch { controller.applyAndRestart(baseUrl = baseUrl) } },
                // feature:mock-backend:end
                modifier = Modifier.testTag(TestTags.DevMenu.RESTART_BUTTON),
            ) { Text("Apply and restart") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { scope.launch { controller.resetAndRestart() } }) { Text("Reset") }
                TextButton(onClick = controller::close) { Text("Close") }
            }
        },
    )
}
