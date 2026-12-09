package com.veiller.app.feature.caregiver.location

import com.veiller.app.core.model.PatientLocation
import com.veiller.app.core.model.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class LocationTextTest {
    private fun location(age: Int = 8, accuracy: Int? = 20, zone: Zone? = null, inside: Boolean? = null, distance: Int? = null) =
        PatientLocation(4.6, -74.07, accuracy, Instant.EPOCH, age, zone, inside, distance)

    @Test fun `la frescura muestra hace cuanto, precision y fuente`() {
        assertEquals("Hace 8 min · ±20 m · fuente: teléfono", LocationText.freshness(location()))
    }

    @Test fun `sin precision no se inventa`() {
        assertEquals("Hace un momento · fuente: teléfono", LocationText.freshness(location(age = 0, accuracy = null)))
    }

    @Test fun `las distancias se escriben en metros o kilometros`() {
        assertEquals("450 m", LocationText.distance(450))
        assertEquals("4,1 km", LocationText.distance(4100))
    }

    @Test fun `el estado respecto a la zona`() {
        val zone = Zone(4.6, -74.07, 500, "Casa")
        assertEquals("Dentro de Casa", LocationText.zoneStatus(location(zone = zone, inside = true, distance = 100)))
        assertEquals("Fuera de Casa · a 4,1 km", LocationText.zoneStatus(location(zone = zone, inside = false, distance = 4100)))
        assertEquals("Dentro de su zona habitual", LocationText.zoneStatus(location(zone = zone.copy(label = null), inside = true)))
    }

    @Test fun `sin zona no hay estado`() {
        assertNull(LocationText.zoneStatus(location()))
    }
}
