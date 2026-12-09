package com.veiller.app.data.push

import com.veiller.app.core.model.AlertType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PushAlertTest {
    private val valid = mapOf("kind" to "alert", "alertId" to "a1", "circleId" to "c1", "type" to "Spo2Low")

    @Test fun `un push de alerta valido se lee`() {
        assertEquals(PushAlert("a1", "c1", AlertType.SPO2_LOW), PushAlert.from(valid))
    }

    @Test fun `un tipo nuevo no impide mostrar la alerta`() {
        assertEquals(null, PushAlert.from(valid + ("type" to "Futuro"))!!.type)
        assertEquals("Nueva alerta", PushText.title(null))
    }

    @Test fun `mensajes que no son alertas o incompletos se ignoran`() {
        assertNull(PushAlert.from(valid + ("kind" to "other")))
        assertNull(PushAlert.from(valid - "alertId"))
        assertNull(PushAlert.from(valid + ("circleId" to " ")))
        assertNull(PushAlert.from(emptyMap()))
    }

    @Test fun `el texto no contiene datos de salud ni nombres`() {
        AlertType.entries.forEach { assertEquals(false, PushText.title(it).any(Char::isDigit)) }
    }
}
