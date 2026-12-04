package com.example.template.core.outbox

import androidx.room.RoomDatabase
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import io.github.jamal_wia.kmptoolkit.uploader.spi.TransactionRunner

/**
 * kmptoolkit-uploader's [TransactionRunner] over a Room writer connection: a domain write and the
 * outbox row it owes commit or roll back together — the transactional-outbox guarantee. Suspending DAO
 * calls inside the block join the transaction through the coroutine context (Room 2.7+). The outbox
 * table must live in that same database.
 */
class RoomTransactionRunner(private val database: RoomDatabase) : TransactionRunner {

    override suspend fun <R> inTransaction(block: suspend () -> R): R =
        database.useWriterConnection { transactor -> transactor.immediateTransaction { block() } }
}
