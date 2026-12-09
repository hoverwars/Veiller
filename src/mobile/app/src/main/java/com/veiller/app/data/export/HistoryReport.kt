package com.veiller.app.data.export

import com.veiller.app.core.model.DataPoint
import com.veiller.app.core.model.HistoryRange
import com.veiller.app.core.model.PatientHistory
import com.veiller.app.core.ui.Format
import kotlin.math.roundToInt

/** Promedio, mínimo y máximo de una serie; null si no hay ningún valor. */
data class SeriesStats(val average: Float, val min: Float, val max: Float) {
    companion object {
        fun of(points: List<DataPoint>): SeriesStats? {
            val values = points.mapNotNull { it.value }
            if (values.isEmpty()) return null
            return SeriesStats(values.average().toFloat(), values.min(), values.max())
        }
    }
}

/** Contenido textual del reporte PDF para el médico, sin dibujo, para poder probarlo. */
data class HistoryReport(
    val patientName: String,
    val patientAge: Int?,
    val range: HistoryRange,
    val generatedOn: String,
    val history: PatientHistory,
) {
    val heart: SeriesStats? get() = SeriesStats.of(history.restingHeartRate)
    val sleep: SeriesStats? get() = SeriesStats.of(history.sleepHours)

    val title get() = "Reporte de salud · $patientName" + (patientAge?.let { ", $it años" } ?: "")
    val subtitle get() = "Periodo: ${range.label} · Generado el $generatedOn"

    fun heartLines(): List<String> = heart?.let {
        listOf(
            "Promedio: ${it.average.roundToInt()} lpm",
            "Mínimo: ${it.min.roundToInt()} lpm",
            "Máximo: ${it.max.roundToInt()} lpm",
        )
    } ?: listOf("Sin datos del reloj para este periodo.")

    fun sleepLines(): List<String> = sleep?.let {
        listOf(
            "Promedio: ${Format.hours(it.average)}",
            "Mínimo: ${Format.hours(it.min)}",
            "Máximo: ${Format.hours(it.max)}",
        )
    } ?: listOf("Sin datos del reloj para este periodo.")

    val disclaimer =
        "Datos medidos por un reloj de consumo y reunidos por Veiller. No constituyen un diagnóstico médico."

    /** Nombre de archivo seguro: sin espacios ni tildes. */
    fun fileName(): String {
        val safe = java.text.Normalizer.normalize(patientName, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifEmpty { "paciente" }
        return "veiller_${safe}_${range.name.lowercase()}.pdf"
    }
}
