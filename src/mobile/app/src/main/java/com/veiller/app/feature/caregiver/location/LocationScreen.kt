package com.veiller.app.feature.caregiver.location

import android.content.ActivityNotFoundException
import android.content.Context
import android.location.Geocoder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.veiller.app.core.designsystem.component.LinkButton
import com.veiller.app.core.designsystem.component.PrimaryButton
import com.veiller.app.core.designsystem.component.SecondaryButton
import com.veiller.app.core.designsystem.component.StatusChip
import com.veiller.app.core.designsystem.component.ChipTone
import com.veiller.app.core.designsystem.component.VeillerCard
import com.veiller.app.core.designsystem.component.VeillerScreen
import com.veiller.app.core.designsystem.theme.VeillerColors
import com.veiller.app.core.designsystem.theme.VeillerTheme
import com.veiller.app.core.model.PatientLocation
import com.veiller.app.core.model.Zone
import com.veiller.app.core.ui.veillerViewModel
import com.veiller.app.data.repository.LocationRepository
import com.veiller.app.navigation.LocationRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.Instant
import kotlin.coroutines.resume

data class LocationUiState(
    val loading: Boolean = true,
    val location: PatientLocation? = null,
    val address: String? = null,
    val error: String? = null,
    val message: String? = null,
)

/** Dirección legible de unas coordenadas con el Geocoder del sistema (necesita Google Play services); null si no hay. */
suspend fun reverseGeocode(context: Context, latitude: Double, longitude: Double): String? {
    if (!Geocoder.isPresent()) return null
    val geocoder = Geocoder(context, java.util.Locale("es", "CO"))
    fun format(a: android.location.Address?) = a?.getAddressLine(0)
    return runCatching {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(latitude, longitude, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<android.location.Address>) = cont.resume(format(addresses.firstOrNull()))
                    override fun onError(errorMessage: String?) = cont.resume(null)
                })
            }
        } else {
            @Suppress("DEPRECATION")
            withContext(Dispatchers.IO) { format(geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()) }
        }
    }.getOrNull()
}

class LocationViewModel(handle: SavedStateHandle, private val repository: LocationRepository) : ViewModel() {
    val circleId = handle.toRoute<LocationRoute>().circleId
    private val _state = MutableStateFlow(LocationUiState())
    val state: StateFlow<LocationUiState> = _state

    fun refresh(context: Context) {
        viewModelScope.launch {
            repository.getLocation(circleId)
                .onSuccess { location ->
                    _state.update { it.copy(loading = false, location = location, error = null) }
                    location?.let { l ->
                        val address = reverseGeocode(context, l.latitude, l.longitude)
                        _state.update { it.copy(address = address) }
                    }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.message) } }
        }
    }

    /** "Usar su ubicación actual como zona": solo el administrador (el servidor lo valida). */
    fun setZoneHere(radius: Int, context: Context) {
        val location = _state.value.location ?: return
        viewModelScope.launch {
            repository.setZone(circleId, Zone(location.latitude, location.longitude, radius, "Casa"))
                .onSuccess { _state.update { it.copy(message = "Zona guardada") }; refresh(context) }
                .onFailure { e -> _state.update { it.copy(message = e.message) } }
        }
    }

    fun clearZone(context: Context) {
        viewModelScope.launch {
            repository.clearZone(circleId)
                .onSuccess { _state.update { it.copy(message = "Zona eliminada") }; refresh(context) }
                .onFailure { e -> _state.update { it.copy(message = e.message) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

/** B6 · Ubicación del paciente (OpenStreetMap). */
@Composable
fun LocationScreen(onBack: () -> Unit) {
    val viewModel = veillerViewModel { c, handle -> LocationViewModel(handle, c.locationRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.refresh(context)
        onPauseOrDispose { }
    }
    LocationContent(
        state, onBack,
        onDirections = { location ->
            val intents = LocationText.directionsIntents(location.latitude, location.longitude)
            for (intent in intents) {
                try {
                    context.startActivity(intent); break
                } catch (_: ActivityNotFoundException) {
                    // Pasa al siguiente intent.
                }
            }
        },
        onSetZone = { viewModel.setZoneHere(it, context) },
        onClearZone = { viewModel.clearZone(context) },
    )
}

@Composable
fun LocationContent(
    state: LocationUiState,
    onBack: () -> Unit,
    onDirections: (PatientLocation) -> Unit,
    onSetZone: (Int) -> Unit,
    onClearZone: () -> Unit,
) {
    var radius by remember { mutableIntStateOf(500) }
    VeillerScreen(title = "Ubicación", onBack = onBack) {
        state.message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = VeillerColors.OnSuccessContainer)
            Spacer(Modifier.height(8.dp))
        }
        val location = state.location
        when {
            state.loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            state.error != null -> Text(state.error, color = VeillerColors.Danger)
            location == null -> Text(
                "Aún no hay ubicación. Se muestra cuando el teléfono del paciente la envía y mientras él lo permita.",
                style = MaterialTheme.typography.bodyMedium,
                color = VeillerColors.TextSecondary,
            )
            else -> {
                OsmMap(location, Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(16.dp)))
                Spacer(Modifier.height(12.dp))
                VeillerCard {
                    state.address?.let { Text(it, style = MaterialTheme.typography.titleSmall); Spacer(Modifier.height(4.dp)) }
                    Text(LocationText.freshness(location), style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
                    LocationText.zoneStatus(location)?.let {
                        Spacer(Modifier.height(8.dp))
                        StatusChip(it, tone = if (location.insideZone == true) ChipTone.Success else ChipTone.Warning)
                    }
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Cómo llegar", onClick = { onDirections(location) })
                Spacer(Modifier.height(20.dp))
                Text("Zona habitual", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Si sale de la zona un rato, te avisamos. Solo el administrador puede cambiarla.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeillerColors.TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocationText.radiusOptions.forEach { option ->
                        FilterChip(selected = radius == option, onClick = { radius = option }, label = { Text(LocationText.distance(option)) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Usar su ubicación actual como zona", onClick = { onSetZone(radius) })
                if (location.zone != null) LinkButton("Quitar zona", onClick = onClearZone)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LocationPreview() {
    VeillerTheme {
        Column(Modifier.fillMaxWidth()) {
            LocationContent(
                LocationUiState(
                    loading = false,
                    location = PatientLocation(4.6, -74.07, 20, Instant.now(), 8, Zone(4.6, -74.07, 500, "Casa"), true, 120),
                    address = "Carrera 7 #12-34, Bogotá",
                ),
                onBack = {}, onDirections = {}, onSetZone = {}, onClearZone = {},
            )
        }
    }
}
