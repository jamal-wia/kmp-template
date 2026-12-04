package com.example.template.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import com.example.template.core.outbox.data.OutboxDao
import com.example.template.core.outbox.data.OutboxEntity
import com.example.template.feature.sample.data.local.SampleItemDao // feature:sample-feature:line
import com.example.template.feature.sample.data.local.SampleItemEntity // feature:sample-feature:line

/**
 * The app's one Room database. It lives in the app module because it lists every feature's entities;
 * the entities and DAOs themselves belong to their features.
 *
 * Adding a table: the entity and DAO in the feature, the entity here, a `version` bump, a migration in
 * [AppDatabaseMigrations], and the generated schema under `app/schemas/` committed.
 *
 * The outbox table must stay in this database: `RoomTransactionRunner` commits a domain write and the
 * outbox row it owes in one transaction, which only works inside one database.
 */
@ConstructedBy(AppDatabaseConstructor::class)
@Database(
    entities = [
        OutboxEntity::class,
        SampleItemEntity::class, // feature:sample-feature:line
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun outboxDao(): OutboxDao
    abstract fun sampleItemDao(): SampleItemDao // feature:sample-feature:line
}

// Room's KSP processor generates the actual object on each platform.
@Suppress("NO_ACTUAL_FOR_EXPECT", "KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
