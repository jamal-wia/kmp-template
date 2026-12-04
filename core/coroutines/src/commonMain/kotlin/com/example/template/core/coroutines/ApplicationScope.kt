package com.example.template.core.coroutines

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlin.coroutines.CoroutineContext

/**
 * The one scope for work that lives as long as the process: app-lifetime singletons (a connectivity
 * flag shared through `stateIn`, the outbox engine). A type of its own rather than a named
 * `CoroutineScope`, so a constructor says "process lifetime" in its signature and Koin cannot hand it a
 * screen's scope by mistake.
 *
 * [SupervisorJob]: one failing child does not cancel its siblings. Nothing ever cancels this scope —
 * a screen's work belongs on the component's own `coroutineScope()`, which dies with the screen.
 */
class ApplicationScope(dispatchers: AppDispatchers) : CoroutineScope {
    override val coroutineContext: CoroutineContext = SupervisorJob() + dispatchers.default
}
