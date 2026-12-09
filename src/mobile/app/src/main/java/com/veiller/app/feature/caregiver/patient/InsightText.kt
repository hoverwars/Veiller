package com.veiller.app.feature.caregiver.patient

import com.veiller.app.core.model.Insight
import com.veiller.app.core.model.InsightKind
import com.veiller.app.core.ui.Format
import kotlin.math.abs

/** Frases del "Análisis del día", en español. Un valor positivo es "más", negativo es "menos". */
object InsightText {
    fun sentence(insight: Insight): String {
        val more = insight.delta > 0
        val size = abs(insight.delta)
        return when (insight.kind) {
            InsightKind.RESTING_HEART_RATE ->
                "FC en reposo $size % ${if (more) "más alta" else "más baja"} que su promedio de 7 días"
            InsightKind.SLEEP ->
                "Durmió ${Format.sleep(size)} ${if (more) "más" else "menos"} que su promedio"
            InsightKind.SCREEN_TIME ->
                "Usó el teléfono $size % ${if (more) "más" else "menos"} de lo habitual"
        }
    }

    /** Lo que se sale de lo normal pide atención: FC alta, poco sueño. */
    fun isConcerning(insight: Insight): Boolean = when (insight.kind) {
        InsightKind.RESTING_HEART_RATE -> insight.delta > 0
        InsightKind.SLEEP -> insight.delta < 0
        InsightKind.SCREEN_TIME -> false
    }
}
