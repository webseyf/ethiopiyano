package com.ethiopiyano.research.sync

import android.content.Context
import androidx.work.*
import com.ethiopiyano.research.EthiopiyanoApp
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? EthiopiyanoApp ?: return Result.failure()
        val session = app.container.preferences.getSession()
        if (!session.isLoggedIn) return Result.success()

        val result = app.container.repository.syncNow()
        return if (result.isSuccess) {
            Result.success()
        } else {
            if (runAttemptCount < 4) Result.retry() else Result.failure()
        }
    }
}

object SyncScheduler {
    private const val PERIODIC_SYNC_WORK = "ethiopiyano_periodic_sync"
    private const val ONE_TIME_SYNC_WORK = "ethiopiyano_one_time_sync"

    fun schedulePeriodic(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_SYNC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun triggerImmediateWhenConnected(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            ONE_TIME_SYNC_WORK,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelPeriodic(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_SYNC_WORK)
    }
}

