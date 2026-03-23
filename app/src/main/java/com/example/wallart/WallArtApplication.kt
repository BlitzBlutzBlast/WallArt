package com.example.wallart

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.example.wallart.worker.ArtSyncWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class WallArtApplication : Application(), Configuration.Provider {

    /** Injected by Hilt so WorkManager can create @HiltWorker instances. */
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Schedule the background sync after WorkManager has been initialised via
        // the custom Configuration.Provider above.
        ArtSyncWorker.schedule(this)
    }
}
