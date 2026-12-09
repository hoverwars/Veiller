package com.veiller.app.feature.circle.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.veiller.app.core.designsystem.component.BannerTone
import com.veiller.app.core.designsystem.component.InfoBanner
import com.veiller.app.core.designsystem.component.InitialsAvatar
import com.veiller.app.core.designsystem.component.LinkButton
import com.veiller.app.core.designsystem.component.PrimaryButton
import com.veiller.app.core.designsystem.component.StatusChip
import com.veiller.app.core.designsystem.component.VeillerCard
import com.veiller.app.core.designsystem.component.VeillerScreen
import com.veiller.app.core.designsystem.theme.VeillerColors
import com.veiller.app.core.designsystem.theme.VeillerTheme
import com.veiller.app.core.model.Circle
import com.veiller.app.core.model.CircleMember
import com.veiller.app.core.model.JoinRequest
import com.veiller.app.core.model.MemberRole
import com.veiller.app.core.model.PatientSummary
import com.veiller.app.core.model.PlanTier
import com.veiller.app.core.ui.Format
import com.veiller.app.core.ui.veillerViewModel
import com.veiller.app.data.repository.AuthRepository
import com.veiller.app.data.repository.CircleRepository
import com.veiller.app.data.repository.PatientRepository
import com.veiller.app.data.repository.PlanRepository
import com.veiller.app.feature.premium.Billing
import com.veiller.app.feature.premium.PlanText
import com.veiller.app.feature.premium.SimulatedPaymentDialog
import com.veiller.app.feature.circle.JoinRequestCard
import com.veiller.app.feature.circle.displayName
import com.veiller.app.feature.circle.planName
import com.veiller.app.navigation.CircleDetailRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// ---------- Pestaña Círculo: lista de círculos ----------

class CirclesViewModel(private val repository: PatientRepository) : ViewModel() {
    val patients: StateFlow<List<PatientSummary>?> = repository.observePatients()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun refresh() = viewModelScope.launch {
        _error.value = null
        repository.refreshPatients().onFailure { _error.value = it.message }
    }
}

/** Lista mínima para elegir círculo desde la barra inferior (no está en los mockups). */
@Composable
fun CirclesScreen(onOpenCircle: (String) -> Unit) {
    val viewModel = veillerViewModel { c, _ -> CirclesViewModel(c.patientRepository) }
    val patients by viewModel.patients.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    VeillerScreen(title = "Mis círculos") {
        error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = VeillerColors.Danger)
            Spacer(Modifier.height(12.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            patients.orEmpty().forEach { patient ->
                VeillerCard(onClick = { onOpenCircle(patient.circleId) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InitialsAvatar(patient.initials)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Círculo de ${patient.fullName.substringBefore(' ')}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${patient.plan.planName()} · ${Format.caregivers(patient.caregiverCount)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = VeillerColors.TextSecondary,
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = VeillerColors.TextSecondary)
                    }
                }
            }
        }
    }
}

// ---------- C1 · Círculo ----------

data class CircleUiState(
    val circle: Circle? = null,
    val currentUserId: String? = null,
    val message: String? = null,
    val loadError: String? = null,
    val busy: Boolean = false,
) {
    val isAdmin: Boolean get() = circle?.admin?.userId == currentUserId
    val isSponsor: Boolean get() = circle?.sponsor?.userId == currentUserId
}

class CircleViewModel(
    handle: SavedStateHandle,
    private val circles: CircleRepository,
    auth: AuthRepository,
    private val plans: PlanRepository,
) : ViewModel() {
    private val circleId = handle.toRoute<CircleDetailRoute>().circleId
    private val message = MutableStateFlow<String?>(null)
    private val loadError = MutableStateFlow<String?>(null)
    private val busy = MutableStateFlow(false)

    val state: StateFlow<CircleUiState> =
        combine(circles.observeCircle(circleId), auth.session, message, loadError, busy) { circle, session, msg, error, working ->
            CircleUiState(circle, session?.user?.id, msg, error, working)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CircleUiState())

    fun refresh() = viewModelScope.launch {
        loadError.value = null
        circles.refreshCircle(circleId).onFailure { loadError.value = it.message }
    }

    fun approve(requestId: String) = viewModelScope.launch {
        circles.approveRequest(circleId, requestId).onFailure { message.value = it.message }
    }

    fun reject(requestId: String) = viewModelScope.launch {
        circles.rejectRequest(circleId, requestId).onFailure { message.value = it.message }
    }

    fun remove(userId: String) = viewModelScope.launch {
        circles.removeMember(circleId, userId).onFailure { message.value = it.message }
    }

    private fun planChange(success: String, action: suspend () -> Result<Unit>) = viewModelScope.launch {
        if (busy.value) return@launch
        busy.value = true
        action().onSuccess { message.value = success }.onFailure { message.value = it.message }
        busy.value = false
    }

    fun cancelSubscription() = planChange("Suscripción cancelada") { plans.cancel(circleId) }

    fun reactivate(token: String) = planChange("Suscripción reactivada") { plans.subscribe(circleId, token) }

    fun takeOver(token: String) = planChange("Ahora tú pagas la suscripción") { plans.takeOver(circleId, token) }

    fun keepMembers(userIds: List<String>) = planChange("Listo, guardamos tu elección") { plans.keepMembers(circleId, userIds) }

    fun messageShown() {
        message.value = null
    }
}

@Composable
fun CircleScreen(
    onBack: () -> Unit,
    onUpgrade: () -> Unit,
    onOpenAlertRules: () -> Unit,
    onOpenConsents: (String) -> Unit,
) {
    val viewModel = veillerViewModel { c, handle -> CircleViewModel(handle, c.circleRepository, c.authRepository, c.planRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); viewModel.messageShown() }
    }
    CircleContent(
        state = state,
        onBack = onBack,
        onUpgrade = onUpgrade,
        onApprove = { viewModel.approve(it) },
        onReject = { viewModel.reject(it) },
        onRemove = { viewModel.remove(it) },
        onOpenAlertRules = onOpenAlertRules,
        onOpenConsents = { state.circle?.let { onOpenConsents(it.id) } },
        snackbarHostState = snackbar,
        onCancelSubscription = viewModel::cancelSubscription,
        onReactivate = viewModel::reactivate,
        onTakeOver = viewModel::takeOver,
        onKeepMembers = viewModel::keepMembers,
    )
}

@Composable
fun CircleContent(
    state: CircleUiState,
    onBack: () -> Unit,
    onUpgrade: () -> Unit,
    onApprove: (String) -> Unit,
    onReject: (String) -> Unit,
    onRemove: (String) -> Unit,
    onOpenAlertRules: () -> Unit,
    onOpenConsents: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
    onCancelSubscription: () -> Unit = {},
    onReactivate: (String) -> Unit = {},
    onTakeOver: (String) -> Unit = {},
    onKeepMembers: (List<String>) -> Unit = {},
) {
    val circle = state.circle
    val ownerFirstName = circle?.owner?.fullName?.substringBefore(' ').orEmpty()
    VeillerScreen(title = "Círculo de $ownerFirstName", onBack = onBack, snackbarHostState = snackbarHostState) {
        if (circle == null) {
            val error = state.loadError
            if (error != null) Text(error, color = VeillerColors.Danger)
            else CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            return@VeillerScreen
        }
        PlanCard(circle, onUpgrade, canCancel = state.isSponsor && !circle.inGrace, onCancel = onCancelSubscription)
        if (circle.inGrace) {
            Spacer(Modifier.height(12.dp))
            GraceCard(
                circle = circle,
                isSponsor = state.isSponsor,
                canChoose = state.isAdmin,
                busy = state.busy,
                onReactivate = onReactivate,
                onTakeOver = onTakeOver,
                onKeepMembers = onKeepMembers,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("Miembros", style = MaterialTheme.typography.labelMedium, color = VeillerColors.TextSecondary)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            circle.members.forEach { member ->
                MemberCard(
                    member = member,
                    isCurrentUser = member.userId == state.currentUserId,
                    canRemove = state.isAdmin && member.role != MemberRole.DATA_OWNER && member.userId != state.currentUserId,
                    onRemove = { onRemove(member.userId) },
                )
            }
            circle.pendingRequests.forEach { request: JoinRequest ->
                JoinRequestCard(
                    request = request,
                    canApprove = state.isAdmin,
                    onApprove = { onApprove(request.id) },
                    onReject = { onReject(request.id) },
                    blockedReason = if (circle.isFull) {
                        "Límite del ${circle.plan.planName().lowercase()} alcanzado. Mejora a Premium o retira a un cuidador."
                    } else {
                        null
                    },
                )
            }
            NavRow("Reglas de alerta", "Umbrales de FC, sueño, zonas e inactividad", onOpenAlertRules)
            NavRow("Consentimientos", "Qué datos comparte $ownerFirstName", onOpenConsents)
        }
    }
}

@Composable
private fun PlanCard(circle: Circle, onUpgrade: () -> Unit, canCancel: Boolean = false, onCancel: () -> Unit = {}) {
    var confirmCancel by remember { mutableStateOf(false) }
    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text("¿Cancelar la suscripción?") },
            text = { Text("El círculo seguirá Premium unos días para que otro cuidador pueda asumir el pago. Después solo podrán quedarse 2 cuidadores.") },
            confirmButton = { TextButton(onClick = { confirmCancel = false; onCancel() }) { Text("Cancelar suscripción", color = VeillerColors.Danger) } },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text("Volver") } },
        )
    }
    VeillerCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(circle.plan.planName(), style = MaterialTheme.typography.titleMedium)
            StatusChip(
                "${circle.caregivers.size} de ${circle.plan.maxCaregivers} cuidadores",
                tone = if (circle.isFull) ChipTone.Warning else ChipTone.Teal,
            )
        }
        if (circle.plan == PlanTier.FREE) {
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Mejorar a Premium", onClick = onUpgrade)
        }
        if (canCancel) {
            Spacer(Modifier.height(4.dp))
            LinkButton("Cancelar suscripción", onClick = { confirmCancel = true })
        }
    }
}

/** C3 · Suscripción cancelada: quién se queda, y cómo seguir pagando. */
@Composable
private fun GraceCard(
    circle: Circle,
    isSponsor: Boolean,
    canChoose: Boolean,
    busy: Boolean,
    onReactivate: (String) -> Unit,
    onTakeOver: (String) -> Unit,
    onKeepMembers: (List<String>) -> Unit,
) {
    var paying by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val until = circle.planGraceUntil?.let { PlanText.untilDate(it) }.orEmpty()
    val caregivers = circle.caregivers
    val limit = PlanTier.FREE.maxCaregivers

    if (paying) {
        SimulatedPaymentDialog(
            billing = Billing.MONTHLY,
            busy = busy,
            onConfirm = { token -> paying = false; if (isSponsor) onReactivate(token) else onTakeOver(token) },
            onDismiss = { paying = false },
        )
    }
    if (choosing) {
        var selected by remember { mutableStateOf(caregivers.filter { it.staysAfterGrace == true }.map { it.userId }.toSet()) }
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("¿Quién se queda?") },
            text = {
                Column {
                    Text("El plan gratuito admite $limit cuidadores.", style = MaterialTheme.typography.bodySmall)
                    caregivers.forEach { member ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(
                                checked = member.userId in selected,
                                onCheckedChange = { selected = PlanText.toggleKept(selected, member.userId, limit) },
                            )
                            Text(member.fullName)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = selected.isNotEmpty(), onClick = { choosing = false; onKeepMembers(selected.toList()) }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { choosing = false }) { Text("Cancelar") } },
        )
    }
    InfoBanner(
        title = "La suscripción fue cancelada",
        body = "${circle.sponsor?.fullName ?: "El sponsor"} canceló el pago. El círculo sigue Premium hasta el $until; " +
            "después solo $limit cuidadores podrán quedarse.",
        tone = BannerTone.Warning,
    ) {
        Spacer(Modifier.height(8.dp))
        Text("¿Quién deja el círculo?", style = MaterialTheme.typography.labelLarge)
        caregivers.forEach { member ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(member.fullName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (member.staysAfterGrace != null) {
                    StatusChip(if (member.staysAfterGrace) "Se mantiene" else "Sale", tone = if (member.staysAfterGrace) ChipTone.Success else ChipTone.Warning)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton(if (isSponsor) "Reactivar suscripción" else "Asumir suscripción", onClick = { paying = true }, enabled = !busy)
        if (canChoose) {
            Spacer(Modifier.height(4.dp))
            LinkButton("Elegir cuidadores", onClick = { choosing = true })
        }
    }
}

@Composable
private fun MemberCard(member: CircleMember, isCurrentUser: Boolean, canRemove: Boolean, onRemove: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("¿Retirar a ${member.fullName}?") },
            text = { Text("Dejará de ver los datos y de recibir las alertas de este círculo.") },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; onRemove() }) {
                    Text("Retirar", color = VeillerColors.Danger)
                }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
        )
    }
    VeillerCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InitialsAvatar(member.initials)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(member.displayName(isCurrentUser), style = MaterialTheme.typography.titleSmall)
                StatusChip(if (member.isSponsor) "${member.role.label} · Sponsor" else member.role.label)
            }
            if (canRemove) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Opciones de ${member.fullName}", tint = VeillerColors.TextSecondary)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Retirar del círculo") }, onClick = { menuOpen = false; confirmRemove = true })
                    }
                }
            }
        }
    }
}

@Composable
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    VeillerCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CirclePreview() {
    val rosa = CircleMember("u-rosa", "Rosa Martínez", MemberRole.DATA_OWNER)
    VeillerTheme {
        CircleContent(
            state = CircleUiState(
                circle = Circle(
                    id = "c",
                    owner = rosa,
                    ownerAge = 78,
                    plan = PlanTier.FREE,
                    members = listOf(
                        rosa,
                        CircleMember("u-laura", "Laura Gómez", MemberRole.ADMIN, isSponsor = true),
                        CircleMember("u-juan", "Juan Rodríguez", MemberRole.CAREGIVER),
                    ),
                    pendingRequests = listOf(JoinRequest("r", "Pedro Ruiz")),
                ),
                currentUserId = "u-laura",
            ),
            onBack = {}, onUpgrade = {}, onApprove = {}, onReject = {}, onRemove = {}, onOpenAlertRules = {}, onOpenConsents = {},
        )
    }
}
