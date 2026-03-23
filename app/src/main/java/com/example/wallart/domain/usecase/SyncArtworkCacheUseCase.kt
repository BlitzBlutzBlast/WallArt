package com.example.wallart.domain.usecase

import com.example.wallart.data.repository.ArtRepository
import javax.inject.Inject

class SyncArtworkCacheUseCase @Inject constructor(
    private val repository: ArtRepository,
) {
    /** Returns true when the local cache has fewer than the minimum required artworks. */
    suspend fun needsSync(): Boolean = repository.count() < MIN_CACHE_SIZE

    /** Fetches and caches artworks from all configured sources. */
    suspend operator fun invoke() {
        repository.syncAic(page = (1..20).random())
    }

    companion object {
        const val MIN_CACHE_SIZE = 25
    }
}
