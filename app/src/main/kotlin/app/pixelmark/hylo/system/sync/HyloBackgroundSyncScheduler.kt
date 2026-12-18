package app.pixelmark.hylo.system.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Schedules or cancels [HyloBackgroundSyncWorker] as a unique periodic WorkManager job
 * (15-minute minimum interval, `NetworkType.CONNECTED` constraint).
 */
object HyloBackgroundSyncScheduler {
    const val UNIQUE_WORK_NAME: String = "hylo_background_sync"
    val PERIODIC_INTERVAL_MILLIS: Long = PeriodicWorkRequest.MIN_PERIODIC_INTERVAL_MILLIS

    fun reconcile(context: Context, enabled: Boolean) {
        if (enabled) enqueue(context) else cancel(context)
    }

    fun enqueue(context: Context) {
        val request = PeriodicWorkRequestBuilder<HyloBackgroundSyncWorker>(
            PeriodicWorkRequest.MIN_PERIODIC_INTERVAL_MILLIS,
            TimeUnit.MILLISECONDS,
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
