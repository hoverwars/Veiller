package com.veiller.app.feature.premium

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

enum class Billing(val label: String, val price: String, val note: String) {
    MONTHLY("Mensual", "$ 19.900", "al mes"),
    YEARLY("Anual", "$ 199.000", "al año · 2 meses gratis"),
}

/** Lo que cambia entre planes, para la tabla de la pantalla Premium. */
val planComparison: List<Triple<String, String, String>> = listOf(
    Triple("Cuidadores", "hasta 2", "hasta 8"),
    Triple("Alertas críticas", "Sí", "Sí"),
    Triple("Histórico", "7 días", "Completo"),
    Triple("Reporte PDF", "—", "Sí"),
)

object PlanText {
    private val dayMonth = DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-CO"))

    /** "16 de diciembre" */
    fun untilDate(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String = dayMonth.format(instant.atZone(zone))

    /** Token de un pago simulado: el servidor solo acepta "sim_" + 8 o más letras, números, guiones o subrayados. */
    fun simulatedToken(): String = "sim_" + UUID.randomUUID().toString().replace("-", "")

    /** Alterna a [userId] en la selección de quienes se quedan, respetando el [limit] del plan gratuito. */
    fun toggleKept(selected: Set<String>, userId: String, limit: Int): Set<String> = when {
        userId in selected -> selected - userId
        selected.size >= limit -> selected
        else -> selected + userId
    }
}
