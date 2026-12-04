package com.example.template.core.outbox.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Storage operations for the `outbox` queue. The DAO is deliberately mechanical — all
 * policy (which row runs next, backoff math, give-up, scope wiping on logout) lives in the engine;
 * here are only the primitives it composes.
 *
 * Dedup semantics ride the unique index on (`type`, `unique_key`): [insertKeep] keeps an already
 * PENDING row with the same key (returns -1) but supersedes a PARKED one (a fresh enqueue revives
 * a dead key — the `UploaderStore` contract); [insertReplace] supersedes any state. Rows with a
 * `null` unique key never conflict (SQLite treats NULLs as distinct).
 *
 * FIFO order is the implicit `rowid` (insertion order): timestamps have millisecond resolution
 * and the `id` is a random UUID, so neither can order same-millisecond enqueues correctly.
 */
@Dao
interface OutboxDao {

    /**
     * Insert honoring KEEP conflict policy: an existing PENDING or IN_FLIGHT (`type`,
     * `unique_key`) row wins; a PARKED conflict is removed first so the fresh enqueue revives
     * the key.
     */
    @Transaction
    suspend fun insertKeep(entity: OutboxEntity): Long {
        val key: String? = entity.uniqueKey
        if (key != null) deleteParkedConflict(entity.type, key)
        return insertIgnoring(entity)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoring(entity: OutboxEntity): Long

    /** Insert honoring REPLACE conflict policy — the new row supersedes the queued one. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReplace(entity: OutboxEntity)

    @Query("DELETE FROM outbox WHERE type = :type AND unique_key = :uniqueKey AND state = 'PARKED'")
    suspend fun deleteParkedConflict(type: String, uniqueKey: String)

    /**
     * Every PENDING and IN_FLIGHT row in insertion order. The engine derives the runnable set
     * from this (per [OutboxEntity.orderingKey] heads, `next_run_at` / lease gating); the queue
     * is small by design, so loading it whole is cheaper than encoding the head-selection in SQL.
     */
    @Query("SELECT * FROM outbox WHERE state IN ('PENDING', 'IN_FLIGHT') ORDER BY rowid ASC")
    suspend fun getAllActive(): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE id = :id")
    suspend fun getById(id: String): OutboxEntity?

    /**
     * Persist a failed attempt: bump the counter, schedule the next try, and return the row to
     * PENDING with the lease cleared — a settled-as-failed IN_FLIGHT row re-enters rotation here.
     * A non-null [expectedLeaseUntil] makes the write conditional on the current lease (the
     * settle path's stale-report guard). @return affected row count (0 = absent or guard failed).
     */
    @Query(
        "UPDATE outbox SET state = 'PENDING', attempts = :attempts, " +
                "next_run_at_epoch_millis = :nextRunAtEpochMillis, last_error = :lastError, " +
                "lease_until_epoch_millis = 0 " +
                "WHERE id = :id AND " +
                "(:expectedLeaseUntil IS NULL OR lease_until_epoch_millis = :expectedLeaseUntil)",
    )
    suspend fun recordFailure(
        id: String,
        attempts: Int,
        nextRunAtEpochMillis: Long,
        lastError: String?,
        expectedLeaseUntil: Long?,
    ): Int

    /** Hand the row to a detached executor: IN_FLIGHT under a lease expiring at [leaseUntilEpochMillis]. */
    @Query(
        "UPDATE outbox SET state = 'IN_FLIGHT', lease_until_epoch_millis = :leaseUntilEpochMillis " +
                "WHERE id = :id",
    )
    suspend fun markInFlight(id: String, leaseUntilEpochMillis: Long)

    /** Take the row out of rotation without deleting it (give-up / undecodable payload). */
    @Query(
        "UPDATE outbox SET state = 'PARKED', last_error = :lastError, " +
                "lease_until_epoch_millis = 0 WHERE id = :id",
    )
    suspend fun park(id: String, lastError: String?)

    /** Confirmed success (or a deliberate drop) — the effect is no longer owed. */
    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun deleteById(id: String)

    /** Bulk delete by the opaque tag — the app's `"session"` logout wipe. */
    @Query("DELETE FROM outbox WHERE tag = :tag")
    suspend fun deleteByTag(tag: String)

    /** Every row, whatever its state or tag — kmptoolkit-uploader's `UploaderStore.clearAll`. */
    @Query("DELETE FROM outbox")
    suspend fun deleteAll()

    /**
     * Live view of the queue for one effect type (any state), in insertion order — lets a
     * feature bind UI state ("report not sent yet") straight to the queue.
     */
    @Query("SELECT * FROM outbox WHERE type = :type ORDER BY rowid ASC")
    fun observeByType(type: String): Flow<List<OutboxEntity>>

    /** Total rows still owed (PENDING or PARKED) — observability / tests. */
    @Query("SELECT COUNT(*) FROM outbox")
    suspend fun count(): Int
}
