package com.veiller.app.data.remote

import com.veiller.app.core.model.Alert
import com.veiller.app.core.model.AlertResolution
import com.veiller.app.core.model.AlertRule
import com.veiller.app.core.model.AlertSeverity
import com.veiller.app.core.model.AlertStatus
import com.veiller.app.core.model.AlertType
import com.veiller.app.core.model.Circle
import com.veiller.app.core.model.CircleMember
import com.veiller.app.core.model.CirclePreview
import com.veiller.app.core.model.ConsentItem
import com.veiller.app.core.model.DataPoint
import com.veiller.app.core.model.ElderHome
import com.veiller.app.core.model.HealthDataType
import com.veiller.app.core.model.HistoryRange
import com.veiller.app.core.model.Insight
import com.veiller.app.core.model.InsightKind
import com.veiller.app.core.model.InviteCode
import com.veiller.app.core.model.JoinRequest
import com.veiller.app.core.model.MemberRole
import com.veiller.app.core.model.PatientHistory
import com.veiller.app.core.model.PatientSummary
import com.veiller.app.core.model.PatientLocation
import com.veiller.app.core.model.PlanTier
import com.veiller.app.core.model.Zone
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

fun CircleMemberDto.toModel() = CircleMember(userId, fullName, memberRoleOf(role), relation, isSponsor, phone, staysAfterGrace)

fun CircleDto.toModel() = Circle(
    id = id,
    owner = owner.toModel(),
    ownerAge = ownerAge,
    plan = planOf(plan),
    members = members.map { it.toModel() },
    pendingRequests = pendingRequests.map { JoinRequest(it.id, it.fullName) },
    planGraceUntil = planGraceUntil?.let { OffsetDateTime.parse(it).toInstant() },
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
    insights = insights.mapNotNull { it.toModel() },
)

fun InsightDto.toModel(): Insight? {
    val insightKind = when (kind) {
        "RestingHeartRate" -> InsightKind.RESTING_HEART_RATE
        "Sleep" -> InsightKind.SLEEP
        "ScreenTime" -> InsightKind.SCREEN_TIME
        else -> return null
    }
    return Insight(insightKind, delta, inMinutes = unit == "minutes")
}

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

// ---- Ubicación ----

fun PatientLocationDto.toModel() = PatientLocation(
    latitude, longitude, accuracyMeters, OffsetDateTime.parse(recordedAt).toInstant(), ageMinutes,
    zone?.let { Zone(it.latitude, it.longitude, it.radiusMeters, it.label) }, insideZone, distanceFromZoneMeters,
)

// ---- Alertas ----

private fun String.pascalToSnake() = replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").uppercase()

val AlertType.wire: String
    get() = name.split('_').joinToString("") { it.lowercase().replaceFirstChar(Char::uppercase) }


fun alertTypeOf(wire: String): AlertType? = AlertType.entries.firstOrNull { it.wire.equals(wire, ignoreCase = true) }

fun AlertDto.toModel(): Alert? {
    // Un tipo que esta versión de la app no conoce se ignora en vez de mostrarse mal.
    val alertType = alertTypeOf(type) ?: return null
    return Alert(
        id = id,
        circleId = circleId,
        type = alertType,
        status = AlertStatus.entries.firstOrNull { it.name.equals(status, ignoreCase = true) } ?: AlertStatus.NEW,
        openedAt = OffsetDateTime.parse(openedAt).toInstant(),
        resolvedAt = resolvedAt?.let { OffsetDateTime.parse(it).toInstant() },
        value = value,
        severity = AlertSeverity.entries.firstOrNull { it.name.equals(severity, ignoreCase = true) } ?: AlertSeverity.INFO,
        resolution = resolution?.let { wireValue -> AlertResolution.entries.firstOrNull { it.name.pascalToSnake() == wireValue.pascalToSnake() } },
        resolvedByName = resolvedByName,
        patientName = patientName,
        patientPhone = patientPhone,
        notified = notified,
    )
}

fun AlertResolution.toWire(): String = when (this) {
    AlertResolution.ATTENDED -> "attended"
    AlertResolution.FALSE_ALARM -> "falseAlarm"
    AlertResolution.AUTO -> "attended"
}

fun AlertRuleDto.toModel(): AlertRule? = alertTypeOf(type)?.let { AlertRule(it, enabled, threshold, unit) }
