package com.veiller.app.feature.onboarding.watch

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.veiller.app.core.designsystem.component.BannerTone
import com.veiller.app.core.designsystem.component.ChipTone
import com.veiller.app.core.designsystem.component.InfoBanner
import com.veiller.app.core.designsystem.component.LinkButton
import com.veiller.app.core.designsystem.component.PrimaryButton
import com.veiller.app.core.designsystem.component.SecondaryButton
import com.veiller.app.core.designsystem.component.SectionHeader
import com.veiller.app.core.designsystem.component.StatusChip
import com.veiller.app.core.designsystem.component.StepProgress
import com.veiller.app.core.designsystem.component.VeillerCard
import com.veiller.app.core.designsystem.component.VeillerScreen
import com.veiller.app.core.designsystem.icon.VeillerIcons
import com.veiller.app.core.designsystem.theme.VeillerColors
import com.veiller.app.core.designsystem.theme.VeillerTheme
import com.veiller.app.core.model.HealthDataType
import com.veiller.app.core.ui.veillerViewModel
import com.veiller.app.data.health.HealthAvailability
import com.veiller.app.data.health.HealthMetric
import com.veiller.app.data.health.HealthSnapshot
import com.veiller.app.data.repository.ConsentRepository
import com.veiller.app.data.repository.HealthRepository
import com.veiller.app.data.sync.ScreenTimeSource
import com.veiller.app.feature.health.HealthAvailabilityBanner
import com.veiller.app.feature.health.UsageAccessBanner
import com.veiller.app.feature.health.openHealthConnectSettings
import com.veiller.app.feature.health.rememberHealthPermissionRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PermissionStatus(val label: String, val tone: ChipTone) {
    GRANTED("Concedido", ChipTone.Success),
    NO_DATA("Sin datos", ChipTone.Info),
    PENDING("Pendiente", ChipTone.Warning),
}

data class PermissionRow(val label: String, val status: PermissionStatus)

data class WatchConnectUiState(
    val availability: HealthAvailability = HealthAvailability.AVAILABLE,
    /** null mientras se lee Health Connect. */
    val watchConnected: Boolean? = null,
    val rows: List<PermissionRow> = emptyList(),
    val usageAccessMissing: Boolean = false,
    val permissionRequest: Set<String>? = null,
) {
    val hasPending: Boolean get() = rows.any { it.status == PermissionStatus.PENDING }
}

class WatchConnectViewModel(
    private val health: HealthRepository,
    private val consents: ConsentRepository,
    private val screenTime: ScreenTimeSource,
    private val locationGranted: () -> Boolean,
) : ViewModel() {
    private val _state = MutableStateFlow(WatchConnectUiState())
    val state: StateFlow<WatchConnectUiState> = _state

    fun refresh() {
        viewModelScope.launch {
            val availability = health.availability()
            val consented = consents.getConsents().getOrNull()?.filter { it.granted }?.mapTo(mutableSetOf()) { it.type }.orEmpty()
            val snapshot = if (availability == HealthAvailability.AVAILABLE) health.readToday() else null
            _state.update {
                it.copy(
                    availability = availability,
                    watchConnected = snapshot?.let { s -> s.lastWatchDataAt != null && !s.isWatchDataStale } ?: false,
                    rows = rowsOf(snapshot, consented),
                    usageAccessMissing = HealthDataType.SCREEN_TIME in consented && !screenTime.hasAccess(),
                )
            }
        }
    }

    fun requestPermissions() {
        val types = HealthDataType.entries.toSet()
        _state.update { it.copy(permissionRequest = health.permissionsFor(types)) }
    }

    fun onPermissionRequestShown() = _state.update { it.copy(permissionRequest = null) }

    private fun rowsOf(snapshot: HealthSnapshot?, consented: Set<HealthDataType>): List<PermissionRow> {
        val missing = snapshot?.missing.orEmpty()
        fun metricStatus(metric: HealthMetric<*>?) = when (metric) {
            is HealthMetric.Value<*> -> PermissionStatus.GRANTED
            HealthMetric.NotPermitted -> PermissionStatus.PENDING
            HealthMetric.NoData -> PermissionStatus.NO_DATA
            HealthMetric.ReadFailed, null -> PermissionStatus.PENDING
        }
        fun permissionOnly(type: HealthDataType) =
            if (snapshot == null || type in missing) PermissionStatus.PENDING else PermissionStatus.GRANTED
        return buildList {
            add(PermissionRow("Frecuencia cardíaca", metricStatus(snapshot?.heartRate)))
            add(PermissionRow("Sueño", metricStatus(snapshot?.sleep)))
            add(PermissionRow("Ubicación (teléfono)", if (locationGranted()) PermissionStatus.GRANTED else PermissionStatus.PENDING))
            if (HealthDataType.BLOOD_PRESSURE in consented) add(PermissionRow("Presión arterial", permissionOnly(HealthDataType.BLOOD_PRESSURE)))
            if (HealthDataType.SPO2 in consented) add(PermissionRow("SpO₂", permissionOnly(HealthDataType.SPO2)))
        }
    }
}

/** A4 · Conectar smartwatch (paso 2 de 3 del onboarding del adulto mayor). */
@Composable
fun WatchConnectScreen(onBack: (() -> Unit)?, onContinue: () -> Unit) {
    val context = LocalContext.current
    val viewModel = veillerViewModel { c, _ ->
        WatchConnectViewModel(c.healthRepository, c.consentRepository, c.screenTimeSource) { context.hasLocationPermission() }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val requestPermissions = rememberHealthPermissionRequest(onResult = viewModel::refresh)
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.permissionRequest) {
        state.permissionRequest?.let {
            viewModel.onPermissionRequestShown()
            requestPermissions(it)
        }
    }
    WatchConnectContent(
        state = state,
        onBack = onBack,
        onGrant = viewModel::requestPermissions,
        onOpenHealthConnect = { context.openHealthConnectSettings() },
        onContinue = onContinue,
    )
}

fun Context.hasLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

@Composable
fun WatchConnectContent(
    state: WatchConnectUiState,
    onBack: (() -> Unit)?,
    onGrant: () -> Unit,
    onOpenHealthConnect: () -> Unit,
    onContinue: () -> Unit,
) {
    VeillerScreen(
        title = "Conectar smartwatch",
        onBack = onBack,
        bottomBar = {
            PrimaryButton("Continuar", onClick = onContinue)
            LinkButton("Abrir Health Connect", onClick = onOpenHealthConnect)
        },
    ) {
        StepProgress(current = 2, total = 3, label = "Health Connect")
        Spacer(Modifier.height(16.dp))
        if (state.availability != HealthAvailability.AVAILABLE) {
            HealthAvailabilityBanner(state.availability)
            Spacer(Modifier.height(16.dp))
        }
        VeillerCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    VeillerIcons.Watch,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(VeillerColors.PrimaryContainer).padding(8.dp),
                    tint = VeillerColors.TextPrimary,
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Tu reloj", style = MaterialTheme.typography.titleSmall)
                    Text("Vía Health Connect", style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
                }
                when (state.watchConnected) {
                    true -> StatusChip("Conectado", tone = ChipTone.Success)
                    false -> StatusChip("Sin señal", tone = ChipTone.Warning)
                    null -> Unit
                }
            }
        }
        SectionHeader("Permisos de lectura")
        VeillerCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            state.rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = VeillerColors.Border)
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(row.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    StatusChip(row.status.label, tone = row.status.tone)
                }
            }
        }
        if (state.hasPending && state.availability == HealthAvailability.AVAILABLE) {
            Spacer(Modifier.height(12.dp))
            SecondaryButton("Conceder permisos pendientes", onClick = onGrant)
        }
        if (state.usageAccessMissing) {
            Spacer(Modifier.height(12.dp))
            UsageAccessBanner()
        }
        Spacer(Modifier.height(16.dp))
        InfoBanner(
            title = "Sincronización no inmediata",
            body = "El reloj envía datos a Health Connect por lotes; puede haber minutos de retraso. " +
                "Veiller no sustituye los servicios de emergencia.",
            tone = BannerTone.Warning,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun WatchConnectPreview() {
    VeillerTheme {
        WatchConnectContent(
            state = WatchConnectUiState(
                watchConnected = true,
                rows = listOf(
                    PermissionRow("Frecuencia cardíaca", PermissionStatus.GRANTED),
                    PermissionRow("Sueño", PermissionStatus.GRANTED),
                    PermissionRow("Ubicación (teléfono)", PermissionStatus.GRANTED),
                    PermissionRow("Presión arterial", PermissionStatus.NO_DATA),
                    PermissionRow("SpO₂", PermissionStatus.PENDING),
                ),
            ),
            onBack = {}, onGrant = {}, onOpenHealthConnect = {}, onContinue = {},
        )
    }
}
