package com.veiller.app.feature.caregiver.alerts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.veiller.app.core.designsystem.component.ChipTone
import com.veiller.app.core.designsystem.component.StatusChip
import com.veiller.app.core.designsystem.component.VeillerCard
import com.veiller.app.core.designsystem.component.VeillerScreen
import com.veiller.app.core.designsystem.theme.VeillerColors
import com.veiller.app.core.designsystem.theme.VeillerTheme
import com.veiller.app.core.model.Alert
import com.veiller.app.core.model.AlertFilter
import com.veiller.app.core.model.AlertResolution
import com.veiller.app.core.model.AlertSeverity
import com.veiller.app.core.model.AlertStatus
import com.veiller.app.core.model.AlertType
import com.veiller.app.core.ui.veillerViewModel
import com.veiller.app.data.repository.AlertRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant

data class AlertsUiState(
    /** null mientras se carga. */
    val alerts: List<Alert>? = null,
    val filter: AlertFilter = AlertFilter.ALL,
    /** Círculo elegido en el filtro "Paciente"; null = todos. */
    val circleId: String? = null,
    val error: String? = null,
) {
    val visible: List<Alert>? get() = alerts?.filter { AlertText.matches(it, filter, circleId) }

    /** Pacientes con alertas, para el menú "Paciente". */
    val patients: List<Pair<String, String>>
        get() = alerts.orEmpty().distinctBy { it.circleId }.map { it.circleId to it.patientFirstName }
}

class AlertsViewModel(private val repository: AlertRepository) : ViewModel() {
    private val filter = MutableStateFlow(AlertFilter.ALL)
    private val circle = MutableStateFlow<String?>(null)
    private val error = MutableStateFlow<String?>(null)

    val state: StateFlow<AlertsUiState> =
        combine(repository.observeAlerts(), filter, circle, error) { alerts, f, c, e -> AlertsUiState(alerts, f, c, e) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlertsUiState())

    fun refresh() = viewModelScope.launch {
        error.value = null
        repository.refreshAlerts().onFailure { error.value = it.message }
    }

    fun onFilter(value: AlertFilter) {
        filter.value = value
    }

    fun onPatient(circleId: String?) {
        circle.value = circleId
    }
}

/** B4 · Alertas. */
@Composable
fun AlertsScreen(onOpenAlert: (circleId: String, alertId: String) -> Unit) {
    val viewModel = veillerViewModel { c, _ -> AlertsViewModel(c.alertRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    AlertsContent(state, viewModel::onFilter, viewModel::onPatient, onOpenAlert)
}

@Composable
fun AlertsContent(
    state: AlertsUiState,
    onFilter: (AlertFilter) -> Unit,
    onPatient: (String?) -> Unit,
    onOpenAlert: (circleId: String, alertId: String) -> Unit,
    now: Instant = Instant.now(),
) {
    VeillerScreen(title = "Alertas") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AlertFilter.entries.forEach { filter ->
                FilterPill(filter.label, selected = state.filter == filter, onClick = { onFilter(filter) })
            }
            PatientPill(state, onPatient)
        }
        Spacer(Modifier.height(12.dp))
        state.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = VeillerColors.Danger)
            Spacer(Modifier.height(12.dp))
        }
        val alerts = state.visible
        if (alerts == null) {
            if (state.error == null) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            return@VeillerScreen
        }
        if (alerts.isEmpty()) {
            Text("No hay alertas.", style = MaterialTheme.typography.bodyMedium, color = VeillerColors.TextSecondary)
            return@VeillerScreen
        }
        alerts.groupBy { AlertText.dayLabel(it.openedAt, now) }.forEach { (day, items) ->
            Text(day, style = MaterialTheme.typography.labelLarge, color = VeillerColors.TextSecondary, modifier = Modifier.padding(vertical = 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEach { alert -> AlertRow(alert, onClick = { onOpenAlert(alert.circleId, alert.id) }) }
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit, trailing: String = "") {
    val container = if (selected) VeillerColors.Primary else VeillerColors.NeutralChip
    val content = if (selected) Color.White else VeillerColors.TextPrimary
    Text(
        label + trailing,
        style = MaterialTheme.typography.labelLarge,
        color = content,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(container).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun PatientPill(state: AlertsUiState, onPatient: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selected = state.patients.firstOrNull { it.first == state.circleId }
    Box {
        FilterPill(selected?.second ?: "Paciente", selected = selected != null, onClick = { open = true }, trailing = " ▾")
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Todos") }, onClick = { open = false; onPatient(null) })
            state.patients.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onPatient(id) })
            }
        }
    }
}

@Composable
private fun AlertRow(alert: Alert, onClick: () -> Unit) {
    val resolved = alert.status == AlertStatus.RESOLVED
    val (container, icon, tint) = when {
        resolved -> Triple(VeillerColors.SuccessContainer, Icons.Filled.Check, VeillerColors.OnSuccessContainer)
        alert.severity == AlertSeverity.CRITICAL -> Triple(VeillerColors.DangerContainer, Icons.Filled.Warning, VeillerColors.Danger)
        else -> Triple(VeillerColors.WarningContainer, Icons.Filled.Warning, VeillerColors.OnWarningContainer)
    }
    VeillerCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
                Icon(icon as ImageVector, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${alert.patientFirstName} · ${AlertText.title(alert.type)}", style = MaterialTheme.typography.titleSmall)
                Text(AlertText.detail(alert), style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
                Spacer(Modifier.height(6.dp))
                StatusChip(
                    AlertText.statusLabel(alert),
                    tone = when {
                        resolved -> ChipTone.Success
                        alert.severity == AlertSeverity.CRITICAL -> ChipTone.Danger
                        else -> ChipTone.Warning
                    },
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AlertsPreview() {
    val now = Instant.parse("2026-12-08T15:00:00Z")
    VeillerTheme {
        AlertsContent(
            state = AlertsUiState(
                alerts = listOf(
                    Alert("1", "c1", AlertType.HEART_RATE_HIGH, AlertStatus.NEW, now.minusSeconds(600), null, 128, AlertSeverity.CRITICAL, null, null, "Rosa Martínez", "300", listOf("Laura", "Juan")),
                    Alert("2", "c3", AlertType.NO_SYNC, AlertStatus.NEW, now.minusSeconds(900), null, 180, AlertSeverity.WARNING, null, null, "Elena Gómez", null, listOf("Laura")),
                    Alert("3", "c2", AlertType.SLEEP_LOW, AlertStatus.RESOLVED, now.minusSeconds(90_000), now, 180, AlertSeverity.INFO, AlertResolution.ATTENDED, "Juan Rodríguez", "Carlos Ruiz", null, listOf("Juan")),
                ),
            ),
            onFilter = {}, onPatient = {}, onOpenAlert = { _, _ -> }, now = now,
        )
    }
}
