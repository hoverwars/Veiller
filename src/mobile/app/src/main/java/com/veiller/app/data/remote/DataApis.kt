package com.veiller.app.data.remote

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** Endpoints /api/patients: lo que ve un cuidador. */
interface PatientsApi {
    @GET("patients")
    suspend fun patients(): List<PatientSummaryDto>

    @GET("patients/{circleId}")
    suspend fun patient(@Path("circleId") circleId: String): PatientSummaryDto

    @GET("patients/{circleId}/history")
    suspend fun history(
        @Path("circleId") circleId: String,
        @Query("range") range: String,
        @Query("tzOffset") tzOffset: String,
    ): PatientHistoryDto
}

interface ConsentsApi {
    @GET("consents")
    suspend fun own(): List<ConsentItemDto>

    @GET("circles/{id}/consents")
    suspend fun ofCircle(@Path("id") circleId: String): List<ConsentItemDto>

    @PUT("consents")
    suspend fun replaceOwn(@Body items: List<ConsentItemDto>): List<ConsentItemDto>
}

interface ElderApi {
    @GET("elder/home")
    suspend fun home(): ElderHomeDto
}

@Serializable
data class PatientSummaryDto(
    val circleId: String,
    val fullName: String,
    val age: Int? = null,
    val plan: String,
    val caregiverCount: Int,
    val heartRateBpm: Int? = null,
    val sleepMinutes: Int? = null,
    val spo2Percent: Int? = null,
    val bloodPressure: String? = null,
    val batteryPercent: Int? = null,
    val lastSyncMinutesAgo: Int = 0,
    val lastSyncAt: String? = null,
    val insights: List<InsightDto> = emptyList(),
)

@Serializable
data class InsightDto(val kind: String, val delta: Int, val unit: String)

@Serializable
data class DataPointDto(val label: String, val value: Float? = null)

@Serializable
data class PatientHistoryDto(val restingHeartRate: List<DataPointDto>, val sleepHours: List<DataPointDto>)

@Serializable
data class ConsentItemDto(val type: String, val granted: Boolean)

@Serializable
data class WatchStatusDto(val connected: Boolean, val batteryPercent: Int? = null)

@Serializable
data class ElderHomeDto(
    val lastSendMinutesAgo: Int? = null,
    val watch: WatchStatusDto,
    val caregivers: List<CircleMemberDto>,
)
