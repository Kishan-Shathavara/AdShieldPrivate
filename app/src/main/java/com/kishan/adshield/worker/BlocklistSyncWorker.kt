package com.kishan.adshield.worker

import android.content.Context
import androidx.work.*
import com.kishan.adshield.data.BlocklistManager
import java.util.concurrent.TimeUnit

class BlocklistSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            BlocklistManager.initialize(applicationContext)
            BlocklistManager.syncAllRemoteHosts(applicationContext)
            // Also check for new GitHub releases if enabled and token is built in.
            if (com.kishan.adshield.util.AdShieldPreferences.isAutoUpdateCheckEnabled(applicationContext) &&
                com.kishan.adshield.util.UpdateChecker.hasToken()
            ) {
                try {
                    com.kishan.adshield.util.UpdateChecker.checkLatestRelease(
                        context = applicationContext,
                        notifyIfNew = true
                    )
                } catch (_: Exception) {}
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_WORK_TAG = "AdShield_12Hour_Host_Sync"

        fun schedule12HourSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncRequest = PeriodicWorkRequestBuilder<BlocklistSyncWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_TAG,
                ExistingPeriodicWorkPolicy.KEEP,
                syncRequest
            )
        }

        fun runImmediateSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val immediateRequest = OneTimeWorkRequestBuilder<BlocklistSyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueue(immediateRequest)
        }
    }
}
