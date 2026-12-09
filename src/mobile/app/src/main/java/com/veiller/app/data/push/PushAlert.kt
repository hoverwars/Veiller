package com.veiller.app.data.push

import com.veiller.app.core.model.AlertType
import com.veiller.app.data.remote.alertTypeOf

/** Carga de un push de alerta: solo ids y tipo, sin nombres ni valores de salud. */
data class PushAlert(val alertId: String, val circleId: String, val type: AlertType?) {
    companion object {
        const val EXTRA_ALERT_ID = "veiller.alertId"
        const val EXTRA_CIRCLE_ID = "veiller.circleId"

        fun from(data: Map<String, String>): PushAlert? {
            if (data["kind"] != "alert") return null
            val alertId = data["alertId"]?.takeIf { it.isNotBlank() } ?: return null
            val circleId = data["circleId"]?.takeIf { it.isNotBlank() } ?: return null
            return PushAlert(alertId, circleId, data["type"]?.let(::alertTypeOf))
        }
    }
}

/** Texto de la notificación según el tipo; el nombre del paciente no viaja por el proveedor de push. */
object PushText {
    fun title(type: AlertType?): String = when (type) {
        AlertType.MANUAL -> "Un paciente pidió ayuda"
        AlertType.SPO2_LOW -> "Oxigenación baja"
        AlertType.BLOOD_PRESSURE_HIGH -> "Presión arterial alta"
        AlertType.HEART_RATE_HIGH, AlertType.HEART_RATE_LOW -> "Frecuencia cardíaca fuera de rango"
        AlertType.SLEEP_LOW -> "Sueño insuficiente"
        AlertType.NO_SYNC -> "Sin datos del reloj"
        AlertType.OUT_OF_ZONE -> "Fuera de su zona habitual"
        null -> "Nueva alerta"
    }

    const val BODY = "Toca para ver los detalles."
}
