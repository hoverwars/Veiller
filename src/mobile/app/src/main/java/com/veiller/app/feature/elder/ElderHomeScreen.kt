package com.veiller.app.feature.elder

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.veiller.app.core.designsystem.component.InitialsAvatar
import com.veiller.app.core.designsystem.component.LinkButton
import com.veiller.app.core.designsystem.component.MetricCard
import com.veiller.app.core.designsystem.component.SectionHeader
import com.veiller.app.core.designsystem.component.VeillerCard
import com.veiller.app.core.designsystem.component.VeillerScreen
import com.veiller.app.core.designsystem.icon.VeillerIcons
import com.veiller.app.core.designsystem.theme.VeillerColors
import com.veiller.app.core.designsystem.theme.VeillerTheme
import com.veiller.app.core.model.Circle
import com.veiller.app.core.model.CircleMember
import com.veiller.app.core.model.ElderHome
import com.veiller.app.core.model.HealthDataType
import com.veiller.app.core.model.MemberRole
import com.veiller.app.core.ui.Format
import com.veiller.app.core.ui.dial
import com.veiller.app.core.ui.veillerViewModel
import com.veiller.app.data.health.HealthAvailability
import com.veiller.app.data.health.HealthMetric
import com.veiller.app.data.health.HealthSnapshot
import com.veiller.app.data.health.HeartRateReading
import com.veiller.app.data.health.SleepReading
import com.veiller.app.data.health.StepsReading
import com.veiller.app.data.repository.AuthRepository
import com.veiller.app.data.repository.CircleRepository
import com.veiller.app.data.repository.ElderRepository
import com.veiller.app.data.repository.ConsentRepository
import com.veiller.app.data.location.LocationGateway
import com.veiller.app.data.repository.HealthRepository
import com.veiller.app.data.repository.LocationRepository
import com.veiller.app.core.designsystem.component.BannerTone
import com.veiller.app.core.designsystem.component.InfoBanner
import com.veiller.app.core.designsystem.component.PrimaryButton
import com.veiller.app.data.sync.HealthSyncScheduler
import com.veiller.app.data.sync.ScreenTimeSource
import com.veiller.app.feature.health.UsageAccessBanner
import com.veiller.app.feature.circle.JoinRequestCard
import com.veiller.app.feature.health.HealthAvailabilityBanner
import com.veiller.app.feature.health.MissingHealthAccessBanner
import com.veiller.app.feature.health.rememberHealthPermissionRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

data class ElderHomeUiState(
    val firstName: String = "",
    val home: ElderHome? = null,
    val healthAvailability: HealthAvailability = HealthAvailability.AVAILABLE,
    /** Última lectura de Health Connect; null si no está disponible o aún no se leyó. */
    val health: HealthSnapshot? = null,
    val refreshingHealth: Boolean = false,
    /** Permisos de Health Connect por pedir: la UI abre el diálogo y avisa con onPermissionRequestShown. */
    val permissionRequest: Set<String>? = null,
    val loggedOut: Boolean = false,
    val error: String? = null,
    /** El círculo propio; null si aún no existe o no se pudo cargar. */
    val circle: Circle? = null,
    /** Tipos opcionales (SpO₂, presión) que el adulto mayor aceptó compartir: solo esos cuentan como "falta permiso". */
    val consentedOptional: Set<HealthDataType> = emptySet(),
    /** Falta el acceso especial a datos de uso (tiempo en pantalla). */
    val usageAccessMissing: Boolean = false,
    /** La ubicación solo se envía con la app cerrada si el permiso es "todo el tiempo". */
    val locationPermission: LocationPermission = LocationPermission.NONE,
    val helpDialog: Boolean = false,
    val sendingHelp: Boolean = false,
    val helpMessage: String? = null,
) {
    /** Tipos sin permiso según la última lectura (p. ej. un elder que inició sesión en un teléfono nuevo). */
    val missingHealth: Set<HealthDataType>
        get() = health?.missing.orEmpty().filterTo(mutableSetOf()) { it.required || it in consentedOptional }
}

enum class LocationPermission { NONE, WHILE_IN_USE, ALWAYS }

class ElderHomeViewModel(
    private val auth: AuthRepository,
    private val elder: ElderRepository,
    private val circles: CircleRepository,
    private val health: HealthRepository,
    private val consents: ConsentRepository,
    private val screenTime: ScreenTimeSource,
    private val sync: HealthSyncScheduler,
    private val locations: LocationRepository,
    private val gateway: LocationGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(ElderHomeUiState())
    val state: StateFlow<ElderHomeUiState> = _state

    fun refresh() {
        viewModelScope.launch { load() }
        refreshHealth()
        // Cada vez que se abre la pantalla se sube lo último sin esperar al ciclo de 15 minutos.
        sync.syncNow()
        _state.update { it.copy(usageAccessMissing = !screenTime.hasAccess(), locationPermission = locationPermission()) }
    }

    fun locationPermission() = when {
        !gateway.hasForegroundPermission -> LocationPermission.NONE
        !gateway.hasBackgroundPermission -> LocationPermission.WHILE_IN_USE
        else -> LocationPermission.ALWAYS
    }

    fun onLocationPermissionResult() = _state.update { it.copy(locationPermission = locationPermission()) }

    fun askToConfirmHelp(show: Boolean) = _state.update { it.copy(helpDialog = show) }

    fun helpMessageShown() = _state.update { it.copy(helpMessage = null) }

    /** Avisa a los cuidadores con la posición actual si hay permiso (si no, solo el aviso). */
    fun sendHelp() {
        if (_state.value.sendingHelp) return
        _state.update { it.copy(helpDialog = false, sendingHelp = true) }
        viewModelScope.launch {
            val position = gateway.current()
            locations.askForHelp(position?.latitude, position?.longitude, position?.accuracyMeters)
                .onSuccess { _state.update { it.copy(sendingHelp = false, helpMessage = "Avisamos a tus cuidadores") } }
                .onFailure { e -> _state.update { it.copy(sendingHelp = false, helpMessage = e.message ?: "No se pudo avisar. Llama a tus cuidadores") } }
        }
    }

    fun approve(requestId: String) = review { circleId -> circles.approveRequest(circleId, requestId) }

    fun reject(requestId: String) = review { circleId -> circles.rejectRequest(circleId, requestId) }

    private fun review(action: suspend (circleId: String) -> Result<Unit>) = viewModelScope.launch {
        val circleId = _state.value.circle?.id ?: return@launch
        val result = action(circleId)
        load()
        result.onFailure { e -> _state.update { it.copy(error = e.message) } }
    }

    private suspend fun load() {
        val name = auth.session.first()?.user?.firstName.orEmpty()
        _state.update { it.copy(firstName = name, error = null) }
        elder.getHome()
            .onSuccess { home -> _state.update { it.copy(home = home) } }
            .onFailure { e -> _state.update { it.copy(error = e.message) } }
        consents.getConsents().onSuccess { items ->
            val optional = items.filter { it.granted && !it.type.required }.mapTo(mutableSetOf()) { it.type }
            _state.update { it.copy(consentedOptional = optional) }
        }
        // Sin círculo (onboarding sin terminar) no hay solicitudes que mostrar.
        circles.ownCircleId().onSuccess { id ->
            circles.refreshCircle(id)
                .onSuccess {
                    val circle = circles.observeCircle(id).first()
                    _state.update { it.copy(circle = circle) }
                }
                .onFailure { e -> _state.update { it.copy(error = e.message) } }
        }
    }

    /** Lee Health Connect una vez. Sin polling: se llama al volver a la pantalla y con "Actualizar". */
    fun refreshHealth() {
        if (_state.value.refreshingHealth) return
        val availability = health.availability()
        _state.update { it.copy(healthAvailability = availability, refreshingHealth = true) }
        viewModelScope.launch {
            val snapshot = if (availability == HealthAvailability.AVAILABLE) health.readToday() else null
            _state.update { it.copy(health = snapshot, refreshingHealth = false) }
        }
    }

    fun requestHealthAccess(types: Set<HealthDataType>) =
        _state.update { it.copy(permissionRequest = health.permissionsFor(types)) }

    fun onPermissionRequestShown() = _state.update { it.copy(permissionRequest = null) }

    fun logout() = viewModelScope.launch {
        auth.logout()
        _state.update { it.copy(loggedOut = true) }
    }
}

/** C4 · Home del adulto mayor (sin el botón "Avisar a mis cuidadores"). */
@Composable
fun ElderHomeScreen(onOpenPermissions: () -> Unit, onLoggedOut: () -> Unit) {
    val viewModel = veillerViewModel { c, _ ->
        ElderHomeViewModel(
            c.authRepository, c.elderRepository, c.circleRepository, c.healthRepository,
            c.consentRepository, c.screenTimeSource, c.healthSyncScheduler, c.locationRepository, c.locationGateway,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val requestHealthPermissions = rememberHealthPermissionRequest(onResult = viewModel::refreshHealth)
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.permissionRequest) {
        state.permissionRequest?.let {
            viewModel.onPermissionRequestShown()
            requestHealthPermissions(it)
        }
    }
    LaunchedEffect(state.loggedOut) { if (state.loggedOut) onLoggedOut() }
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    LaunchedEffect(state.helpMessage) {
        state.helpMessage?.let { snackbar.showSnackbar(it); viewModel.helpMessageShown() }
    }
    // Android 11+ pide "todo el tiempo" en un segundo paso, separado del permiso mientras se usa la app.
    val requestBackground = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { viewModel.onLocationPermissionResult() }
    val requestForeground = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onLocationPermissionResult()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && viewModel.locationPermission() == LocationPermission.WHILE_IN_USE) {
            requestBackground.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }
    ElderHomeContent(
        state = state,
        snackbarHostState = snackbar,
        onRequestLocation = {
            if (state.locationPermission == LocationPermission.NONE) {
                requestForeground.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
            } else {
                requestBackground.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        },
        onAskHelp = { viewModel.askToConfirmHelp(true) },
        onConfirmHelp = viewModel::sendHelp,
        onDismissHelp = { viewModel.askToConfirmHelp(false) },
        onCall = { context.dial(it) },
        onOpenPermissions = onOpenPermissions,
        onRefreshHealth = viewModel::refreshHealth,
        onGrantHealth = viewModel::requestHealthAccess,
        onLogout = { viewModel.logout() },
        onApprove = { viewModel.approve(it) },
        onReject = { viewModel.reject(it) },
    )
}

@Composable
fun ElderHomeContent(
    state: ElderHomeUiState,
    onCall: (String) -> Unit,
    onOpenPermissions: () -> Unit,
    onRefreshHealth: () -> Unit,
    onGrantHealth: (Set<HealthDataType>) -> Unit,
    onLogout: () -> Unit,
    onApprove: (String) -> Unit = {},
    onReject: (String) -> Unit = {},
    snackbarHostState: androidx.compose.material3.SnackbarHostState? = null,
    onRequestLocation: () -> Unit = {},
    onAskHelp: () -> Unit = {},
    onConfirmHelp: () -> Unit = {},
    onDismissHelp: () -> Unit = {},
) {
    if (state.helpDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismissHelp,
            title = { Text("¿Avisar a tus cuidadores?") },
            text = { Text("Les enviaremos una alerta urgente con tu ubicación. Si es una emergencia, llama también al 123.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = onConfirmHelp) { Text("Sí, avisar") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = onDismissHelp) { Text("Cancelar") } },
        )
    }
    var menuOpen by remember { mutableStateOf(false) }
    VeillerScreen(
        title = "Hola, ${state.firstName}",
        actions = {
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Más opciones") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Cerrar sesión") }, onClick = { menuOpen = false; onLogout() })
                }
            }
        },
        snackbarHostState = snackbarHostState,
        bottomBar = {
            PrimaryButton(
                if (state.sendingHelp) "Avisando…" else "Avisar a mis cuidadores",
                onClick = onAskHelp,
                enabled = !state.sendingHelp,
            )
            LinkButton("Mis permisos", onClick = onOpenPermissions)
        },
    ) {
        val home = state.home
        state.error?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = VeillerColors.Danger)
            Spacer(Modifier.height(12.dp))
        }
        if (home == null) {
            if (state.error == null) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            return@VeillerScreen
        }
        state.circle?.let { circle ->
            circle.requestsForOwner.forEach { request ->
                JoinRequestCard(
                    request = request,
                    canApprove = true,
                    onApprove = { onApprove(request.id) },
                    onReject = { onReject(request.id) },
                    blockedReason = if (circle.isFull) "Límite del plan alcanzado. Mejora a Premium o retira a un cuidador." else null,
                )
                Spacer(Modifier.height(12.dp))
            }
        }
        if (state.healthAvailability != HealthAvailability.AVAILABLE) {
            HealthAvailabilityBanner(state.healthAvailability)
            Spacer(Modifier.height(12.dp))
        }
        val missing = state.missingHealth
        if (missing.isNotEmpty()) {
            MissingHealthAccessBanner(missing, onGrant = { onGrantHealth(missing) })
            Spacer(Modifier.height(12.dp))
        }
        if (state.locationPermission != LocationPermission.ALWAYS) {
            InfoBanner(
                title = "Permite la ubicación",
                body = if (state.locationPermission == LocationPermission.NONE) {
                    "Tus cuidadores podrán ver dónde estás si lo necesitas. Solo la comparten ellos."
                } else {
                    "Elige \"Permitir todo el tiempo\" para que funcione con la app cerrada."
                },
                tone = BannerTone.Warning,
            ) { LinkButton("Permitir ›", onClick = onRequestLocation) }
            Spacer(Modifier.height(12.dp))
        }
        if (state.usageAccessMissing) {
            UsageAccessBanner()
            Spacer(Modifier.height(12.dp))
        }
        StatusCard(home.lastSendMinutesAgo, home.watch.connected)
        Spacer(Modifier.height(12.dp))
        val health = state.health
        if (health != null) {
            WatchCard(health)
            Spacer(Modifier.height(12.dp))
            TodayHealthSection(health, onRefreshHealth, onGrant = { onGrantHealth(setOf(it)) })
            Spacer(Modifier.height(12.dp))
        }
        CaregiversCard(home.caregivers, onCall)
    }
}

@Composable
private fun StatusCard(lastSendMinutesAgo: Int?, watchConnected: Boolean) {
    val ok = watchConnected && lastSendMinutesAgo != null
    val container = if (ok) VeillerColors.SuccessContainer else VeillerColors.WarningContainer
    val border = if (ok) VeillerColors.SuccessBorder else VeillerColors.WarningBorder
    val accent = if (ok) VeillerColors.OnSuccessContainer else VeillerColors.OnWarningContainer
    val title = when {
        lastSendMinutesAgo == null -> "Aún no hay datos"
        !watchConnected -> "Revisa tu reloj"
        else -> "Todo en orden"
    }
    val detail = when {
        lastSendMinutesAgo == null -> "Todavía no se ha enviado ningún dato a tus cuidadores."
        !watchConnected -> "No recibimos señal de tu reloj.\nÚltimo envío: hace ${Format.ago(lastSendMinutesAgo)}."
        else -> "Tus cuidadores reciben tus datos.\nÚltimo envío: hace ${Format.ago(lastSendMinutesAgo)}."
    }
    VeillerCard(containerColor = container, borderColor = border) {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(VeillerColors.Surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (ok) Icons.Filled.Check else Icons.Filled.Warning, contentDescription = null, tint = accent, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, color = accent)
            Spacer(Modifier.height(6.dp))
            Text(detail, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }
}

/** Health Connect no expone batería ni conexión del reloj: solo cuándo llegó el último dato. */
@Composable
private fun WatchCard(health: HealthSnapshot) {
    VeillerCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(VeillerColors.PrimaryContainer), contentAlignment = Alignment.Center) {
                Icon(VeillerIcons.Watch, contentDescription = null, modifier = Modifier.size(20.dp), tint = VeillerColors.TextPrimary)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("Tu reloj", style = MaterialTheme.typography.titleSmall)
                val last = health.lastWatchDataAt
                Text(
                    if (last != null) "Últimos datos del reloj: ${Format.agoSince(last, health.readAt)}" else "Sin datos del reloj todavía",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeillerColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun TodayHealthSection(health: HealthSnapshot, onRefresh: () -> Unit, onGrant: (HealthDataType) -> Unit) {
    val zone = ZoneId.systemDefault()
    val now = health.readAt
    SectionHeader("Tus datos de hoy", trailing = { LinkButton("Actualizar", onClick = onRefresh) })
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HealthMetricCard(
            label = "Ritmo cardíaco",
            metric = health.heartRate,
            noDataText = "Aún no hay datos de ritmo cardíaco. Revisa que el monitoreo continuo esté activo en el reloj.",
            onGrant = { onGrant(HealthDataType.HEART_RATE) },
        ) { reading: HeartRateReading ->
            val measured = Format.measuredAt(reading.measuredAt, now, zone)
            MetricValue(
                value = reading.beatsPerMinute.toString(),
                unit = "lpm",
                // Una FC vieja (p. ej. solo de un entrenamiento) no significa que el reloj esté apagado.
                caption = if (reading.isOld(now)) "Última medición registrada: $measured" else "Medido $measured",
            )
        }
        HealthMetricCard(
            label = "Pasos de hoy",
            metric = health.steps,
            noDataText = "Aún no hay pasos registrados hoy.",
            onGrant = { onGrant(HealthDataType.STEPS) },
        ) { reading: StepsReading ->
            MetricValue(
                value = Format.count(reading.count),
                unit = "pasos",
                caption = reading.lastRecordAt?.let { "Último registro ${Format.measuredAt(it, now, zone)}" } ?: "Hoy",
            )
        }
        HealthMetricCard(
            label = "Sueño",
            metric = health.sleep,
            noDataText = "Aún no hay datos de sueño. Usa el reloj al dormir.",
            onGrant = { onGrant(HealthDataType.SLEEP) },
        ) { reading: SleepReading ->
            val end = Format.measuredAt(reading.end, now, zone)
            MetricValue(
                value = Format.sleep(reading.duration.toMinutes().toInt()),
                unit = null,
                caption = if (reading.isOld(now)) "Última sesión registrada: terminó $end" else "Te despertaste $end",
            )
        }
    }
}

/**
 * Las tarjetas no deciden si el reloj está sin datos: eso lo hace solo el encabezado,
 * con [HealthSnapshot.isWatchDataStale], para que nunca se contradigan.
 */
private data class MetricValue(val value: String, val unit: String?, val caption: String)

@Composable
private fun <T> HealthMetricCard(
    label: String,
    metric: HealthMetric<T>,
    noDataText: String,
    onGrant: () -> Unit,
    present: (T) -> MetricValue,
) {
    when (metric) {
        is HealthMetric.Value -> {
            val shown = present(metric.reading)
            MetricCard(label = label, value = shown.value, unit = shown.unit) {
                Spacer(Modifier.height(4.dp))
                Text(shown.caption, style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
            }
        }
        HealthMetric.NotPermitted -> MetricCard(label = label, value = EMPTY_VALUE) {
            Text("Veiller no tiene permiso para leer este dato.", style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
            LinkButton("Conceder acceso", onClick = onGrant)
        }
        HealthMetric.NoData -> MetricCard(label = label, value = EMPTY_VALUE) {
            Text(noDataText, style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
        }
        HealthMetric.ReadFailed -> MetricCard(label = label, value = EMPTY_VALUE) {
            Text("No se pudo leer el dato. Toca Actualizar para reintentar.", style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
        }
    }
}

private const val EMPTY_VALUE = "—"

@Composable
private fun CaregiversCard(caregivers: List<CircleMember>, onCall: (String) -> Unit) {
    VeillerCard {
        Text("Te cuidan", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        if (caregivers.isEmpty()) {
            Text("Aún no tienes cuidadores en tu círculo.", style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            caregivers.forEach { member ->
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    InitialsAvatar(member.initials, size = 36.dp)
                    Spacer(Modifier.width(12.dp))
                    val name = member.fullName.substringBefore(' ')
                    Text(member.relation?.let { "$name ($it)" } ?: name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    if (member.phone != null) {
                        IconButton(onClick = { onCall(member.phone) }) {
                            Icon(Icons.Filled.Phone, contentDescription = "Llamar a $name")
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ElderHomePreview() {
    val now = Instant.parse("2026-11-01T22:30:00Z")
    VeillerTheme {
        ElderHomeContent(
            state = ElderHomeUiState(
                firstName = "Rosa",
                home = ElderHome(
                    lastSendMinutesAgo = 8,
                    watch = com.veiller.app.core.model.WatchStatus(connected = true, batteryPercent = null),
                    caregivers = listOf(
                        CircleMember("1", "Laura Gómez", MemberRole.ADMIN, relation = "hija", phone = "300"),
                        CircleMember("2", "Juan Rodríguez", MemberRole.CAREGIVER, relation = "sobrino", phone = "310"),
                    ),
                ),
                health = HealthSnapshot(
                    heartRate = HealthMetric.Value(HeartRateReading(145, now.minus(Duration.ofHours(8)), PREVIEW_SOURCE)),
                    steps = HealthMetric.Value(StepsReading(8894, now.minus(Duration.ofHours(9)), setOf(PREVIEW_SOURCE))),
                    sleep = HealthMetric.NoData,
                    lastWatchDataAt = now.minus(Duration.ofMinutes(20)),
                    missing = emptySet(),
                    readAt = now,
                ),
            ),
            onCall = {}, onOpenPermissions = {}, onRefreshHealth = {}, onGrantHealth = {}, onLogout = {},
        )
    }
}

private const val PREVIEW_SOURCE = "com.example.reloj"
