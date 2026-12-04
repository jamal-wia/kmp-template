package com.example.template.core.testutils.statekeeper

import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import kotlinx.serialization.json.Json

private val json: Json = Json

/**
 * Serializes the saved state and rebuilds a dispatcher from it — what the Android saved-state Bundle
 * does across a process kill.
 *
 * The shortcut this exists to prevent is handing `save()` straight into a new dispatcher: that keeps
 * the objects in memory, so a slice whose serializer is broken, missing or lossy round-trips
 * perfectly and the test claims a process-death guarantee the app does not have. Going through a
 * string makes every slice's real serializer run.
 */
fun StateKeeperDispatcher.reload(): StateKeeperDispatcher {
    val encoded: String = json.encodeToString(SerializableContainer.serializer(), save())
    return StateKeeperDispatcher(json.decodeFromString(SerializableContainer.serializer(), encoded))
}
