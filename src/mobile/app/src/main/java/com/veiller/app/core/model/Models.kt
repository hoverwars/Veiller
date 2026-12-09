package com.veiller.app.core.model

import java.time.Instant

enum class Role(val label: String) {
    CAREGIVER("Cuidador"),
    ELDER("Adulto mayor"),
}

data class User(
    val id: String,
    val fullName: String,
    val email: String,
    val role: Role,
) {
    val firstName: String get() = fullName.trim().substringBefore(' ')
}

data class Session(
    val user: User,
    val onboardingCompleted: Boolean,
)

enum class PlanTier(val label: String, val maxCaregivers: Int) {
    FREE("Gratis", 2),
    PREMIUM("Premium", 8),
}

enum class MemberRole(val label: String) {
    DATA_OWNER("Titular de los datos"),
    ADMIN("Administrador"),
    CAREGIVER("Cuidador"),
}

data class CircleMember(
    val userId: String,
    val fullName: String,
    val role: MemberRole,
    val relation: String? = null,
    val isSponsor: Boolean = false,
    val phone: String? = null,
    /** Solo durante el periodo de gracia: si seguirá en el círculo cuando termine. */
    val staysAfterGrace: Boolean? = null,
) {
    val initials: String get() = initialsOf(fullName)
}

data class JoinRequest(
    val id: String,
    val fullName: String,
) {
    val initials: String get() = initialsOf(fullName)
}

data class Circle(
    val id: String,
    val owner: CircleMember,
    val ownerAge: Int?,
    val plan: PlanTier,
    val members: List<CircleMember>,
    val pendingRequests: List<JoinRequest>,
    /** El sponsor canceló: el círculo sigue Premium hasta este instante. */
    val planGraceUntil: Instant? = null,
) {
    val caregivers: List<CircleMember> get() = members.filter { it.role != MemberRole.DATA_OWNER }
    val isFull: Boolean get() = caregivers.size >= plan.maxCaregivers
    val inGrace: Boolean get() = planGraceUntil != null
    val sponsor: CircleMember? get() = members.firstOrNull { it.isSponsor && it.role != MemberRole.DATA_OWNER }
    val admin: CircleMember? get() = members.firstOrNull { it.role == MemberRole.ADMIN }

    /** Solicitudes que debe resolver el titular: solo cuando nadie administra el círculo. */
    val requestsForOwner: List<JoinRequest> get() = if (admin == null) pendingRequests else emptyList()
}

/** Lo que ve un cuidador al ingresar un código antes de pedir unirse. */
data class CirclePreview(
    val code: String,
    val ownerName: String,
    val ownerAge: Int?,
    val adminName: String?,
    val plan: PlanTier,
    val caregiverCount: Int,
) {
    val ownerInitials: String get() = initialsOf(ownerName)
}

data class InviteCode(
    val code: String,
    val expiresAt: Instant,
)

data class PatientSummary(
    val circleId: String,
    val fullName: String,
    val age: Int?,
    val plan: PlanTier,
    val caregiverCount: Int,
    val heartRateBpm: Int?,
    val sleepMinutes: Int?,
    val spo2Percent: Int?,
    val bloodPressure: String?,
    val batteryPercent: Int?,
    /** null cuando nunca se sincronizó. */
    val lastSyncMinutesAgo: Int?,
    /** "Análisis del día" calculado por el servidor; vacío en la lista de pacientes. */
    val insights: List<Insight> = emptyList(),
) {
    val initials: String get() = initialsOf(fullName)
}

enum class InsightKind { RESTING_HEART_RATE, SLEEP, SCREEN_TIME }

/** Cuánto se aparta hoy de lo habitual del paciente: [delta] en porcentaje o minutos según [inMinutes]; negativo es menos. */
data class Insight(val kind: InsightKind, val delta: Int, val inMinutes: Boolean)

enum class HistoryRange(val label: String) {
    DAY("Día"),
    WEEK("7 días"),
    MONTH("30 días"),
}

data class DataPoint(val label: String, val value: Float?)

data class PatientHistory(
    val range: HistoryRange,
    val restingHeartRate: List<DataPoint>,
    val sleepHours: List<DataPoint>,
)

enum class HealthDataType(val label: String, val required: Boolean) {
    HEART_RATE("Ritmo cardíaco", true),
    LOCATION("Ubicación", true),
    SLEEP("Sueño", true),
    STEPS("Pasos", true),

    /** Solo indica si el reloj sigue enviando datos (señal de vida); no se muestra ni se sube. */
    ACTIVE_CALORIES("Calorías activas", true),
    SCREEN_TIME("Tiempo en pantalla", true),
    BLOOD_PRESSURE("Presión arterial", false),
    SPO2("Oxigenación (SpO₂)", false),
    ECG("Electrocardiograma", false),
}

data class ConsentItem(
    val type: HealthDataType,
    val granted: Boolean,
)

data class WatchStatus(
    val connected: Boolean,
    val batteryPercent: Int?,
)

/** Datos del círculo para el home del adulto mayor; las lecturas locales vienen de HealthRepository. */
data class ElderHome(
    /** Minutes since the last upload; null when nothing was ever sent. */
    val lastSendMinutesAgo: Int?,
    val watch: WatchStatus,
    val caregivers: List<CircleMember>,
)

fun initialsOf(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
        .joinToString("") { it.first().uppercase() }

enum class AlertType {
    HEART_RATE_HIGH,
    HEART_RATE_LOW,
    SLEEP_LOW,
    NO_SYNC,
    SPO2_LOW,
    BLOOD_PRESSURE_HIGH,
    OUT_OF_ZONE,
    MANUAL,
}

enum class AlertSeverity { INFO, WARNING, CRITICAL }

enum class AlertStatus { NEW, SEEN, RESOLVED }

enum class AlertResolution { ATTENDED, FALSE_ALARM, AUTO }

data class Alert(
    val id: String,
    val circleId: String,
    val type: AlertType,
    val status: AlertStatus,
    val openedAt: Instant,
    val resolvedAt: Instant?,
    /** Medida que cruzó el umbral: lpm, %, mmHg (sistólica) o minutos según [type]. */
    val value: Int?,
    val severity: AlertSeverity,
    val resolution: AlertResolution?,
    val resolvedByName: String?,
    val patientName: String,
    val patientPhone: String?,
    val notified: List<String>,
) {
    val isOpen: Boolean get() = status != AlertStatus.RESOLVED
    val isCriticalOpen: Boolean get() = isOpen && severity == AlertSeverity.CRITICAL
    val patientFirstName: String get() = patientName.trim().substringBefore(' ')
}

/** Filtros de la lista de alertas (los de la maqueta B4). */
enum class AlertFilter(val label: String) {
    ALL("Todas"),
    CRITICAL("Críticas"),
    UNATTENDED("Sin atender"),
}

/** Regla de alerta de un círculo. [unit] viene del servidor: "bpm", "percent", "mmHg" o "minutes". */
data class AlertRule(
    val type: AlertType,
    val enabled: Boolean,
    val threshold: Int,
    val unit: String,
)

/** Zona habitual del paciente (centro + radio). */
data class Zone(val latitude: Double, val longitude: Double, val radiusMeters: Int, val label: String?)

/** Última posición conocida de un paciente y su relación con la zona habitual. */
data class PatientLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int?,
    val recordedAt: Instant,
    val ageMinutes: Int,
    val zone: Zone?,
    val insideZone: Boolean?,
    val distanceFromZoneMeters: Int?,
)
