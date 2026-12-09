package com.veiller.app.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.veiller.app.VeillerApplication
import java.util.concurrent.TimeUnit

/** Envío periódico de Health Connect (cada ~15 min) en el teléfono del adulto mayor. */
class HealthSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as VeillerApplication).container
        return when (container.healthSyncEngine.run()) {
            is SyncOutcome.Sent, is SyncOutcome.Skipped, is SyncOutcome.Failed -> Result.success()
            SyncOutcome.Retry -> Result.retry()
        }
    }
}

class HealthSyncScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context.applicationContext)
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Idempotente: si ya está programado no se reinicia. */
    fun schedule() {
        val request = PeriodicWorkRequestBuilder<HealthSyncWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
            .setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Un envío inmediato (al abrir la pantalla o con "Actualizar"). */
    fun syncNow() {
        val request = OneTimeWorkRequestBuilder<HealthSyncWorker>().setConstraints(network).build()
        workManager.enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    fun cancel() {
        workManager.cancelUniqueWork(PERIODIC)
        workManager.cancelUniqueWork(NOW)
    }

    private companion object {
        const val PERIODIC = "health-sync"
        const val NOW = "health-sync-now"
        const val PERIOD_MINUTES = 15L
    }
}
