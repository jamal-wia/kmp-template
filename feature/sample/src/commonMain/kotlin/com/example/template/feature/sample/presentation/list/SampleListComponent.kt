package com.example.template.feature.sample.presentation.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.template.core.coroutines.AppDispatchers
import com.example.template.core.util.ApiErrorKind
import com.example.template.core.util.toImmutable
import com.example.template.feature.sample.SampleRoutes // feature:settings-feature:line
import com.example.template.feature.sample.domain.model.SampleItem
import com.example.template.feature.sample.domain.usecase.ObserveSampleItemsUseCase
import com.example.template.feature.sample.domain.usecase.RefreshSampleItemsUseCase
import com.example.template.feature.sample.domain.usecase.ToggleFavoriteUseCase
import com.example.template.feature.sample.presentation.detail.SampleDetailScreenConfig
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.essenty.lifecycle.coroutines.coroutineScope
import io.github.jamal_wia.decomposenavigator.RenderComponent
import io.github.jamal_wia.decomposenavigator.config.ScreenConfig
import io.github.jamal_wia.decomposenavigator.navigator.LiveNavigator
import io.github.jamal_wia.decomposenavigator.navigator.base.LocalEnclosingLineNavigator
import io.github.jamal_wia.decomposenavigator.navigator.impl.LineNavigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

@Serializable
data object SampleListScreenConfig : ScreenConfig

/**
 * The sample list. The component owns the state and the logic; [Render] only hands both to the
 * stateless [SampleListContent], which previews and UI tests drive directly.
 *
 * Its coroutines run on the component's own scope, which dies with the screen.
 */
class SampleListComponent(
    @Suppress("UNUSED_PARAMETER") config: SampleListScreenConfig,
    componentContext: ComponentContext,
) : RenderComponent, KoinComponent, ComponentContext by componentContext {

    private val observeItems: ObserveSampleItemsUseCase by inject()
    private val refreshItems: RefreshSampleItemsUseCase by inject()
    private val toggleFavorite: ToggleFavoriteUseCase by inject()
    private val routes: SampleRoutes by inject() // feature:settings-feature:line
    private val dispatchers: AppDispatchers by inject()

    private val scope: CoroutineScope = coroutineScope(SupervisorJob() + dispatchers.main)
    private val navigator: LiveNavigator<LineNavigator> = LiveNavigator(scope, dispatchers.main)

    private val mutableState: MutableStateFlow<SampleListState> = MutableStateFlow(SampleListState())
    val state: StateFlow<SampleListState> = mutableState.asStateFlow()

    private val actions: SampleListActions = SampleListActions(
        onRefresh = ::refresh,
        onItemClick = ::openItem,
        onFavoriteClick = ::onFavoriteClick,
        onSettingsClick = ::openSettings, // feature:settings-feature:line
    )

    init {
        scope.launch {
            observeItems().collect { items: List<SampleItem> ->
                mutableState.update { it.copy(items = items.toImmutable(), isLoaded = true) }
            }
        }
        refresh()
    }

    fun refresh() {
        if (mutableState.value.isRefreshing) return
        scope.launch {
            mutableState.update { it.copy(isRefreshing = true, error = null) }
            val error: ApiErrorKind? = refreshItems()
            mutableState.update { it.copy(isRefreshing = false, error = error) }
        }
    }

    private fun openItem(item: SampleItem) {
        navigator.navigate { it.push(SampleDetailScreenConfig(itemId = item.id)) }
    }

    private fun onFavoriteClick(item: SampleItem) {
        scope.launch { toggleFavorite(item) }
    }

    // feature:settings-feature:begin
    private fun openSettings() {
        navigator.navigate { it.push(routes.settings()) }
    }
    // feature:settings-feature:end

    @Composable
    override fun Render() {
        navigator.publish(LocalEnclosingLineNavigator)
        val current: State<SampleListState> = state.collectAsStateWithLifecycle()
        SampleListContent(state = current.value, actions = actions)
    }
}
