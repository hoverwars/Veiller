package com.veiller.app.data.remote

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/** Endpoints /api/circles: círculos, miembros e invitaciones. */
interface CirclesApi {
    @GET("circles/own")
    suspend fun own(): CircleDto

    @GET("circles/{id}")
    suspend fun circle(@Path("id") id: String): CircleDto

    @POST("circles/{id}/invite-code")
    suspend fun generateInviteCode(@Path("id") id: String): InviteCodeDto

    @GET("circles/by-code/{code}")
    suspend fun preview(@Path("code") code: String): CirclePreviewDto

    @POST("circles/join-requests")
    suspend fun requestToJoin(@Body body: JoinRequestBody)

    @POST("circles/{id}/requests/{requestId}/approve")
    suspend fun approve(@Path("id") id: String, @Path("requestId") requestId: String)

    @POST("circles/{id}/requests/{requestId}/reject")
    suspend fun reject(@Path("id") id: String, @Path("requestId") requestId: String)

    @DELETE("circles/{id}/members/{userId}")
    suspend fun removeMember(@Path("id") id: String, @Path("userId") userId: String)
}

@Serializable
data class CircleMemberDto(
    val userId: String,
    val fullName: String,
    val role: String,
    val relation: String? = null,
    val isSponsor: Boolean = false,
    val phone: String? = null,
    val staysAfterGrace: Boolean? = null,
)

@Serializable
data class JoinRequestDto(val id: String, val fullName: String)

@Serializable
data class CircleDto(
    val id: String,
    val owner: CircleMemberDto,
    val ownerAge: Int? = null,
    val plan: String,
    val members: List<CircleMemberDto>,
    val pendingRequests: List<JoinRequestDto>,
    val planGraceUntil: String? = null,
)

@Serializable
data class InviteCodeDto(val code: String, val expiresAt: String)

@Serializable
data class CirclePreviewDto(
    val code: String,
    val ownerName: String,
    val ownerAge: Int? = null,
    val adminName: String? = null,
    val plan: String,
    val caregiverCount: Int,
)

@Serializable
data class JoinRequestBody(val code: String)
