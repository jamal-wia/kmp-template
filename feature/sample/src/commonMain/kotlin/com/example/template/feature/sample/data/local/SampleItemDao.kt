package com.example.template.feature.sample.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface SampleItemDao {

    @Query("SELECT * FROM sample_items ORDER BY position ASC")
    fun observeAll(): Flow<List<SampleItemEntity>>

    @Query("SELECT * FROM sample_items WHERE id = :id")
    fun observeById(id: String): Flow<SampleItemEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<SampleItemEntity>)

    @Query("UPDATE sample_items SET is_favorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean)

    @Query("DELETE FROM sample_items")
    suspend fun deleteAll()

    /** The whole cache replaced at once, so an observer never sees it half-written. */
    @Transaction
    suspend fun replaceAll(items: List<SampleItemEntity>) {
        deleteAll()
        insertAll(items)
    }
}
