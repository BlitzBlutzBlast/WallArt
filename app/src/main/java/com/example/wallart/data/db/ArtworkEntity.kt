package com.example.wallart.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.wallart.domain.model.Artwork

@Entity(tableName = "artworks")
data class ArtworkEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val year: String,
    val imageUrl: String,
    val source: String,
    val attribution: String,
    val cachedAt: Long = System.currentTimeMillis(),
)

fun ArtworkEntity.toDomain() = Artwork(
    id = id,
    title = title,
    artist = artist,
    year = year,
    imageUrl = imageUrl,
    source = source,
    attribution = attribution,
)
