package com.veiller.app.feature.caregiver.location

import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.veiller.app.core.model.PatientLocation
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon

/** Mapa de OpenStreetMap con la posición del paciente y su zona habitual. */
@Composable
fun OsmMap(location: PatientLocation, modifier: Modifier = Modifier, interactive: Boolean = true, zoom: Double = 16.0) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val map = remember { MapView(context).apply { setTileSource(TileSourceFactory.MAPNIK) } }
    DisposableEffect(map) {
        map.onResume()
        onDispose {
            map.onPause()
            map.onDetach()
        }
    }
    AndroidView(
        modifier = modifier,
        factory = {
            map.apply {
                setMultiTouchControls(interactive)
                if (!interactive) setOnTouchListener { _, _ -> true }
                controller.setZoom(zoom)
            }
        },
        update = { view ->
            val point = GeoPoint(location.latitude, location.longitude)
            view.overlays.clear()
            location.zone?.let { zone ->
                view.overlays.add(
                    Polygon(view).apply {
                        points = Polygon.pointsAsCircle(GeoPoint(zone.latitude, zone.longitude), zone.radiusMeters.toDouble())
                        fillPaint.color = Color.argb(40, 0x1D, 0x6B, 0x72)
                        outlinePaint.color = Color.argb(160, 0x1D, 0x6B, 0x72)
                        outlinePaint.strokeWidth = 4f
                    },
                )
            }
            view.overlays.add(Marker(view).apply {
                position = point
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                setInfoWindow(null)
            })
            view.controller.setCenter(point)
            view.invalidate()
        },
    )
}
