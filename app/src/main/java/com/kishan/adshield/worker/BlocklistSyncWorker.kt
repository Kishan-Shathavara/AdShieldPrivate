package com.kishan.adshield.worker

import android.content.Context
import android.util.Log
import androidx.work.*
import com.kishan.adshield.data.BlocklistManager
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class BlocklistSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            BlocklistManager.initialize(applicationContext)
            val report = BlocklistManager.syncAllRemoteHostsDetailed(applicationContext)
            if (report.failed > 0) {
                Log.w(TAG, "Blocklist sync partial failure: ${report.succeeded} ok, ${report.failed} failed")
            }
            // Also check for new GitHub releases if enabled and token is built in.
            if (com.kishan.adshield.util.AdShieldPreferences.isAutoUpdateCheckEnabled(applicationContext) &&
                com.kishan.adshield.util.UpdateChecker.hasToken()
            ) {
                try {
                    com.kishan.adshield.util.UpdateChecker.checkLatestRelease(
                        context = applicationContext,
                        notifyIfNew = true
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Background update check failed: ${e.message}")
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Blocklist sync worker failed, scheduling retry: ${e.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "BlocklistSyncWorker"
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
