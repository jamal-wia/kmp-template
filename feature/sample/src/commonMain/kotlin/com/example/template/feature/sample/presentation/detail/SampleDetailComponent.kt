package com.example.template.feature.sample.presentation.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.template.core.coroutines.AppDispatchers
import com.example.template.feature.sample.domain.model.SampleItem
import com.example.template.feature.sample.domain.usecase.ObserveSampleItemUseCase
import com.example.template.feature.sample.domain.usecase.ToggleFavoriteUseCase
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
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** The config carries only what the screen needs to load itself — an id, never the item. */
@Serializable
data class SampleDetailScreenConfig(val itemId: String) : ScreenConfig

/**
 * @param isMissing the item is not in the cache — removed by a refresh while this screen was open, or
 *   a config restored after process death for an item that is gone.
 */
@Immutable
data class SampleDetailState(
    val item: SampleItem? = null,
    val isMissing: Boolean = false,
)

class SampleDetailComponent(
    private val config: SampleDetailScreenConfig,
    componentContext: ComponentContext,
) : RenderComponent, KoinComponent, ComponentContext by componentContext {

    private val observeItem: ObserveSampleItemUseCase by inject()
    private val toggleFavorite: ToggleFavoriteUseCase by inject()
    private val dispatchers: AppDispatchers by inject()

    private val scope: CoroutineScope = coroutineScope(SupervisorJob() + dispatchers.main)
    private val navigator: LiveNavigator<LineNavigator> = LiveNavigator(scope, dispatchers.main)

    private val mutableState: MutableStateFlow<SampleDetailState> = MutableStateFlow(SampleDetailState())
    val state: StateFlow<SampleDetailState> = mutableState.asStateFlow()

    init {
        scope.launch {
            observeItem(config.itemId).collect { item: SampleItem? ->
                mutableState.value = SampleDetailState(item = item, isMissing = item == null)
            }
        }
    }

    fun onFavoriteClick() {
        val item: SampleItem = mutableState.value.item ?: return
        scope.launch { toggleFavorite(item) }
    }

    fun onBack() {
        navigator.navigate { it.pop() }
    }

    @Composable
    override fun Render() {
        navigator.publish(LocalEnclosingLineNavigator)
        val current: State<SampleDetailState> = state.collectAsStateWithLifecycle()
        SampleDetailContent(state = current.value, onBack = ::onBack, onFavoriteClick = ::onFavoriteClick)
    }
}
