package com.veiller.app.feature.caregiver.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.veiller.app.core.model.AlertRule
import com.veiller.app.core.model.AlertType
import com.veiller.app.core.ui.veillerViewModel
import com.veiller.app.data.repository.AlertRepository
import com.veiller.app.navigation.AlertRulesRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Textos y pasos del ajuste de cada regla. */
object RuleText {
    fun title(type: AlertType) = when (type) {
        AlertType.HEART_RATE_HIGH -> "Frecuencia cardíaca alta"
        AlertType.HEART_RATE_LOW -> "Frecuencia cardíaca baja"
        AlertType.SLEEP_LOW -> "Sueño insuficiente"
        AlertType.NO_SYNC -> "Sin datos del reloj"
        AlertType.SPO2_LOW -> "Oxigenación baja"
        AlertType.BLOOD_PRESSURE_HIGH -> "Presión sistólica alta"
        AlertType.OUT_OF_ZONE -> "Fuera de la zona habitual"
        AlertType.MANUAL -> "Aviso manual"
    }

    fun describe(rule: AlertRule): String {
        val v = rule.threshold
        return when (rule.type) {
            AlertType.HEART_RATE_HIGH -> "Avisar si supera $v lpm en reposo"
            AlertType.HEART_RATE_LOW -> "Avisar si baja de $v lpm"
            AlertType.SLEEP_LOW -> "Avisar si duerme menos de ${com.veiller.app.core.ui.Format.sleep(v)}"
            AlertType.NO_SYNC -> "Avisar tras ${com.veiller.app.core.ui.Format.ago(v)} sin datos"
            AlertType.SPO2_LOW -> "Avisar si baja de $v %"
            AlertType.BLOOD_PRESSURE_HIGH -> "Avisar si supera $v mmHg"
            AlertType.OUT_OF_ZONE -> "Avisar tras $v min fuera de la zona"
            AlertType.MANUAL -> ""
        }
    }

    fun step(type: AlertType) = when (type) {
        AlertType.HEART_RATE_HIGH, AlertType.HEART_RATE_LOW, AlertType.BLOOD_PRESSURE_HIGH -> 5
        AlertType.SLEEP_LOW, AlertType.NO_SYNC -> 30
        AlertType.OUT_OF_ZONE -> 5
        AlertType.SPO2_LOW -> 1
        AlertType.MANUAL -> 1
    }

    fun adjust(rule: AlertRule, direction: Int): AlertRule =
        rule.copy(threshold = (rule.threshold + direction * step(rule.type)).coerceAtLeast(1))
}

data class AlertRulesUiState(
    val rules: List<AlertRule>? = null,
    val saving: Boolean = false,
    val dirty: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false,
)

class AlertRulesViewModel(handle: SavedStateHandle, private val repository: AlertRepository) : ViewModel() {
    private val circleId = handle.toRoute<AlertRulesRoute>().circleId
    private val _state = MutableStateFlow(AlertRulesUiState())
    val state: StateFlow<AlertRulesUiState> = _state

    init {
        viewModelScope.launch {
            repository.getRules(circleId)
                .onSuccess { rules -> _state.update { it.copy(rules = rules) } }
                .onFailure { e -> _state.update { it.copy(error = e.message) } }
        }
    }

    private fun change(type: AlertType, transform: (AlertRule) -> AlertRule) = _state.update { s ->
        s.copy(rules = s.rules?.map { if (it.type == type) transform(it) else it }, dirty = true, error = null)
    }

    fun toggle(type: AlertType, enabled: Boolean) = change(type) { it.copy(enabled = enabled) }
    fun adjust(type: AlertType, direction: Int) = change(type) { RuleText.adjust(it, direction) }

    fun save() {
        val rules = _state.value.rules ?: return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            repository.saveRules(circleId, rules)
                .onSuccess { saved -> _state.update { it.copy(rules = saved, saving = false, dirty = false, saved = true) } }
                .onFailure { e -> _state.update { it.copy(saving = false, error = e.message) } }
        }
    }
}

/** Reglas de alerta de un círculo. */
@Composable
fun AlertRulesScreen(onBack: () -> Unit) {
    val viewModel = veillerViewModel { c, handle -> AlertRulesViewModel(handle, c.alertRepository) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { if (state.saved) onBack() }
    AlertRulesContent(state, onBack, viewModel::toggle, viewModel::adjust, viewModel::save)
}

@Composable
fun AlertRulesContent(
    state: AlertRulesUiState,
    onBack: () -> Unit,
    onToggle: (AlertType, Boolean) -> Unit,
    onAdjust: (AlertType, Int) -> Unit,
    onSave: () -> Unit,
) {
    VeillerScreen(
        title = "Reglas de alerta",
        onBack = onBack,
        bottomBar = { PrimaryButton("Guardar", onClick = onSave, enabled = state.dirty, loading = state.saving) },
    ) {
        Text(
            "Valores propuestos por Veiller. No son consejo médico: ajústalos con el médico del paciente.",
            style = MaterialTheme.typography.bodySmall,
            color = VeillerColors.TextSecondary,
        )
        Spacer(Modifier.height(12.dp))
        state.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = VeillerColors.Danger)
            Spacer(Modifier.height(12.dp))
        }
        val rules = state.rules
        if (rules == null) {
            if (state.error == null) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            return@VeillerScreen
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rules.forEach { rule ->
                VeillerCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(RuleText.title(rule.type), style = MaterialTheme.typography.titleSmall)
                            Text(RuleText.describe(rule), style = MaterialTheme.typography.bodySmall, color = VeillerColors.TextSecondary)
                        }
                        Switch(checked = rule.enabled, onCheckedChange = { onToggle(rule.type, it) })
                    }
                    if (rule.enabled) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { onAdjust(rule.type, -1) }) { Text("−  ${RuleText.step(rule.type)}") }
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { onAdjust(rule.type, 1) }) { Text("+  ${RuleText.step(rule.type)}") }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AlertRulesPreview() {
    VeillerTheme {
        AlertRulesContent(
            AlertRulesUiState(
                rules = listOf(
                    AlertRule(AlertType.HEART_RATE_HIGH, true, 120, "bpm"),
                    AlertRule(AlertType.SPO2_LOW, true, 90, "percent"),
                    AlertRule(AlertType.SLEEP_LOW, false, 240, "minutes"),
                ),
                dirty = true,
            ),
            onBack = {}, onToggle = { _, _ -> }, onAdjust = { _, _ -> }, onSave = {},
        )
    }
}
