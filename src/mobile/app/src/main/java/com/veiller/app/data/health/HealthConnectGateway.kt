package com.veiller.app.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.aggregate.AggregationResultGroupedByDuration
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import kotlin.reflect.KClass

/**
 * Envoltorio delgado de [HealthConnectClient]. No decide nada: el repositorio
 * interpreta los resultados y maneja los errores.
 */
class HealthConnectGateway(context: Context) {
    private val appContext = context.applicationContext

    // Solo se crea cuando ya se comprobó que Health Connect está disponible.
    private val client: HealthConnectClient by lazy { HealthConnectClient.getOrCreate(appContext) }

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(appContext)

    suspend fun grantedPermissions(): Set<String> = client.permissionController.getGrantedPermissions()

    /** Los registros más recientes primero, hasta [HealthConfig.LATEST_RECORDS_PAGE_SIZE]. */
    suspend fun <T : Record> latestRecords(type: KClass<T>, start: Instant, end: Instant): List<T> =
        client.readRecords(
            ReadRecordsRequest(
                recordType = type,
                timeRangeFilter = TimeRangeFilter.between(start, end),
                ascendingOrder = false,
                pageSize = HealthConfig.LATEST_RECORDS_PAGE_SIZE,
            ),
        ).records

    suspend fun stepsTotal(start: Instant, end: Instant): AggregationResult =
        client.aggregate(
            AggregateRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(start, end),
            ),
        )

    /** Todos los registros de [start]..[end] en orden cronológico, página a página. */
    suspend fun <T : Record> recordsBetween(type: KClass<T>, start: Instant, end: Instant): List<T> {
        val all = mutableListOf<T>()
        var token: String? = null
        var pages = 0
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = type,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    ascendingOrder = true,
                    pageSize = SYNC_PAGE_SIZE,
                    pageToken = token,
                ),
            )
            all += response.records
            token = response.pageToken
        } while (token != null && ++pages < MAX_PAGES)
        return all
    }

    /** Pasos por hora UTC (Health Connect ya deduplica entre apps). [start] debe estar alineado a una hora. */
    suspend fun stepsByHour(start: Instant, end: Instant): List<AggregationResultGroupedByDuration> =
        client.aggregateGroupByDuration(
            AggregateGroupByDurationRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(start, end),
                timeRangeSlicer = Duration.ofHours(1),
            ),
        )

    /** Si este teléfono permite leer Health Connect con la app cerrada. */
    fun backgroundReadSupported(): Boolean = try {
        HealthConnectClient.getSdkStatus(appContext) == HealthConnectClient.SDK_AVAILABLE &&
            client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    } catch (_: Exception) {
        false
    }

    private companion object {
        const val SYNC_PAGE_SIZE = 1000
        const val MAX_PAGES = 30
    }
}
