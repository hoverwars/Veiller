package com.veiller.app.feature.caregiver.location

import android.content.Intent
import androidx.core.net.toUri
import com.veiller.app.core.model.PatientLocation
import com.veiller.app.core.ui.Format
import java.util.Locale

/** Textos de la pantalla de ubicación, sin Compose para poder probarlos. */
object LocationText {
    /** "Hace 8 min · ±20 m · fuente: teléfono" */
    fun freshness(location: PatientLocation): String = listOfNotNull(
        if (location.ageMinutes < 1) "Hace un momento" else "Hace ${Format.ago(location.ageMinutes)}",
        location.accuracyMeters?.let { "±$it m" },
        "fuente: teléfono",
    ).joinToString(" · ")

    fun distance(meters: Int): String =
        if (meters < 1000) "$meters m" else String.format(Locale("es", "CO"), "%.1f km", meters / 1000.0)

    /** Estado respecto a la zona habitual, o null si no hay zona definida. */
    fun zoneStatus(location: PatientLocation): String? {
        val zone = location.zone ?: return null
        val name = zone.label ?: "su zona habitual"
        return when (location.insideZone) {
            true -> "Dentro de $name"
            false -> "Fuera de $name" + (location.distanceFromZoneMeters?.let { " · a ${distance(it)}" } ?: "")
            null -> null
        }
    }

    /** Intent para ir hasta el paciente: navegación de Google Maps si existe, mapa genérico si no. */
    fun directionsIntents(latitude: Double, longitude: Double): List<Intent> = listOf(
        Intent(Intent.ACTION_VIEW, "google.navigation:q=$latitude,$longitude".toUri()).setPackage("com.google.android.apps.maps"),
        Intent(Intent.ACTION_VIEW, "geo:$latitude,$longitude?q=$latitude,$longitude".toUri()),
    )

    val radiusOptions = listOf(200, 500, 1000)
}
