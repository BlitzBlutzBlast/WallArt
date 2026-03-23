package com.example.wallart.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtworkDao {

    /** Observe all artworks, ordered randomly each time the table changes. */
    @Query("SELECT * FROM artworks ORDER BY RANDOM()")
    fun observeAll(): Flow<List<ArtworkEntity>>

    /** Count rows synchronously (used to decide whether a sync is needed). */
    @Query("SELECT COUNT(*) FROM artworks")
    suspend fun count(): Int

    /** Upsert — keeps existing rows fresh and adds new ones. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(artworks: List<ArtworkEntity>)

    /** Remove entries older than [thresholdMs] to keep the cache from growing unbounded. */
    @Query("DELETE FROM artworks WHERE cachedAt < :thresholdMs")
    suspend fun deleteOlderThan(thresholdMs: Long)
}
