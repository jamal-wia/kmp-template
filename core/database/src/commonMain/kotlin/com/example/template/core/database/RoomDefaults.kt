package com.example.template.core.database

import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.CoroutineDispatcher

/** The file name of the app's database. Changing it abandons the data in the old file. */
const val APP_DATABASE_FILE_NAME: String = "app.db"

/**
 * What every Room database of the app is built with, on both platforms:
 * - the bundled SQLite driver, so Android and iOS run the same SQLite version and the same SQL
 *   behaves the same;
 * - [ioDispatcher] for queries, injected (`AppDispatchers.io`) rather than `Dispatchers.IO`.
 */
fun <T : RoomDatabase> RoomDatabase.Builder<T>.withAppDefaults(
    ioDispatcher: CoroutineDispatcher,
): RoomDatabase.Builder<T> =
    setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(ioDispatcher)
