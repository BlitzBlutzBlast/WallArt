package com.example.wallart.domain.usecase

import com.example.wallart.data.repository.ArtRepository
import com.example.wallart.domain.model.Artwork
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetNextArtworkUseCase @Inject constructor(
    private val repository: ArtRepository,
) {
    /** Returns a shuffled, continuously-updating stream of all cached artworks. */
    fun artworkFlow(): Flow<List<Artwork>> = repository.artworkStream()
}
