package com.veiller.app.feature.caregiver.alerts

import com.veiller.app.core.model.Alert
import com.veiller.app.core.model.AlertFilter
import com.veiller.app.core.model.AlertResolution
import com.veiller.app.core.model.AlertStatus
import com.veiller.app.core.model.AlertType
import com.veiller.app.core.ui.Format
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Textos y reglas de presentación de las alertas, sin Compose para poder probarlos. */
object AlertText {
    /** "FC alta en reposo", "Sin datos del reloj"... */
    fun title(type: AlertType): String = when (type) {
        AlertType.HEART_RATE_HIGH -> "FC alta en reposo"
        AlertType.HEART_RATE_LOW -> "FC baja"
        AlertType.SLEEP_LOW -> "Sueño insuficiente"
        AlertType.NO_SYNC -> "Sin datos del reloj"
        AlertType.SPO2_LOW -> "Oxigenación baja"
        AlertType.BLOOD_PRESSURE_HIGH -> "Presión arterial alta"
        AlertType.OUT_OF_ZONE -> "Fuera de su zona habitual"
        AlertType.MANUAL -> "Pidió ayuda"
    }

    /** Frase larga de la pantalla de alerta crítica. */
    fun sentence(alert: Alert): String {
        val v = alert.value
        return when (alert.type) {
            AlertType.HEART_RATE_HIGH -> "Frecuencia cardíaca de ${v ?: "—"} lpm en reposo."
            AlertType.HEART_RATE_LOW -> "Frecuencia cardíaca baja: ${v ?: "—"} lpm."
            AlertType.SLEEP_LOW -> "Durmió solo ${Format.sleep(v)} anoche."
            AlertType.NO_SYNC -> "El reloj no envía datos desde hace ${v?.let(Format::ago) ?: "un rato"}."
            AlertType.SPO2_LOW -> "Oxigenación en sangre de ${v ?: "—"} %."
            AlertType.BLOOD_PRESSURE_HIGH -> "Presión arterial sistólica de ${v ?: "—"} mmHg."
            AlertType.OUT_OF_ZONE -> "Salió de su zona habitual${v?.let { " hace ${Format.ago(it)}" } ?: ""}."
            AlertType.MANUAL -> "${alert.patientFirstName} pidió ayuda desde su teléfono."
        }
    }

    /** Línea secundaria de la lista: "128 lpm durante 15 min · 9:32 a. m." */
    fun detail(alert: Alert, zone: ZoneId = ZoneId.systemDefault()): String {
        val time = Format.alertTime(alert.openedAt, zone)
        val what = when (alert.type) {
            AlertType.HEART_RATE_HIGH, AlertType.HEART_RATE_LOW -> alert.value?.let { "$it lpm" }
            AlertType.SPO2_LOW -> alert.value?.let { "$it %" }
            AlertType.BLOOD_PRESSURE_HIGH -> alert.value?.let { "$it mmHg" }
            AlertType.SLEEP_LOW -> alert.value?.let { Format.sleep(it) }
            AlertType.NO_SYNC -> alert.value?.let { "Última sincronización hace ${Format.ago(it)}" }
            AlertType.OUT_OF_ZONE -> null
            AlertType.MANUAL -> "Desde su teléfono"
        }
        return listOfNotNull(what, time).joinToString(" · ")
    }

    /** "9:32 a. m." de la hora local de apertura. */
    fun detectedAt(alert: Alert, zone: ZoneId = ZoneId.systemDefault()): String = Format.alertTime(alert.openedAt, zone)

    /** Estado corto que se muestra como chip. */
    fun statusLabel(alert: Alert): String = when {
        alert.status == AlertStatus.RESOLVED && alert.resolution == AlertResolution.FALSE_ALARM -> "Falsa alarma"
        alert.status == AlertStatus.RESOLVED && alert.resolution == AlertResolution.ATTENDED ->
            alert.resolvedByName?.let { "Atendida por ${it.trim().substringBefore(' ')}" } ?: "Atendida"
        alert.status == AlertStatus.RESOLVED -> "Resuelta"
        alert.type == AlertType.NO_SYNC -> "Revisar"
        else -> "Sin atender"
    }

    /** Hoy / Ayer / dd/MM, según el día local de la alerta. */
    fun dayLabel(openedAt: Instant, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
        val day = openedAt.atZone(zone).toLocalDate()
        val today = LocalDate.ofInstant(now, zone)
        return when (day) {
            today -> "Hoy"
            today.minusDays(1) -> "Ayer"
            else -> "%02d/%02d".format(day.dayOfMonth, day.monthValue)
        }
    }

    fun matches(alert: Alert, filter: AlertFilter, circleId: String?): Boolean {
        if (circleId != null && alert.circleId != circleId) return false
        return when (filter) {
            AlertFilter.ALL -> true
            AlertFilter.CRITICAL -> alert.severity == com.veiller.app.core.model.AlertSeverity.CRITICAL
            AlertFilter.UNATTENDED -> alert.isOpen
        }
    }
}
