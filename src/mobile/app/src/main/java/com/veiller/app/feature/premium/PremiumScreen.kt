package com.veiller.app.feature.premium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.veiller.app.core.designsystem.component.PrimaryButton
import com.veiller.app.core.designsystem.component.VeillerCard
import com.veiller.app.core.designsystem.component.VeillerScreen
import com.veiller.app.core.designsystem.theme.VeillerColors
import com.veiller.app.core.designsystem.theme.VeillerTheme
import com.veiller.app.core.model.Circle
import com.veiller.app.core.model.CircleMember
import com.veiller.app.core.model.MemberRole
import com.veiller.app.core.model.PlanTier
import com.veiller.app.core.ui.veillerViewModel
import com.veiller.app.data.repository.AuthRepository
import com.veiller.app.data.repository.CircleRepository
import com.veiller.app.data.repository.PlanRepository
import com.veiller.app.navigation.PremiumRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PremiumUiState(
    val circle: Circle? = null,
    val currentUserId: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val done: Boolean = false,
) {
    val sponsor: CircleMember? get() = circle?.sponsor
    /** Solo el sponsor paga el círculo. */
    val canSubscribe: Boolean get() = circle?.plan == PlanTier.FREE && sponsor?.userId == currentUserId
    val alreadyPremium: Boolean get() = circle?.plan == PlanTier.PREMIUM
}

class PremiumViewModel(
    handle: SavedStateHandle,
    private val circles: CircleRepository,
    private val plans: PlanRepository,
    auth: AuthRepository,
) : ViewModel() {
    private val circleId = handle.toRoute<PremiumRoute>().circleId
    private val local = MutableStateFlow(PremiumUiState())

    val state: StateFlow<PremiumUiState> = combine(circles.observeCircle(circleId), auth.session, local) { circle, session, l ->
        l.copy(circle = circle, currentUserId = session?.user?.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PremiumUiState())

    init {
        viewModelScope.launch { circles.refreshCircle(circleId) }
    }

    fun subscribe(token: String) {
        if (local.value.busy) return
        local.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            plans.subscribe(circleId, token)
                .onSuccess { local.update { it.copy(busy = false, done = true) } }
                .onFailure { e -> local.update { it.copy(busy = false, error = e.message) } }
        }
    }
}

/** C2 · Veiller Premium (el pago es simulado). */
@Composable
fun PremiumScreen(onBack: () -> Unit) {
    val viewModel = veillerViewModel { c, handle -> PremiumViewModel(handle, c.circleRepository, c.planRepository, c.authRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onBack() }
    PremiumContent(state, onBack, viewModel::subscribe)
}

@Composable
fun PremiumContent(state: PremiumUiState, onBack: () -> Unit, onSubscribe: (String) -> Unit) {
    var billing by remember { mutableStateOf(Billing.YEARLY) }
    var paying by remember { mutableStateOf(false) }
    if (paying) {
        SimulatedPaymentDialog(
            billing = billing,
            busy = state.busy,
            onConfirm = { token -> onSubscribe(token) },
            onDismiss = { paying = false },
        )
    }
    LaunchedEffect(state.error) { if (state.error != null) paying = false }
    VeillerScreen(
        title = "Veiller Premium",
        onBack = onBack,
        bottomBar = {
            PrimaryButton(
                if (state.alreadyPremium) "Ya es Premium" else "Suscribirse",
                onClick = { paying = true },
                enabled = state.canSubscribe && !state.busy,
            )
        },
    ) {
        Text(
            "Más cuidadores, histórico completo y reportes para el médico.",
            style = MaterialTheme.typography.bodyMedium,
            color = VeillerColors.TextSecondary,
        )
        Spacer(Modifier.height(16.dp))
        VeillerCard {
            Row(Modifier.fillMaxWidth()) {
                Text("", Modifier.weight(1.4f))
                Text("Gratis", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text("Premium", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = VeillerColors.Primary)
            }
            planComparison.forEach { (feature, free, premium) ->
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(feature, Modifier.weight(1.4f), style = MaterialTheme.typography.bodyMedium)
                    Text(free, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = VeillerColors.TextSecondary)
                    Text(premium, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Billing.entries.forEach { option ->
                val selected = option == billing
                OutlinedCard(
                    onClick = { billing = option },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) VeillerColors.Primary else VeillerColors.Border),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(option.label, style = MaterialTheme.typography.titleSmall)
                        Text(option.price, style = MaterialTheme.typography.headlineSmall)
                        Text(option.note, style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Precios de demostración.", style = MaterialTheme.typography.labelSmall, color = VeillerColors.TextSecondary)
        Spacer(Modifier.height(12.dp))
        when {
            state.circle == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            state.alreadyPremium -> Text("Este círculo ya tiene Premium.", style = MaterialTheme.typography.bodyMedium)
            !state.canSubscribe -> Text(
                "Pagará ${state.sponsor?.fullName ?: "quien administra el círculo"}. Solo esa persona puede suscribirse.",
                style = MaterialTheme.typography.bodyMedium,
            )
            else -> Text(
                "Pagarás tú y los demás cuidadores se benefician sin costo.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        state.error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = VeillerColors.Danger)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PremiumPreview() {
    val rosa = CircleMember("u-rosa", "Rosa Martínez", MemberRole.DATA_OWNER)
    val laura = CircleMember("u-laura", "Laura Gómez", MemberRole.ADMIN, isSponsor = true)
    VeillerTheme {
        PremiumContent(
            PremiumUiState(Circle("c", rosa, 78, PlanTier.FREE, listOf(rosa, laura), emptyList()), "u-laura"),
            onBack = {}, onSubscribe = {},
        )
    }
}
