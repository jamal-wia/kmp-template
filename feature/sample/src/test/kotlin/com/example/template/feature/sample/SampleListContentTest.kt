package com.example.template.feature.sample

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.template.core.designsystem.theme.AppPreviewTheme
import com.example.template.core.testing.TestTags
import com.example.template.core.testutils.coroutines.MainDispatcherRule
import com.example.template.core.util.ApiErrorKind
import com.example.template.core.util.immutableListOf
import com.example.template.feature.sample.domain.model.SampleItem
import com.example.template.feature.sample.presentation.list.SampleListActions
import com.example.template.feature.sample.presentation.list.SampleListContent
import com.example.template.feature.sample.presentation.list.SampleListState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * The stateless list content, driven with a state and recording the actions it fires — the pattern
 * every screen test follows: no Koin, no component, elements looked up by [TestTags].
 */
@RunWith(RobolectricTestRunner::class)
class SampleListContentTest {
    @get:Rule(order = -1000)
    val mainLeakGuard: MainDispatcherRule = MainDispatcherRule()


    @get:Rule
    val compose = createComposeRule()

    private val item: SampleItem = SampleItem(id = "a", title = "A", description = "first", isFavorite = false)

    @Test
    fun `tapping an item opens it`() {
        val opened: MutableList<SampleItem> = mutableListOf()
        compose.setContent {
            AppPreviewTheme {
                SampleListContent(
                    state = SampleListState(items = immutableListOf(item), isLoaded = true),
                    actions = SampleListActions(onItemClick = { opened += it }),
                )
            }
        }

        compose.onNodeWithTag(TestTags.SampleList.item("a")).performClick()

        assertEquals(listOf(item), opened)
    }

    @Test
    fun `an empty list that failed to load offers a retry`() {
        var refreshes = 0
        compose.setContent {
            AppPreviewTheme {
                SampleListContent(
                    state = SampleListState(isLoaded = true, error = ApiErrorKind.NO_CONNECTION),
                    actions = SampleListActions(onRefresh = { refreshes++ }),
                )
            }
        }

        compose.onNodeWithTag(TestTags.Common.ERROR_STATE).assertIsDisplayed()
        compose.onNodeWithTag(TestTags.Common.RETRY_BUTTON).performClick()

        assertEquals(1, refreshes)
    }

    @Test
    fun `nothing cached yet shows the spinner, not an empty list`() {
        compose.setContent {
            AppPreviewTheme {
                SampleListContent(state = SampleListState(isLoaded = false), actions = SampleListActions())
            }
        }

        compose.onNodeWithTag(TestTags.Common.LOADING).assertIsDisplayed()
    }

    // feature:settings-feature:begin
    @Test
    fun `the settings button asks to open settings`() {
        var opened = false
        compose.setContent {
            AppPreviewTheme {
                SampleListContent(
                    state = SampleListState(items = immutableListOf(item), isLoaded = true),
                    actions = SampleListActions(onSettingsClick = { opened = true }),
                )
            }
        }

        compose.onNodeWithTag(TestTags.SampleList.SETTINGS_BUTTON).performClick()

        assertEquals(true, opened)
    }
    // feature:settings-feature:end
}
