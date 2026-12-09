package com.veiller.app.feature.caregiver.alerts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.veiller.app.core.designsystem.component.LinkButton
import com.veiller.app.core.designsystem.component.PrimaryButton
import com.veiller.app.core.designsystem.component.SecondaryButton
import com.veiller.app.core.designsystem.component.VeillerCard
import com.veiller.app.core.designsystem.component.VeillerScreen
import com.veiller.app.core.designsystem.theme.VeillerColors
import com.veiller.app.core.designsystem.theme.VeillerTheme
import com.veiller.app.core.model.Alert
import com.veiller.app.core.model.AlertResolution
import com.veiller.app.core.model.AlertSeverity
import com.veiller.app.core.model.AlertStatus
import com.veiller.app.core.model.AlertType
import com.veiller.app.core.ui.dial
import com.veiller.app.core.ui.veillerViewModel
import com.veiller.app.data.repository.AlertRepository
import com.veiller.app.navigation.AlertDetailRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

/** Número de emergencias de la maqueta (Colombia). */
const val EMERGENCY_NUMBER = "123"

data class AlertDetailUiState(
    val alert: Alert? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** La alerta quedó resuelta con esta acción: la pantalla vuelve atrás. */
    val done: Boolean = false,
)

class AlertDetailViewModel(handle: SavedStateHandle, private val repository: AlertRepository) : ViewModel() {
    private val route = handle.toRoute<AlertDetailRoute>()
    private val _state = MutableStateFlow(AlertDetailUiState())
    val state: StateFlow<AlertDetailUiState> = _state

    init {
        viewModelScope.launch {
            repository.getAlert(route.circleId, route.alertId)
                .onSuccess { alert ->
                    _state.update { it.copy(alert = alert) }
                    // Abrirla cuenta como "vista": deja de figurar como nueva.
                    if (alert.status == AlertStatus.NEW) repository.markSeen(route.circleId, route.alertId)
                }
                .onFailure { e -> _state.update { it.copy(error = e.message) } }
        }
    }

    fun resolve(resolution: AlertResolution) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            repository.resolve(route.circleId, route.alertId, resolution)
                .onSuccess {
                    repository.refreshAlerts()
                    _state.update { it.copy(busy = false, done = true) }
                }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.message) } }
        }
    }
}

/** B3 · Alerta crítica. */
@Composable
fun AlertDetailScreen(onBack: () -> Unit) {
    val viewModel = veillerViewModel { c, handle -> AlertDetailViewModel(handle, c.alertRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.done) { if (state.done) onBack() }
    AlertDetailContent(
        state = state,
        onBack = onBack,
        onCall = { context.dial(it) },
        onResolve = viewModel::resolve,
    )
}

@Composable
fun AlertDetailContent(
    state: AlertDetailUiState,
    onBack: () -> Unit,
    onCall: (String) -> Unit,
    onResolve: (AlertResolution) -> Unit,
) {
    val alert = state.alert
    val critical = alert?.severity == AlertSeverity.CRITICAL
    Box(Modifier.background(if (critical) VeillerColors.DangerContainer else VeillerColors.Background)) {
        VeillerScreen(
            title = "Alerta",
            onBack = onBack,
            bottomBar = if (alert == null) null else {
                {
                    alert.patientPhone?.let { phone ->
                        PrimaryButton("Llamar a ${alert.patientFirstName}", onClick = { onCall(phone) })
                    }
                    SecondaryButton("Llamar a emergencias · $EMERGENCY_NUMBER", onClick = { onCall(EMERGENCY_NUMBER) })
                    if (alert.isOpen) {
                        SecondaryButton("Marcar como atendida", onClick = { onResolve(AlertResolution.ATTENDED) }, enabled = !state.busy)
                        LinkButton("Fue una falsa alarma", onClick = { onResolve(AlertResolution.FALSE_ALARM) })
                    }
                }
            },
        ) {
            state.error?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = VeillerColors.Danger)
                Spacer(Modifier.height(12.dp))
            }
            if (alert == null) {
                if (state.error == null) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                return@VeillerScreen
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(VeillerColors.Surface), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = VeillerColors.Danger, modifier = Modifier.size(36.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    when (alert.severity) {
                        AlertSeverity.CRITICAL -> "ALERTA CRÍTICA"
                        AlertSeverity.WARNING -> "ALERTA"
                        AlertSeverity.INFO -> "AVISO"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = VeillerColors.Danger,
                )
                Text(alert.patientName, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(AlertText.sentence(alert), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(20.dp))
            VeillerCard {
                DetailRow("Detectada", AlertText.detectedAt(alert))
                DetailRow("Notificados", alert.notified.joinToString(", ").ifEmpty { "—" })
                DetailRow("Estado", AlertText.statusLabel(alert), valueColor = if (alert.isOpen) VeillerColors.Danger else VeillerColors.OnSuccessContainer)
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color = VeillerColors.TextPrimary) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = VeillerColors.TextSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall, color = valueColor)
    }
}

@Preview(showBackground = true)
@Composable
private fun AlertDetailPreview() {
    VeillerTheme {
        AlertDetailContent(
            state = AlertDetailUiState(
                Alert(
                    "1", "c1", AlertType.HEART_RATE_HIGH, AlertStatus.NEW, Instant.parse("2026-12-08T14:32:00Z"), null, 128,
                    AlertSeverity.CRITICAL, null, null, "Rosa Martínez", "300", listOf("Laura", "Juan"),
                ),
            ),
            onBack = {}, onCall = {}, onResolve = {},
        )
    }
}
