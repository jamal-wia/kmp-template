package com.example.template.core.outbox.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One queued outbox item — an outgoing side effect (REST call, socket frame, SDK call…) the
 * app owes the outside world and must eventually deliver. The row is the source of truth: it is
 * inserted (ideally in the same Room transaction as the domain write it accompanies), survives
 * process death, and is deleted only after the effect's handler confirms success.
 *
 * The engine finds the handler by [type], decodes [payload] with the handler's serializer
 * (checked against [schemaVersion]), and executes it under the row's retry state. The entity
 * itself is transport-agnostic — everything effect-specific lives in the payload and the handler.
 *
 * Column notes:
 * - [id] is a client-generated UUID. It doubles as the idempotency key a handler may forward to
 *   the server (`Idempotency-Key`) so an at-least-once replay can be deduplicated server-side.
 * - ([type], [uniqueKey]) carries a **unique index**. SQLite treats NULLs as distinct, so rows
 *   without a unique key are unlimited; rows with one are deduplicated per type at insert time —
 *   `OnConflictStrategy.IGNORE` = keep the queued effect, `REPLACE` = supersede it.
 * - [orderingKey] groups rows into a strict-FIFO channel (e.g. one conversation). The engine
 *   runs only the oldest pending row per channel; a `null` key means the row is independent.
 * - [attempts] / [nextRunAtEpochMillis] persist the retry state, so a backoff or give-up budget
 *   survives process restarts (unlike the in-memory counters of the hand-rolled outboxes).
 * - [leaseUntilEpochMillis] is meaningful only for `IN_FLIGHT` rows: when the detached executor's
 *   claim expires and the row becomes attempt-eligible again. `0` otherwise.
 * - [tag] is the opaque `UploaderItem.tag` tag (app-owned; [com.example.template.core.outbox.OutboxTags]) — the app's
 *   bulk-delete key, never interpreted by the library. [state] stores the
 *   `UploaderItemState` name.
 */
@Entity(
    tableName = "outbox",
    indices = [
        Index(value = ["type", "unique_key"], unique = true),
        Index(value = ["state", "next_run_at_epoch_millis"]),
    ],
)
data class OutboxEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "type")
    val type: String,
    @ColumnInfo(name = "payload")
    val payload: String,
    @ColumnInfo(name = "schema_version")
    val schemaVersion: Int,
    @ColumnInfo(name = "unique_key")
    val uniqueKey: String?,
    @ColumnInfo(name = "ordering_key")
    val orderingKey: String?,
    @ColumnInfo(name = "tag")
    val tag: String?,
    @ColumnInfo(name = "state")
    val state: String,
    @ColumnInfo(name = "attempts")
    val attempts: Int,
    @ColumnInfo(name = "next_run_at_epoch_millis")
    val nextRunAtEpochMillis: Long,
    @ColumnInfo(name = "created_at_epoch_millis")
    val createdAtEpochMillis: Long,
    @ColumnInfo(name = "last_error")
    val lastError: String?,
    @ColumnInfo(name = "lease_until_epoch_millis", defaultValue = "0")
    val leaseUntilEpochMillis: Long = 0L,
)
