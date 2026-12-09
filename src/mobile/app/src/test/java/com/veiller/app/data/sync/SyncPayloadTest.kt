package com.veiller.app.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class SyncPayloadTest {
    private val now = Instant.parse("2026-12-08T12:00:00Z")

    private fun record(id: String, samples: Int) = HeartRateRecordDto(
        hcRecordId = id, origin = "pkg", start = "2026-12-08T10:00:00Z", end = "2026-12-08T10:10:00Z",
        samples = List(samples) { HeartRateSampleDto("2026-12-08T10:0${it % 10}:00Z", 70) },
    )

    @Test fun `el desfase se escribe con signo y dos cifras`() {
        assertEquals("-05:00", SyncPayload.offsetString(ZoneOffset.ofHours(-5)))
        assertEquals("+05:30", SyncPayload.offsetString(ZoneOffset.ofHoursMinutes(5, 30)))
        assertEquals("+00:00", SyncPayload.offsetString(ZoneOffset.UTC))
    }

    @Test fun `los registros de FC se reparten sin pasar del límite de muestras`() {
        val records = listOf(record("a", 2500), record("b", 2500), record("c", 100))
        val chunks = SyncPayload.chunkHeartRate(records)
        assertEquals(listOf(listOf("a"), listOf("b", "c")), chunks.map { chunk -> chunk.map { it.hcRecordId } })
        chunks.forEach { chunk -> assertEquals(true, chunk.sumOf { it.samples.size } <= SyncPayload.MAX_SAMPLES_PER_REQUEST) }
    }

    @Test fun `sin registros no hay envíos de FC`() {
        assertEquals(emptyList<List<HeartRateRecordDto>>(), SyncPayload.chunkHeartRate(emptyList()))
    }

    @Test fun `los cubos de pasos van alineados a la hora UTC`() {
        assertEquals(Instant.parse("2026-12-08T11:00:00Z"), SyncPayload.hourFloor(Instant.parse("2026-12-08T11:47:12Z")))
    }

    @Test fun `la primera ventana es de tres días`() {
        assertEquals(now.minus(Duration.ofDays(3)), HealthSyncEngine.windowStart(now, null))
    }

    @Test fun `la ventana vuelve a leer un margen antes del último envío`() {
        val last = now.minus(Duration.ofHours(1))
        assertEquals(last.minus(HealthSyncEngine.OVERLAP), HealthSyncEngine.windowStart(now, last))
    }

    @Test fun `la ventana nunca pasa de treinta días`() {
        assertEquals(now.minus(HealthSyncEngine.MAX_WINDOW), HealthSyncEngine.windowStart(now, now.minus(Duration.ofDays(90))))
    }

    @Test fun `el tiempo en pantalla se envía por fecha local`() {
        val dto = SyncPayload.screenTime(mapOf(java.time.LocalDate.parse("2026-12-08") to 95))
        assertEquals(listOf(ScreenTimeDayDto("2026-12-08", 95)), dto)
    }
}
