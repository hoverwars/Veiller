package com.veiller.app.data.remote

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** Alertas, reglas y tokens de notificación. */
interface AlertsApi {
    @GET("alerts")
    suspend fun alerts(@Query("status") status: String? = null, @Query("limit") limit: Int = 100): List<AlertDto>

    @GET("circles/{id}/alerts/{alertId}")
    suspend fun alert(@Path("id") circleId: String, @Path("alertId") alertId: String): AlertDto

    @POST("circles/{id}/alerts/{alertId}/seen")
    suspend fun markSeen(@Path("id") circleId: String, @Path("alertId") alertId: String)

    @POST("circles/{id}/alerts/{alertId}/resolve")
    suspend fun resolve(@Path("id") circleId: String, @Path("alertId") alertId: String, @Body body: ResolveBody)

    @GET("circles/{id}/alert-rules")
    suspend fun rules(@Path("id") circleId: String): AlertRulesDto

    @PUT("circles/{id}/alert-rules")
    suspend fun saveRules(@Path("id") circleId: String, @Body body: SaveRulesBody): AlertRulesDto

    @PUT("devices/token")
    suspend fun registerToken(@Body body: DeviceTokenBody)

    @HTTP(method = "DELETE", path = "devices/token", hasBody = true)
    suspend fun removeToken(@Body body: DeviceTokenBody)
}

@Serializable
data class AlertDto(
    val id: String,
    val circleId: String,
    val type: String,
    val status: String,
    val openedAt: String,
    val resolvedAt: String? = null,
    val value: Int? = null,
    val severity: String,
    val resolution: String? = null,
    val resolvedByName: String? = null,
    val patientName: String = "",
    val patientPhone: String? = null,
    val notified: List<String> = emptyList(),
)

@Serializable
data class ResolveBody(val resolution: String)

@Serializable
data class AlertRuleDto(val type: String, val enabled: Boolean, val threshold: Int, val unit: String)

@Serializable
data class AlertRulesDto(val rules: List<AlertRuleDto>)

@Serializable
data class SaveRulesBody(val rules: List<SaveRuleItem>)

@Serializable
data class SaveRuleItem(val type: String, val enabled: Boolean, val threshold: Int)

@Serializable
data class DeviceTokenBody(val token: String, val platform: String = "android")
