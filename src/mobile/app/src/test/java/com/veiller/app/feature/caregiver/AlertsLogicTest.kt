package com.veiller.app.feature.caregiver

import com.veiller.app.core.model.Alert
import com.veiller.app.core.model.AlertFilter
import com.veiller.app.core.model.AlertResolution
import com.veiller.app.core.model.AlertSeverity
import com.veiller.app.core.model.AlertStatus
import com.veiller.app.core.model.AlertType
import com.veiller.app.core.model.PatientSummary
import com.veiller.app.core.model.PlanTier
import com.veiller.app.data.remote.AlertDto
import com.veiller.app.data.remote.toModel
import com.veiller.app.feature.caregiver.alerts.AlertText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class AlertsLogicTest {
    private val now = Instant.parse("2026-12-08T15:00:00Z")
    private val zone = ZoneOffset.UTC

    private fun alert(
        type: AlertType = AlertType.HEART_RATE_HIGH,
        status: AlertStatus = AlertStatus.NEW,
        severity: AlertSeverity = AlertSeverity.CRITICAL,
        circle: String = "c1",
        value: Int? = 128,
        opened: Instant = now.minusSeconds(300),
        resolution: AlertResolution? = null,
        by: String? = null,
    ) = Alert("a", circle, type, status, opened, null, value, severity, resolution, by, "Rosa Martínez", "300", listOf("Laura"))

    private fun patient(hr: Int? = 72, sleep: Int? = 420, sync: Int? = 5, spo2: Int? = null, bp: String? = null) =
        PatientSummary("c1", "Rosa Martínez", 78, PlanTier.FREE, 2, hr, sleep, spo2, bp, null, sync)

    // ---- Estados ----

    @Test fun `una alerta crítica abierta pone al paciente en alerta`() {
        assertEquals(PatientState.ALERT, PatientStatus.of(patient(), listOf(alert())))
    }

    @Test fun `una alerta de otro círculo no cuenta`() {
        assertEquals(PatientState.NORMAL, PatientStatus.of(patient(), listOf(alert(circle = "otro"))))
    }

    @Test fun `una alerta resuelta no cuenta`() {
        assertEquals(PatientState.NORMAL, PatientStatus.of(patient(), listOf(alert(status = AlertStatus.RESOLVED))))
    }

    @Test fun `una alerta no crítica pide revisar`() {
        val warning = alert(AlertType.NO_SYNC, severity = AlertSeverity.WARNING, value = 200)
        assertEquals(PatientState.REVIEW, PatientStatus.of(patient(), listOf(warning)))
    }

    @Test fun `sin datos ni sincronización el estado es sin datos`() {
        assertEquals(PatientState.NO_DATA, PatientStatus.of(patient(hr = null, sleep = null, sync = null), emptyList()))
    }

    @Test fun `cada métrica ve solo las alertas que la conciernen`() {
        val alerts = listOf(alert())
        assertEquals(MetricState.ALERT, PatientStatus.heartRate(patient(), alerts))
        assertEquals(MetricState.NORMAL, PatientStatus.sleep(patient(), alerts))
        assertEquals(MetricState.NO_DATA, PatientStatus.spo2(patient(), alerts))
        assertEquals(MetricState.NORMAL, PatientStatus.bloodPressure(patient(bp = "120/80"), alerts))
    }

    @Test fun `el banner cuenta solo las críticas sin atender, la más reciente primero`() {
        val old = alert(opened = now.minusSeconds(3600))
        val recent = alert(AlertType.SPO2_LOW, opened = now.minusSeconds(60))
        val done = alert(status = AlertStatus.RESOLVED)
        val warning = alert(AlertType.NO_SYNC, severity = AlertSeverity.WARNING)
        assertEquals(listOf(recent, old), PatientStatus.criticalOpen(listOf(old, done, warning, recent)))
    }

    @Test fun `la alerta activa es la más grave`() {
        val warning = alert(AlertType.NO_SYNC, severity = AlertSeverity.WARNING, opened = now)
        val critical = alert(opened = now.minusSeconds(900))
        assertEquals(critical, PatientStatus.activeAlert("c1", listOf(warning, critical)))
        assertNull(PatientStatus.activeAlert("c9", listOf(warning, critical)))
    }

    // ---- Textos ----

    @Test fun `la frase de FC alta lleva el valor`() {
        assertEquals("Frecuencia cardíaca de 128 lpm en reposo.", AlertText.sentence(alert()))
    }

    @Test fun `la hora se escribe a la colombiana`() {
        assertEquals("9:32 a. m.", AlertText.detectedAt(alert(opened = Instant.parse("2026-12-08T09:32:00Z")), zone))
        assertEquals("12:05 p. m.", AlertText.detectedAt(alert(opened = Instant.parse("2026-12-08T12:05:00Z")), zone))
        assertEquals("12:00 a. m.", AlertText.detectedAt(alert(opened = Instant.parse("2026-12-08T00:00:00Z")), zone))
    }

    @Test fun `el detalle de la lista junta valor y hora`() {
        assertEquals("128 lpm · 2:55 p. m.", AlertText.detail(alert(opened = Instant.parse("2026-12-08T14:55:00Z")), zone))
    }

    @Test fun `los estados cortos siguen la maqueta`() {
        assertEquals("Sin atender", AlertText.statusLabel(alert()))
        assertEquals("Revisar", AlertText.statusLabel(alert(AlertType.NO_SYNC, severity = AlertSeverity.WARNING)))
        assertEquals("Atendida por Juan", AlertText.statusLabel(alert(status = AlertStatus.RESOLVED, resolution = AlertResolution.ATTENDED, by = "Juan Rodríguez")))
        assertEquals("Falsa alarma", AlertText.statusLabel(alert(status = AlertStatus.RESOLVED, resolution = AlertResolution.FALSE_ALARM)))
    }

    @Test fun `los días se agrupan en hoy ayer y fecha`() {
        assertEquals("Hoy", AlertText.dayLabel(now.minusSeconds(60), now, zone))
        assertEquals("Ayer", AlertText.dayLabel(now.minusSeconds(86_400), now, zone))
        assertEquals("05/12", AlertText.dayLabel(Instant.parse("2026-12-05T10:00:00Z"), now, zone))
    }

    // ---- Filtros ----

    @Test fun `los filtros de la lista`() {
        val critical = alert()
        val warning = alert(AlertType.NO_SYNC, severity = AlertSeverity.WARNING)
        val resolved = alert(status = AlertStatus.RESOLVED)
        assertTrue(AlertText.matches(resolved, AlertFilter.ALL, null))
        assertFalse(AlertText.matches(warning, AlertFilter.CRITICAL, null))
        assertTrue(AlertText.matches(critical, AlertFilter.CRITICAL, null))
        assertFalse(AlertText.matches(resolved, AlertFilter.UNATTENDED, null))
        assertTrue(AlertText.matches(warning, AlertFilter.UNATTENDED, null))
        assertFalse(AlertText.matches(critical, AlertFilter.ALL, "c2"))
    }

    // ---- Mapeo del servidor ----

    @Test fun `el servidor habla en PascalCase`() {
        val dto = AlertDto(
            id = "1", circleId = "c1", type = "Spo2Low", status = "Resolved", openedAt = "2026-12-08T09:32:00+00:00",
            resolvedAt = "2026-12-08T09:40:00+00:00", value = 86, severity = "Critical", resolution = "FalseAlarm",
            resolvedByName = "Juan Rodríguez", patientName = "Rosa Martínez", patientPhone = "300", notified = listOf("Laura"),
        )
        val model = dto.toModel()!!
        assertEquals(AlertType.SPO2_LOW, model.type)
        assertEquals(AlertStatus.RESOLVED, model.status)
        assertEquals(AlertSeverity.CRITICAL, model.severity)
        assertEquals(AlertResolution.FALSE_ALARM, model.resolution)
        assertEquals(Instant.parse("2026-12-08T09:32:00Z"), model.openedAt)
    }

    @Test fun `todos los tipos del servidor se reconocen`() {
        listOf("HeartRateHigh", "HeartRateLow", "SleepLow", "NoSync", "Spo2Low", "BloodPressureHigh", "OutOfZone", "Manual").forEach {
            val dto = AlertDto("1", "c", it, "New", "2026-12-08T09:32:00+00:00", severity = "Info")
            assertTrue(it, dto.toModel() != null)
        }
    }

    @Test fun `un tipo desconocido se ignora`() {
        assertNull(AlertDto("1", "c", "Futuro", "New", "2026-12-08T09:32:00+00:00", severity = "Info").toModel())
    }
}
