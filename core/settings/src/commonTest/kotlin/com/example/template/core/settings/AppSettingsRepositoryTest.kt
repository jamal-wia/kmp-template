package com.example.template.core.settings

import io.github.jamal_wia.kmptoolkit.language.AppLanguageHolder
import io.github.jamal_wia.kmptoolkit.storage.testing.InMemoryKeyValueStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import io.github.jamal_wia.kmptoolkit.language.AppLanguage as ToolkitAppLanguage

class AppSettingsRepositoryTest {

    private class RecordingLanguageHolder : AppLanguageHolder {
        val applied: MutableList<ToolkitAppLanguage> = mutableListOf()
        override val languageFlow: StateFlow<ToolkitAppLanguage> = MutableStateFlow(ToolkitAppLanguage.System)
        override fun setLanguage(language: ToolkitAppLanguage) {
            applied += language
        }
    }

    @Test
    fun `a fresh store starts on system theme and system language`() {
        val repository = AppSettingsRepository(InMemoryKeyValueStorage(), RecordingLanguageHolder())

        assertEquals(ThemeMode.System, repository.themeMode.value)
        assertEquals(AppLanguage.System, repository.language.value)
    }

    @Test
    fun `choices survive a restart over the same store`() {
        val storage = InMemoryKeyValueStorage()
        AppSettingsRepository(storage, RecordingLanguageHolder()).apply {
            setThemeMode(ThemeMode.Dark)
            setLanguage(AppLanguage.Russian)
        }

        val restarted = AppSettingsRepository(storage, RecordingLanguageHolder())

        assertEquals(ThemeMode.Dark, restarted.themeMode.value)
        assertEquals(AppLanguage.Russian, restarted.language.value)
    }

    @Test
    fun `the language is re-applied to the platform even when unchanged`() {
        val holder = RecordingLanguageHolder()
        val repository = AppSettingsRepository(InMemoryKeyValueStorage(), holder)

        repository.setLanguage(AppLanguage.Arabic)
        repository.setLanguage(AppLanguage.Arabic)

        assertEquals(2, holder.applied.size)
        assertFalse(holder.applied.last().isLtr)
    }

    @Test
    fun `an unknown stored key falls back to system`() {
        assertEquals(ThemeMode.System, ThemeMode.fromKey("sepia"))
        assertEquals(AppLanguage.System, AppLanguage.fromKey("xx"))
    }

    @Test
    fun `plural rules are known for offered languages and unknown otherwise`() {
        assertTrue(AppLanguage.hasPluralRulesFor("ru"))
        assertFalse(AppLanguage.hasPluralRulesFor("tg"))
    }
}
