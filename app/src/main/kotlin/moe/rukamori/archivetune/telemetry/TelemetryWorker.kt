package moe.rukamori.archivetune.telemetry

import android.content.Context
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.NetworkType
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Constraints
import androidx.hilt.work.HiltWorker
import dagger.hilt.android.EntryPoint
import dagger.hilt.android.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Assisted
import java.util.concurrent.TimeUnit

@InstallIn(SingletonComponent::class)
@EntryPoint
interface TelemetryEntryPoint {
    fun telemetryRepository(): TelemetryRepository
}

@HiltWorker
class TelemetryWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: TelemetryRepository,
) : CoroutineWorker(context, params) {

    companion object {
        const val WORK_NAME = "TelemetryUploadWork"
        const val TAG = "TelemetryUpload"
        const val MIN_INTERVAL_MINUTES = 30
        const val MAX_BACKOFF_MINUTES = 60
    }

    override suspend fun doWork(): Result {
        val enabled = repository.consentCheck()
        if (!enabled) return Result.success()

        val pending = repository.pendingCount()
        if (pending == 0) return Result.success()

        val success = repository.uploadPending()
        
        if (success) {
            return Result.success()
        } else {
            val retryCount = inputData.getInt("retry_count", 0)
            if (retryCount >= 3) {
                return Result.failure()
            }
            return Result.retry()
        }
    }

    companion object {
        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val work = PeriodicWorkRequest.Builder(TelemetryWorker::class.java, MIN_INTERVAL_MINUTES, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
                .addTag(TAG)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                work,
            )
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        }

        fun enqueueImmediate(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val work = androidx.work.OneTimeWorkRequest.Builder(TelemetryWorker::class.java)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
                .addTag(TAG)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                work,
            )
        }
    }
}
