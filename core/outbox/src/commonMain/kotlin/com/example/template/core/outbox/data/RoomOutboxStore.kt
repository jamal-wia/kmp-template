package com.example.template.core.outbox.data

import com.example.template.core.logger.ConsoleLoggable
import com.example.template.core.logger.logE
import io.github.jamal_wia.kmptoolkit.uploader.UploaderItem
import io.github.jamal_wia.kmptoolkit.uploader.UploaderItemState
import io.github.jamal_wia.kmptoolkit.uploader.spi.UploaderStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room adapter of the library's [UploaderStore] port: maps [UploaderItem] onto the
 * `outbox` table inside the app's Room database. Living in the SAME database as the
 * domain tables is what makes the transactional enqueue possible (`RoomTransactionRunner`), which
 * is why this adapter belongs to the app and not to kmptoolkit-uploader.
 *
 * Dedup and ordering semantics — see [OutboxDao]. A row whose `state` string no longer decodes
 * into the enum (a downgrade after a future version added a value, or corruption) is PARKED
 * instead of crashing the drain — metadata poison gets the same treatment the engine gives
 * payload poison. (`tag` is a free-form app tag, so it never fails to decode.)
 */
class RoomOutboxStore(
    private val dao: OutboxDao,
) : UploaderStore, ConsoleLoggable {

    override suspend fun insertKeep(record: UploaderItem): Boolean =
        dao.insertKeep(record.toEntity()) != IGNORED_ROW_ID

    override suspend fun insertReplace(record: UploaderItem) {
        dao.insertReplace(record.toEntity())
    }

    override suspend fun getAllActive(): List<UploaderItem> =
        dao.getAllActive().mapNotNull { entity ->
            val state: UploaderItemState? = entity.state.toStateOrNull()
            if (state == null) {
                dao.park(entity.id, "undecodable state='${entity.state}'")
                logE { "Outbox: parked ${entity.type}/${entity.id} — undecodable state" }
                null
            } else {
                entity.toRecord(state)
            }
        }

    override suspend fun getById(id: String): UploaderItem? =
        dao.getById(id)?.let { entity ->
            // The settle path's lookup: undecodable state renders conservatively as PARKED (the
            // caller's park/delete by id still lands on the right row).
            entity.toRecord(entity.state.toStateOrNull() ?: UploaderItemState.PARKED)
        }

    override suspend fun recordFailure(
        id: String,
        attempts: Int,
        nextRunAtEpochMillis: Long,
        lastError: String?,
        expectedLeaseUntilEpochMillis: Long?,
    ): Boolean =
        dao.recordFailure(id, attempts, nextRunAtEpochMillis, lastError, expectedLeaseUntilEpochMillis) > 0

    override suspend fun markInFlight(id: String, leaseUntilEpochMillis: Long) {
        dao.markInFlight(id, leaseUntilEpochMillis)
    }

    override suspend fun park(id: String, lastError: String?) {
        dao.park(id, lastError)
    }

    override suspend fun deleteById(id: String) {
        dao.deleteById(id)
    }

    override suspend fun deleteByTag(tag: String) {
        dao.deleteByTag(tag)
    }

    override suspend fun clearAll() {
        dao.deleteAll()
    }

    override fun observeByType(type: String): Flow<List<UploaderItem>> =
        dao.observeByType(type).map { entities ->
            // Pure mapping (no side effects from a Flow) — undecodable state renders as a
            // conservative PARKED item; the next drain pass parks it for real.
            entities.map { entity -> entity.toRecord(entity.state.toStateOrNull() ?: UploaderItemState.PARKED) }
        }

    private fun UploaderItem.toEntity(): OutboxEntity = OutboxEntity(
        id = id,
        type = type,
        payload = payload,
        schemaVersion = schemaVersion,
        uniqueKey = uniqueKey,
        orderingKey = orderingKey,
        tag = tag,
        state = state.name,
        attempts = attempts,
        nextRunAtEpochMillis = nextRunAtEpochMillis,
        createdAtEpochMillis = createdAtEpochMillis,
        lastError = lastError,
        leaseUntilEpochMillis = leaseUntilEpochMillis,
    )

    private fun OutboxEntity.toRecord(decodedState: UploaderItemState): UploaderItem = UploaderItem(
        id = id,
        type = type,
        payload = payload,
        schemaVersion = schemaVersion,
        uniqueKey = uniqueKey,
        orderingKey = orderingKey,
        tag = tag,
        state = decodedState,
        attempts = attempts,
        nextRunAtEpochMillis = nextRunAtEpochMillis,
        createdAtEpochMillis = createdAtEpochMillis,
        lastError = lastError,
        leaseUntilEpochMillis = leaseUntilEpochMillis,
    )

    private fun String.toStateOrNull(): UploaderItemState? =
        UploaderItemState.entries.firstOrNull { it.name == this }

    private companion object {
        /** Room's `@Insert(IGNORE)` return value for a row skipped due to an index conflict. */
        const val IGNORED_ROW_ID = -1L
    }
}
