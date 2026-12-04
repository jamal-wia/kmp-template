package com.example.template.feature.sample.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The cached item. A feature owns its entities and DAOs; the app's `AppDatabase` lists them, because
 * Room needs every table of one database in one `@Database`.
 */
@Entity(tableName = "sample_items")
data class SampleItemEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "description")
    val description: String,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean,
    /** Keeps the server's order: rows are listed by it. */
    @ColumnInfo(name = "position")
    val position: Int,
)
