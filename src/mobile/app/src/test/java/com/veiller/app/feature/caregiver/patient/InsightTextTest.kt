package com.veiller.app.feature.caregiver.patient

import com.veiller.app.core.model.Insight
import com.veiller.app.core.model.InsightKind
import com.veiller.app.data.remote.InsightDto
import com.veiller.app.data.remote.toModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightTextTest {
    @Test fun `la frase de FC en reposo`() {
        assertEquals("FC en reposo 8 % más alta que su promedio de 7 días", InsightText.sentence(Insight(InsightKind.RESTING_HEART_RATE, 8, false)))
        assertEquals("FC en reposo 12 % más baja que su promedio de 7 días", InsightText.sentence(Insight(InsightKind.RESTING_HEART_RATE, -12, false)))
    }

    @Test fun `la frase de sueno usa horas y minutos`() {
        assertEquals("Durmió 1 h 20 menos que su promedio", InsightText.sentence(Insight(InsightKind.SLEEP, -80, true)))
    }

    @Test fun `la frase de tiempo de pantalla`() {
        assertEquals("Usó el teléfono 40 % menos de lo habitual", InsightText.sentence(Insight(InsightKind.SCREEN_TIME, -40, false)))
    }

    @Test fun `solo preocupa FC alta y poco sueno`() {
        assertTrue(InsightText.isConcerning(Insight(InsightKind.RESTING_HEART_RATE, 10, false)))
        assertFalse(InsightText.isConcerning(Insight(InsightKind.RESTING_HEART_RATE, -10, false)))
        assertTrue(InsightText.isConcerning(Insight(InsightKind.SLEEP, -60, true)))
        assertFalse(InsightText.isConcerning(Insight(InsightKind.SCREEN_TIME, -60, false)))
    }

    @Test fun `el servidor habla en PascalCase y un tipo nuevo se ignora`() {
        assertEquals(Insight(InsightKind.SLEEP, -30, true), InsightDto("Sleep", -30, "minutes").toModel())
        assertNull(InsightDto("Futuro", 1, "percent").toModel())
    }
}
