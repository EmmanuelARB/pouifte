package app.pouifte.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pouifte.session.SessionUiState
import app.pouifte.ui.theme.PouifteTheme

/**
 * Shown after "Rouler": the three Bluetooth links are being opened while the rider wakes the
 * devices (pedal for the trainer and the cadence sensor, wear the strap). Only the trainer is
 * required to start; the strap and the cadence sensor are optional.
 */
@Composable
fun WakeUpScreen(
    state: SessionUiState,
    onBegin: () -> Unit,
    onRescan: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Réveille tes appareils", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "Pédale quelques tours pour réveiller le home trainer et le capteur de rotation, " +
                "et mets ta ceinture cardiaque.",
            style = MaterialTheme.typography.bodyLarge,
        )
        DeviceRow("Home trainer", state.trainerConnected, state.linkState, required = true)
        DeviceRow("Capteur cardiaque", state.hrConnected, state.hrLinkState.removePrefix("Cardio : "), required = false)
        DeviceRow("Capteur de rotation", state.cadenceConnected, state.cadenceLinkState.removePrefix("Cadence : "), required = false)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Annuler") }
            OutlinedButton(onClick = onRescan, modifier = Modifier.weight(1f)) { Text("Relancer la recherche") }
            Button(onClick = onBegin, enabled = state.trainerConnected, modifier = Modifier.weight(1f)) {
                Text(
                    if (state.hrConnected && state.cadenceConnected) "Commencer" else "Commencer quand même",
                )
            }
        }
        if (!state.trainerConnected) {
            Text(
                "Le home trainer est nécessaire pour commencer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeviceRow(name: String, connected: Boolean, detail: String, required: Boolean) {
    // Searching/connecting texts spin; a final failure ("absent", "introuvable", "déconnecté") does not.
    val failed = !connected && listOf("absent", "introuvable", "déconnecté", "impossible", "désactivé", "sans", "service absent")
        .any { detail.contains(it, ignoreCase = true) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            connected -> Icon(Icons.Default.CheckCircle, null, Modifier.size(32.dp), tint = PouifteTheme.colors.success)
            failed -> Icon(Icons.Default.RadioButtonUnchecked, null, Modifier.size(32.dp), tint = PouifteTheme.colors.danger)
            else -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
        }
        Column {
            Text(name + if (required) "" else " (facultatif)", fontSize = 20.sp, fontWeight = FontWeight.Medium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
