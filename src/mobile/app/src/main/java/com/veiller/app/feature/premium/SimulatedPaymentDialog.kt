package com.veiller.app.feature.premium

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veiller.app.core.designsystem.theme.VeillerColors

/**
 * Pantalla de "pago" de demostración. No hay medio de pago real ni cobro alguno:
 * confirmar solo genera un token falso que el servidor acepta.
 */
@Composable
fun SimulatedPaymentDialog(
    billing: Billing,
    busy: Boolean,
    onConfirm: (token: String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Pago simulado") },
        text = {
            androidx.compose.foundation.layout.Column {
                Text("Veiller Premium · ${billing.label}", style = MaterialTheme.typography.titleSmall)
                Text("${billing.price} ${billing.note}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Esto es una demostración: no se usa ninguna tarjeta ni se cobra nada.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeillerColors.TextSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(PlanText.simulatedToken()) }, enabled = !busy) {
                Text(if (busy) "Confirmando…" else "Confirmar pago simulado")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") } },
    )
}
