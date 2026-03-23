package com.example.wallart.data.repository

import android.util.Log
import com.example.wallart.data.api.AicApi
import com.example.wallart.data.api.MetMuseumApi
import com.example.wallart.data.db.ArtworkDao
import com.example.wallart.data.db.ArtworkEntity
import com.example.wallart.data.db.toDomain
import com.example.wallart.domain.model.Artwork
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArtRepository @Inject constructor(
    private val aicApi: AicApi,
    private val metApi: MetMuseumApi,
    private val dao: ArtworkDao,
) {
    companion object {
        private const val TAG = "ArtRepository"

        /** Base IIIF URL for AIC images — {imageId} is filled at query time. */
        private const val AIC_IMAGE_BASE = "https://www.artic.edu/iiif/2"

        /** ~1686px wide — loads fast on most Fire TV hardware. Swap for 3000 for 4K. */
        private const val AIC_IMAGE_SIZE = "1686,"

        /** Evict cache entries older than 7 days. */
        private val CACHE_TTL_MS = TimeUnit.DAYS.toMillis(7)
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Returns a continuously-updated, shuffled stream of domain [Artwork]s.
     * The Room Flow re-emits whenever the table changes, so the ViewModel
     * always sees fresh data after a background sync.
     */
    fun artworkStream(): Flow<List<Artwork>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun count(): Int = dao.count()

    // ── Sync: Art Institute of Chicago ────────────────────────────────────────

    /**
     * Fetches one page of public-domain artworks from AIC and upserts them
     * into the local Room cache.
     */
    suspend fun syncAic(page: Int = 1) {
        try {
            val response = aicApi.getArtworks(page = page)
            val entities = response.data
                .filter { !it.imageId.isNullOrBlank() }
                .map { dto ->
                    ArtworkEntity(
                        id = "aic_${dto.id}",
                        title = dto.title?.trim().orEmpty().ifEmpty { "Untitled" },
                        artist = dto.artistDisplay
                            ?.lines()
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                            .ifEmpty { "Unknown Artist" },
                        year = dto.dateDisplay?.trim().orEmpty(),
                        imageUrl = "$AIC_IMAGE_BASE/${dto.imageId}/full/$AIC_IMAGE_SIZE/0/default.jpg",
                        source = "Art Institute of Chicago",
                        attribution = "© Art Institute of Chicago. Public domain.",
                    )
                }
            if (entities.isNotEmpty()) {
                dao.insertAll(entities)
                Log.d(TAG, "AIC sync: inserted ${entities.size} artworks (page $page)")
            }
        } catch (e: Exception) {
            Log.e(TAG, "AIC sync failed on page $page", e)
        }
    }

    // ── Sync: Metropolitan Museum of Art ──────────────────────────────────────

    /**
     * Fetches a batch of public-domain objects from the Met and upserts them.
     * Note: this is a two-step API (IDs first, then detail per object), so
     * [batchSize] controls how many individual detail requests are made.
     */
    suspend fun syncMet(batchSize: Int = 20) {
        try {
            val ids = metApi.getObjects().objectIDs ?: return
            val sample = ids.shuffled().take(batchSize)
            val entities = sample.mapNotNull { id ->
                try {
                    val detail = metApi.getObject(id)
                    val imageUrl = detail.primaryImage?.takeIf { it.isNotBlank() }
                        ?: detail.primaryImageSmall?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    ArtworkEntity(
                        id = "met_$id",
                        title = detail.title?.trim().orEmpty().ifEmpty { "Untitled" },
                        artist = detail.artistDisplayName?.trim().orEmpty().ifEmpty { "Unknown Artist" },
                        year = detail.objectDate?.trim().orEmpty(),
                        imageUrl = imageUrl,
                        source = "The Metropolitan Museum of Art",
                        attribution = "© The Metropolitan Museum of Art. Public domain.",
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Met detail fetch failed for id=$id", e)
                    null
                }
            }
            if (entities.isNotEmpty()) {
                dao.insertAll(entities)
                Log.d(TAG, "Met sync: inserted ${entities.size} artworks")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Met sync failed", e)
        }
    }

    // ── Cache maintenance ─────────────────────────────────────────────────────

    suspend fun evictStaleCache() {
        val threshold = System.currentTimeMillis() - CACHE_TTL_MS
        dao.deleteOlderThan(threshold)
    }
}
