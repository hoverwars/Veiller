package com.veiller.app.data.remote

import com.veiller.app.core.model.Circle
import com.veiller.app.core.model.CircleMember
import com.veiller.app.core.model.CirclePreview
import com.veiller.app.core.model.ConsentItem
import com.veiller.app.core.model.DataPoint
import com.veiller.app.core.model.ElderHome
import com.veiller.app.core.model.HealthDataType
import com.veiller.app.core.model.HistoryRange
import com.veiller.app.core.model.InviteCode
import com.veiller.app.core.model.JoinRequest
import com.veiller.app.core.model.MemberRole
import com.veiller.app.core.model.PatientHistory
import com.veiller.app.core.model.PatientSummary
import com.veiller.app.core.model.PlanTier
import com.veiller.app.core.model.WatchStatus
import java.time.OffsetDateTime

// El backend escribe los enums en PascalCase ("DataOwner", "HeartRate").

fun planOf(wire: String): PlanTier = if (wire == "Premium") PlanTier.PREMIUM else PlanTier.FREE

fun memberRoleOf(wire: String): MemberRole = when (wire) {
    "DataOwner" -> MemberRole.DATA_OWNER
    "Admin" -> MemberRole.ADMIN
    else -> MemberRole.CAREGIVER
}

val HealthDataType.wire: String
    get() = when (this) {
        HealthDataType.HEART_RATE -> "HeartRate"
        HealthDataType.LOCATION -> "Location"
        HealthDataType.SLEEP -> "Sleep"
        HealthDataType.SCREEN_TIME -> "ScreenTime"
        HealthDataType.BLOOD_PRESSURE -> "BloodPressure"
        HealthDataType.SPO2 -> "Spo2"
        HealthDataType.ECG -> "Ecg"
        // Solo existen en el teléfono (permisos de Health Connect): el backend no los tiene como consentimiento.
        HealthDataType.STEPS -> "Steps"
        HealthDataType.ACTIVE_CALORIES -> "ActiveCalories"
    }

/** Los tipos que esta versión de la app no conoce se ignoran. */
fun List<ConsentItemDto>.toModel(): List<ConsentItem> = mapNotNull { dto ->
    HealthDataType.entries.firstOrNull { it.wire == dto.type }?.let { ConsentItem(it, dto.granted) }
}

fun ConsentItem.toDto() = ConsentItemDto(type.wire, granted)

fun CircleMemberDto.toModel() = CircleMember(userId, fullName, memberRoleOf(role), relation, isSponsor, phone)

fun CircleDto.toModel() = Circle(
    id = id,
    owner = owner.toModel(),
    ownerAge = ownerAge,
    plan = planOf(plan),
    members = members.map { it.toModel() },
    pendingRequests = pendingRequests.map { JoinRequest(it.id, it.fullName) },
)

// OffsetDateTime y no Instant.parse: en Android el segundo no acepta "+00:00".
fun InviteCodeDto.toModel() = InviteCode(code, OffsetDateTime.parse(expiresAt).toInstant())

fun CirclePreviewDto.toModel() = CirclePreview(code, ownerName, ownerAge, adminName, planOf(plan), caregiverCount)

fun PatientSummaryDto.toModel() = PatientSummary(
    circleId = circleId,
    fullName = fullName,
    age = age,
    plan = planOf(plan),
    caregiverCount = caregiverCount,
    heartRateBpm = heartRateBpm,
    sleepMinutes = sleepMinutes,
    spo2Percent = spo2Percent,
    bloodPressure = bloodPressure,
    batteryPercent = batteryPercent,
    lastSyncMinutesAgo = lastSyncMinutesAgo.takeIf { lastSyncAt != null },
)

fun PatientHistoryDto.toModel(range: HistoryRange) = PatientHistory(
    range,
    restingHeartRate.map { DataPoint(it.label, it.value) },
    sleepHours.map { DataPoint(it.label, it.value) },
)

fun ElderHomeDto.toModel() = ElderHome(
    lastSendMinutesAgo,
    WatchStatus(watch.connected, watch.batteryPercent),
    caregivers.map { it.toModel() },
)
