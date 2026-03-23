package com.example.wallart.domain.model

data class Artwork(
    val id: String,
    val title: String,
    val artist: String,
    val year: String,
    val imageUrl: String,
    val source: String,
    val attribution: String = "",
)
