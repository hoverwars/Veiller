package com.veiller.app.data.export

import com.veiller.app.core.model.DataPoint
import com.veiller.app.core.model.HistoryRange
import com.veiller.app.core.model.PatientHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryReportTest {
    private fun points(vararg v: Float?) = v.mapIndexed { i, x -> DataPoint("d$i", x) }
    private fun report(heart: List<DataPoint>, sleep: List<DataPoint> = emptyList(), name: String = "Rosa Martínez") =
        HistoryReport(name, 78, HistoryRange.WEEK, "09/12/2026", PatientHistory(HistoryRange.WEEK, heart, sleep))

    @Test fun `las estadisticas ignoran los dias sin datos`() {
        val s = SeriesStats.of(points(76f, null, 80f, 72f))!!
        assertEquals(76f, s.average, 0.01f)
        assertEquals(72f, s.min, 0f)
        assertEquals(80f, s.max, 0f)
    }

    @Test fun `sin ningun valor no hay estadisticas`() {
        assertNull(SeriesStats.of(points(null, null)))
        assertNull(SeriesStats.of(emptyList()))
    }

    @Test fun `el reporte resume la frecuencia cardiaca`() {
        assertEquals(listOf("Promedio: 76 lpm", "Mínimo: 72 lpm", "Máximo: 80 lpm"), report(points(76f, 80f, 72f)).heartLines())
    }

    @Test fun `sin datos el reporte lo dice`() {
        assertEquals(listOf("Sin datos del reloj para este periodo."), report(emptyList()).sleepLines())
    }

    @Test fun `el titulo lleva nombre y edad y el periodo`() {
        val r = report(points(70f))
        assertEquals("Reporte de salud · Rosa Martínez, 78 años", r.title)
        assertEquals("Periodo: 7 días · Generado el 09/12/2026", r.subtitle)
    }

    @Test fun `el nombre de archivo no tiene tildes ni espacios`() {
        assertEquals("veiller_Rosa_Martinez_week.pdf", report(points(70f)).fileName())
        assertEquals("veiller_paciente_week.pdf", report(points(70f), name = "***").fileName())
    }
}
