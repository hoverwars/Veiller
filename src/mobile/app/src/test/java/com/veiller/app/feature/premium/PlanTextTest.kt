package com.veiller.app.feature.premium

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class PlanTextTest {
    @Test fun `el token simulado cumple el formato que acepta el servidor`() {
        val token = PlanText.simulatedToken()
        assertTrue(token, Regex("^sim_[A-Za-z0-9_-]{8,200}$").matches(token))
        assertTrue(PlanText.simulatedToken() != token)
    }

    @Test fun `la fecha limite se escribe en espanol`() {
        assertEquals("16 de diciembre", PlanText.untilDate(Instant.parse("2026-12-16T12:00:00Z"), ZoneOffset.UTC))
    }

    @Test fun `la seleccion de quien se queda respeta el limite`() {
        var selected = emptySet<String>()
        selected = PlanText.toggleKept(selected, "a", 2)
        selected = PlanText.toggleKept(selected, "b", 2)
        assertEquals(setOf("a", "b"), PlanText.toggleKept(selected, "c", 2))
        assertEquals(setOf("b"), PlanText.toggleKept(selected, "a", 2))
    }
}
