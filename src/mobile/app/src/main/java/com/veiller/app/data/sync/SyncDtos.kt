package com.veiller.app.data.sync

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.POST

/** POST /api/health/sync (contrato v2, ver docs/dev/health_sync_api.md). Instantes en ISO-8601 UTC. */
interface HealthSyncApi {
    @POST("health/sync")
    suspend fun sync(@Body body: SyncRequestDto): SyncResponseDto
}

@Serializable
data class SyncRequestDto(
    val schemaVersion: Int,
    val client: SyncClientDto? = null,
    val watchLastSeenAt: String? = null,
    val heartRateRecords: List<HeartRateRecordDto>? = null,
    val stepsHourly: List<StepsHourDto>? = null,
    val sleepSessions: List<SleepSessionDto>? = null,
    val spo2Samples: List<Spo2SampleDto>? = null,
    val bloodPressureSamples: List<BloodPressureDto>? = null,
    val screenTimeDays: List<ScreenTimeDayDto>? = null,
)

@Serializable
data class SyncClientDto(val appVersion: String, val deviceManufacturer: String, val deviceModel: String)

@Serializable
data class HeartRateRecordDto(
    val hcRecordId: String,
    val origin: String,
    val start: String,
    val end: String,
    val samples: List<HeartRateSampleDto>,
)

@Serializable
data class HeartRateSampleDto(val time: String, val bpm: Long)

@Serializable
data class StepsHourDto(val start: String, val end: String, val count: Long)

@Serializable
data class SleepSessionDto(
    val hcRecordId: String,
    val start: String,
    val end: String,
    val zoneOffset: String? = null,
    val origin: String,
    val stages: List<SleepStageDto>,
)

@Serializable
data class SleepStageDto(val start: String, val end: String, val stage: String)

@Serializable
data class Spo2SampleDto(val time: String, val percent: Long)

@Serializable
data class BloodPressureDto(val time: String, val systolic: Long, val diastolic: Long)

@Serializable
data class ScreenTimeDayDto(val date: String, val minutes: Long)

/** Solo se usan los contadores; los rechazados (posición y motivo) se ignoran: el envío es idempotente. */
@Serializable
data class SyncResponseDto(val accepted: SyncAcceptedDto)

@Serializable
data class SyncAcceptedDto(
    val heartRateSamples: Int = 0,
    val stepsHourly: Int = 0,
    val sleepSessions: Int = 0,
    val deleted: Int = 0,
    val spo2Samples: Int = 0,
    val bloodPressureSamples: Int = 0,
    val screenTimeDays: Int = 0,
)
