package com.example.template.database

import androidx.room.migration.Migration

/**
 * Every migration of [AppDatabase], oldest first. A schema change without one loses users' data: the
 * builder falls back to a destructive rebuild only when no path exists.
 *
 * Write each as `Migration(from, to) { connection -> connection.execSQL("...") }` against the committed
 * schema JSON of `from` under `app/schemas/`.
 */
val AppDatabaseMigrations: List<Migration> = emptyList()
