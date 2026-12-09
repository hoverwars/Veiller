package com.veiller.app.data.remote

import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

/** Ubicación, zona habitual y aviso de ayuda. */
interface LocationApi {
    @POST("location")
    suspend fun upload(@Body body: UploadLocationBody): UploadLocationResultDto

    /** 204 cuando no hay posición (o el consentimiento está retirado). */
    @GET("patients/{id}/location")
    suspend fun latest(@Path("id") circleId: String): Response<PatientLocationDto>

    @PUT("circles/{id}/zone")
    suspend fun setZone(@Path("id") circleId: String, @Body body: SetZoneBody): ZoneDto

    @DELETE("circles/{id}/zone")
    suspend fun clearZone(@Path("id") circleId: String)

    @POST("elder/alert")
    suspend fun askForHelp(@Body body: AskForHelpBody): AskForHelpResultDto
}

@Serializable
data class LocationPointBody(val time: String, val latitude: Double, val longitude: Double, val accuracyMeters: Int? = null)

@Serializable
data class UploadLocationBody(val readings: List<LocationPointBody>)

@Serializable
data class UploadLocationResultDto(val accepted: Int = 0, val rejected: Int = 0)

@Serializable
data class ZoneDto(val latitude: Double, val longitude: Double, val radiusMeters: Int, val label: String? = null)

@Serializable
data class PatientLocationDto(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int? = null,
    val recordedAt: String,
    val ageMinutes: Int = 0,
    val zone: ZoneDto? = null,
    val insideZone: Boolean? = null,
    val distanceFromZoneMeters: Int? = null,
)

@Serializable
data class SetZoneBody(val latitude: Double, val longitude: Double, val radiusMeters: Int, val label: String? = null)

@Serializable
data class AskForHelpBody(val latitude: Double? = null, val longitude: Double? = null, val accuracyMeters: Int? = null)

@Serializable
data class AskForHelpResultDto(val alertId: String = "", val created: Boolean = true)
