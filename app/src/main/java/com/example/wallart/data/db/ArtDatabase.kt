package com.example.wallart.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ArtworkEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class ArtDatabase : RoomDatabase() {
    abstract fun artworkDao(): ArtworkDao
}
