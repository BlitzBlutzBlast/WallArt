package com.example.wallart.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.wallart.data.repository.ArtRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class ArtSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val artRepository: ArtRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            // Fetch a random page of AIC artworks to keep the cache fresh and varied
            artRepository.syncAic(page = (1..50).random())
            // Evict stale entries so the DB doesn't grow unbounded
            artRepository.evictStaleCache()
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val WORK_NAME = "art_periodic_sync"

        /**
         * Enqueues a periodic sync (every 8 hours, only on Wi-Fi / unmetered network).
         * Safe to call multiple times — [ExistingPeriodicWorkPolicy.KEEP] ensures only one
         * instance is ever queued.
         */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ArtSyncWorker>(8, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .build()
                )
                .build()

            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
