package com.veiller.app.data.remote

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

/** Suscripción del círculo (el pago es simulado: no hay medio de pago real). */
interface PlanApi {
    @POST("circles/{id}/plan/subscribe")
    suspend fun subscribe(@Path("id") circleId: String, @Body body: PurchaseBody): PlanChangeDto

    @POST("circles/{id}/plan/cancel")
    suspend fun cancel(@Path("id") circleId: String): PlanChangeDto

    @POST("circles/{id}/plan/take-over")
    suspend fun takeOver(@Path("id") circleId: String, @Body body: PurchaseBody): PlanChangeDto

    @PUT("circles/{id}/plan/keep-members")
    suspend fun keepMembers(@Path("id") circleId: String, @Body body: KeepMembersBody)
}

@Serializable
data class PurchaseBody(val purchaseToken: String)

@Serializable
data class KeepMembersBody(val userIds: List<String>)

@Serializable
data class PlanChangeDto(val circleId: String = "", val plan: String = "", val graceUntil: String? = null)
