package com.veiller.app.feature.caregiver.patient

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import com.veiller.app.core.designsystem.component.VeillerCard
import com.veiller.app.core.model.Insight
import com.veiller.app.core.model.PatientLocation
import com.veiller.app.data.repository.LocationRepository
import com.veiller.app.feature.caregiver.location.LocationText
import com.veiller.app.feature.caregiver.location.OsmMap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.veiller.app.core.designsystem.component.ChipTone
import com.veiller.app.core.designsystem.component.MetricCard
import com.veiller.app.core.designsystem.component.SecondaryButton
import com.veiller.app.core.designsystem.component.StatusChip
import com.veiller.app.core.designsystem.component.VeillerScreen
import com.veiller.app.core.designsystem.theme.VeillerColors
import com.veiller.app.core.designsystem.theme.VeillerTheme
import com.veiller.app.core.model.Alert
import com.veiller.app.core.model.AlertSeverity
import com.veiller.app.core.model.PatientSummary
import com.veiller.app.core.model.PlanTier
import com.veiller.app.core.ui.Format
import com.veiller.app.core.ui.veillerViewModel
import com.veiller.app.data.repository.AlertRepository
import com.veiller.app.data.repository.PatientRepository
import com.veiller.app.feature.caregiver.MetricState
import com.veiller.app.feature.caregiver.PatientStatus
import com.veiller.app.feature.caregiver.alerts.AlertText
import com.veiller.app.navigation.PatientDetailRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PatientDetailViewModel(
    handle: SavedStateHandle,
    private val patients: PatientRepository,
    private val alerts: AlertRepository,
    private val locations: LocationRepository,
) : ViewModel() {
    val circleId = handle.toRoute<PatientDetailRoute>().circleId
    private val _patient = MutableStateFlow<PatientSummary?>(null)
    val patient: StateFlow<PatientSummary?> = _patient
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    /** Alertas del círculo de este paciente. */
    val circleAlerts: StateFlow<List<Alert>> =
        alerts.observeAlerts().map { list -> list.orEmpty().filter { it.circleId == circleId } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _location = MutableStateFlow<PatientLocation?>(null)
    val location: StateFlow<PatientLocation?> = _location

    fun refresh() = viewModelScope.launch {
        _error.value = null
        // La ubicación es opcional: sin ella la ficha se muestra igual.
        locations.getLocation(circleId).onSuccess { _location.value = it }
        patients.getPatient(circleId)
            .onSuccess { _patient.value = it }
            .onFailure { _error.value = it.message }
        alerts.refreshAlerts()
    }
}

/** B2 · Detalle del paciente: estados, alerta activa y métricas. */
@Composable
fun PatientDetailScreen(
    onBack: () -> Unit,
    onOpenHistory: (String) -> Unit,
    onOpenLocation: (String) -> Unit,
    onOpenCircle: (String) -> Unit,
    onOpenAlert: (circleId: String, alertId: String) -> Unit,
) {
    val viewModel = veillerViewModel { c, handle -> PatientDetailViewModel(handle, c.patientRepository, c.alertRepository, c.locationRepository) }
    val patient by viewModel.patient.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val alerts by viewModel.circleAlerts.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    PatientDetailContent(
        patient = patient,
        alerts = alerts,
        location = location,
        onOpenLocation = { onOpenLocation(viewModel.circleId) },
        error = error,
        onBack = onBack,
        onOpenAlert = { alert -> onOpenAlert(alert.circleId, alert.id) },
        onOpenHistory = { onOpenHistory(viewModel.circleId) },
        onOpenCircle = { onOpenCircle(viewModel.circleId) },
    )
}

@Composable
fun PatientDetailContent(
    patient: PatientSummary?,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenCircle: () -> Unit,
    error: String? = null,
    alerts: List<Alert> = emptyList(),
    onOpenAlert: (Alert) -> Unit = {},
    location: PatientLocation? = null,
    onOpenLocation: () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    VeillerScreen(
        title = patient?.fullName.orEmpty(),
        onBack = onBack,
        actions = {
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Más opciones") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Ver círculo") }, onClick = { menuOpen = false; onOpenCircle() })
                }
            }
        },
        bottomBar = if (patient != null) {
            { SecondaryButton("Ver histórico y análisis", onClick = onOpenHistory) }
        } else {
            null
        },
    ) {
        if (patient == null) {
            if (error != null) Text(error, color = VeillerColors.Danger)
            else CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            return@VeillerScreen
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PatientStatus.activeAlert(patient.circleId, alerts)?.let { active ->
                Box(Modifier.clickable { onOpenAlert(active) }) {
                    StatusChip(
                        "Alerta activa · ${AlertText.title(active.type)}",
                        tone = if (active.severity == AlertSeverity.CRITICAL) ChipTone.Danger else ChipTone.Warning,
                    )
                }
            }
            StatusChip(
                patient.lastSyncMinutesAgo?.let { "Sincronizado hace ${Format.ago(it)}" } ?: "Sin sincronizar",
                tone = ChipTone.Neutral,
            )
            patient.batteryPercent?.let { StatusChip("Batería $it %", tone = ChipTone.Neutral) }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard("Frec. cardíaca", patient.heartRateBpm?.toString() ?: "—", Modifier.weight(1f), unit = patient.heartRateBpm?.let { "lpm" }, state = PatientStatus.heartRate(patient, alerts).chip())
            MetricCard("Sueño", Format.sleepClock(patient.sleepMinutes), Modifier.weight(1f), unit = patient.sleepMinutes?.let { "h" }, state = PatientStatus.sleep(patient, alerts).chip())
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard("SpO₂", patient.spo2Percent?.toString() ?: "—", Modifier.weight(1f), unit = patient.spo2Percent?.let { "%" }, state = PatientStatus.spo2(patient, alerts).chip())
            MetricCard("Presión", patient.bloodPressure ?: "—", Modifier.weight(1f), state = PatientStatus.bloodPressure(patient, alerts).chip())
        }
        if (patient.insights.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            InsightsCard(patient.insights)
        }
        Spacer(Modifier.height(12.dp))
        LocationCard(location, onOpenLocation)
    }
}

@Composable
private fun InsightsCard(insights: List<Insight>) {
    VeillerCard {
        Text("Análisis del día", style = MaterialTheme.typography.titleMedium)
        insights.forEach { insight ->
            Spacer(Modifier.height(8.dp))
            Text(
                "• " + InsightText.sentence(insight),
                style = MaterialTheme.typography.bodyMedium,
                color = if (InsightText.isConcerning(insight)) VeillerColors.OnWarningContainer else VeillerColors.TextPrimary,
            )
        }
    }
}

@Composable
private fun LocationCard(location: PatientLocation?, onOpen: () -> Unit) {
    VeillerCard(onClick = onOpen) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Ubicación", style = MaterialTheme.typography.titleMedium)
            Text("Ver mapa ›", style = MaterialTheme.typography.labelLarge, color = VeillerColors.Primary)
        }
        Spacer(Modifier.height(8.dp))
        if (location == null) {
            Text("Sin ubicación todavía.", style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
        } else {
            OsmMap(location, Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)), interactive = false, zoom = 15.0)
            Spacer(Modifier.height(8.dp))
            Text(LocationText.freshness(location), style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
            LocationText.zoneStatus(location)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private fun MetricState.chip(): Pair<String, ChipTone> = label to when (this) {
    MetricState.ALERT -> ChipTone.Danger
    MetricState.REVIEW -> ChipTone.Warning
    MetricState.NORMAL -> ChipTone.Success
    MetricState.NO_DATA -> ChipTone.Info
}

@Preview(showBackground = true)
@Composable
private fun PatientDetailPreview() {
    VeillerTheme {
        PatientDetailContent(
            patient = PatientSummary("1", "Rosa Martínez", 78, PlanTier.FREE, 2, 128, 310, 96, null, 42, 8),
            onBack = {}, onOpenHistory = {}, onOpenCircle = {},
        )
    }
}
