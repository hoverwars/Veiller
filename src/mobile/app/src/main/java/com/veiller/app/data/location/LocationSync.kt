package com.veiller.app.data.location

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.veiller.app.VeillerApplication
import com.veiller.app.data.remote.LocationApi
import com.veiller.app.data.remote.LocationPointBody
import com.veiller.app.data.remote.UploadLocationBody
import retrofit2.HttpException
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Lee la posición y la envía al servidor. */
class LocationSyncEngine(private val gateway: LocationGateway, private val api: LocationApi) {
    enum class Outcome { SENT, NO_PERMISSION, NO_POSITION, RETRY, REJECTED }

    suspend fun run(): Outcome {
        val position = if (!gateway.hasForegroundPermission) return Outcome.NO_PERMISSION else gateway.current() ?: return Outcome.NO_POSITION
        return try {
            api.upload(UploadLocationBody(listOf(LocationPointBody(Instant.now().toString(), position.latitude, position.longitude, position.accuracyMeters))))
            Outcome.SENT
        } catch (e: HttpException) {
            // 403: consentimiento retirado, no tiene sentido reintentar. 5xx/429: se reintenta.
            if (e.code() in 400..499 && e.code() != 429) Outcome.REJECTED else Outcome.RETRY
        } catch (_: IOException) {
            Outcome.RETRY
        }
    }
}

/** Envío periódico de la ubicación (cada ~15 min) en el teléfono del adulto mayor. */
class LocationSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as VeillerApplication).container
        return if (container.locationSyncEngine.run() == LocationSyncEngine.Outcome.RETRY) Result.retry() else Result.success()
    }
}

class LocationSyncScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    fun schedule() {
        val request = PeriodicWorkRequestBuilder<LocationSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork("location-sync", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancel() = workManager.cancelUniqueWork("location-sync")
}
