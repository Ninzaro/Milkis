package `in`.saajhakhata.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import `in`.saajhakhata.app.session.SessionManager
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val sessionManager = SessionManager.getInstance(applicationContext)
        val tenantId = sessionManager.getActiveTenantId()

        // If no active tenant or unauthenticated, no sync needed
        if (tenantId.isNullOrBlank() || sessionManager.getAccessToken().isNullOrBlank()) {
            return Result.success()
        }

        val syncEngine = SyncEngine.getInstance(applicationContext)
        val syncResult = syncEngine.sync(tenantId)

        return if (syncResult.isSuccess) {
            Result.success()
        } else {
            val error = syncResult.exceptionOrNull()
            // If run attempt count < 3, retry with backoff, else fail gracefully
            if (runAttemptCount < 3) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }

    companion object {
        const val PERIODIC_WORK_NAME = "saajhakhata_periodic_sync"
        const val EXPEDITED_WORK_NAME = "saajhakhata_expedited_sync"

        /**
         * Enqueues periodic background sync every 15 minutes with CONNECTED constraint (§11).
         */
        fun enqueuePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val periodicRequest = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodicRequest
            )
        }

        /**
         * Enqueues an expedited one-shot sync on user action (e.g. route completion or manual refresh).
         */
        fun enqueueExpedited(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val oneTimeRequest = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                EXPEDITED_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                oneTimeRequest
            )
        }
    }
}
