package com.example.template.feature.settings.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import com.example.template.core.designsystem.component.topbar.AppTopBar
import com.example.template.core.designsystem.theme.AppPreviewTheme
import com.example.template.core.designsystem.theme.AppTheme
import com.example.template.core.settings.AppLanguage
import com.example.template.core.settings.ThemeMode
import com.example.template.core.testing.TestTags
import com.example.template.feature.settings.resources.Res
import com.example.template.feature.settings.resources.settings_app_version
import com.example.template.feature.settings.resources.settings_language
import com.example.template.feature.settings.resources.settings_language_system
import com.example.template.feature.settings.resources.settings_theme
import com.example.template.feature.settings.resources.settings_theme_dark
import com.example.template.feature.settings.resources.settings_theme_light
import com.example.template.feature.settings.resources.settings_theme_system
import com.example.template.feature.settings.resources.settings_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun SettingsContent(
    state: SettingsState,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.testTag(TestTags.Settings.ROOT),
        containerColor = AppTheme.colors.background,
        topBar = { AppTopBar(title = stringResource(Res.string.settings_title), onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = AppTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.lg),
        ) {
            OptionGroup(title = stringResource(Res.string.settings_theme)) {
                ThemeMode.entries.forEach { mode: ThemeMode ->
                    OptionRow(
                        label = stringResource(mode.label()),
                        isSelected = mode == state.themeMode,
                        onSelect = { onThemeModeSelected(mode) },
                        testTag = TestTags.Settings.themeOption(mode.key),
                    )
                }
            }
            OptionGroup(title = stringResource(Res.string.settings_language)) {
                AppLanguage.entries.forEach { language: AppLanguage ->
                    OptionRow(
                        // A language is named in itself, so a user who picked the wrong one can find theirs.
                        label = if (language == AppLanguage.System) {
                            stringResource(Res.string.settings_language_system)
                        } else {
                            language.displayName
                        },
                        isSelected = language == state.language,
                        onSelect = { onLanguageSelected(language) },
                        testTag = TestTags.Settings.languageOption(language.key),
                    )
                }
            }
            Text(
                text = stringResource(Res.string.settings_app_version, state.appVersion),
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.textSecondary,
                modifier = Modifier
                    .padding(horizontal = AppTheme.spacing.md)
                    .testTag(TestTags.Settings.APP_VERSION),
            )
        }
    }
}

private fun ThemeMode.label(): StringResource = when (this) {
    ThemeMode.System -> Res.string.settings_theme_system
    ThemeMode.Light -> Res.string.settings_theme_light
    ThemeMode.Dark -> Res.string.settings_theme_dark
}

@Composable
private fun OptionGroup(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.selectableGroup()) {
        Text(
            text = title,
            style = AppTheme.typography.titleSmall,
            color = AppTheme.colors.primary,
            modifier = Modifier.padding(horizontal = AppTheme.spacing.md, vertical = AppTheme.spacing.xs),
        )
        content()
    }
}

@Composable
private fun OptionRow(label: String, isSelected: Boolean, onSelect: () -> Unit, testTag: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppTheme.sizes.minTouchTarget)
            .selectable(selected = isSelected, onClick = onSelect, role = Role.RadioButton)
            .padding(horizontal = AppTheme.spacing.md)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.md),
    ) {
        // The row is the click target and carries the role; the button only draws the state.
        RadioButton(selected = isSelected, onClick = null)
        Text(text = label, style = AppTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
    }
}

@Preview
@Composable
private fun SettingsContentPreview() {
    AppPreviewTheme {
        SettingsContent(
            state = SettingsState(themeMode = ThemeMode.Dark, language = AppLanguage.Russian, appVersion = "1.0.0 (1)"),
            onThemeModeSelected = {},
            onLanguageSelected = {},
            onBack = {},
        )
    }
}
