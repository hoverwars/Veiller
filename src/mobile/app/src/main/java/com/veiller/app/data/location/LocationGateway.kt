package com.veiller.app.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import java.time.Instant
import kotlin.coroutines.resume

data class DevicePosition(val latitude: Double, val longitude: Double, val accuracyMeters: Int?, val at: Instant)

/** Lee la posición del teléfono con Fused Location. Sin permiso o sin señal devuelve null. */
class LocationGateway(private val context: Context) {

    val hasForegroundPermission: Boolean
        get() = granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    /** Con la app cerrada solo se puede leer con el permiso "todo el tiempo" (Android 10+). */
    val hasBackgroundPermission: Boolean
        get() = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q ||
            granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun current(): DevicePosition? {
        if (!hasForegroundPermission) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val priority = if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) Priority.PRIORITY_BALANCED_POWER_ACCURACY else Priority.PRIORITY_LOW_POWER
        val source = CancellationTokenSource()
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { source.cancel() }
            client.getCurrentLocation(priority, source.token)
                .addOnSuccessListener { location ->
                    cont.resume(location?.let { DevicePosition(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy.toInt() else null, Instant.ofEpochMilli(it.time)) })
                }
                .addOnFailureListener { cont.resume(null) }
        }
    }
}
