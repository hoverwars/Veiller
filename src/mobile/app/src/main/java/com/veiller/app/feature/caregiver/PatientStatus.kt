package com.veiller.app.feature.caregiver

import com.veiller.app.core.model.Alert
import com.veiller.app.core.model.AlertSeverity
import com.veiller.app.core.model.AlertType
import com.veiller.app.core.model.PatientSummary

/** Estado general de un paciente en las tarjetas del cuidador. */
enum class PatientState(val label: String) {
    ALERT("Alerta"),
    REVIEW("Revisar"),
    NORMAL("Normal"),
    NO_DATA("Sin datos"),
}

/** Estado de una métrica concreta (FC, sueño, SpO₂, presión). */
enum class MetricState(val label: String) {
    ALERT("Alerta"),
    REVIEW("Revisar"),
    NORMAL("Normal"),
    NO_DATA("Sin datos"),
}

object PatientStatus {
    private fun List<Alert>.openFor(circleId: String) = filter { it.circleId == circleId && it.isOpen }

    fun of(patient: PatientSummary, alerts: List<Alert>): PatientState {
        val open = alerts.openFor(patient.circleId)
        return when {
            open.any { it.severity == AlertSeverity.CRITICAL } -> PatientState.ALERT
            open.isNotEmpty() -> PatientState.REVIEW
            patient.lastSyncMinutesAgo == null || (patient.heartRateBpm == null && patient.sleepMinutes == null) -> PatientState.NO_DATA
            else -> PatientState.NORMAL
        }
    }

    /** Estado de una métrica: alerta si una alerta abierta del círculo la concierne, "sin datos" si no hay valor. */
    fun metric(patient: PatientSummary, alerts: List<Alert>, hasValue: Boolean, vararg types: AlertType): MetricState {
        val open = alerts.openFor(patient.circleId).filter { it.type in types }
        return when {
            open.any { it.severity == AlertSeverity.CRITICAL } -> MetricState.ALERT
            open.isNotEmpty() -> MetricState.REVIEW
            !hasValue -> MetricState.NO_DATA
            else -> MetricState.NORMAL
        }
    }

    fun heartRate(patient: PatientSummary, alerts: List<Alert>) =
        metric(patient, alerts, patient.heartRateBpm != null, AlertType.HEART_RATE_HIGH, AlertType.HEART_RATE_LOW)

    fun sleep(patient: PatientSummary, alerts: List<Alert>) =
        metric(patient, alerts, patient.sleepMinutes != null, AlertType.SLEEP_LOW)

    fun spo2(patient: PatientSummary, alerts: List<Alert>) =
        metric(patient, alerts, patient.spo2Percent != null, AlertType.SPO2_LOW)

    fun bloodPressure(patient: PatientSummary, alerts: List<Alert>) =
        metric(patient, alerts, patient.bloodPressure != null, AlertType.BLOOD_PRESSURE_HIGH)

    /** Alertas críticas sin atender de todos los pacientes (banner del inicio). */
    fun criticalOpen(alerts: List<Alert>): List<Alert> = alerts.filter { it.isCriticalOpen }.sortedByDescending { it.openedAt }

    /** La alerta abierta más grave y reciente de un círculo, para la barra "Alerta activa · hace 8 min". */
    fun activeAlert(circleId: String, alerts: List<Alert>): Alert? =
        alerts.openFor(circleId).maxWithOrNull(compareBy<Alert>({ it.severity.ordinal }, { it.openedAt }))
}
