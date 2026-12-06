package app.pouifte.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pouifte.domain.workout.ThresholdIssue
import app.pouifte.session.SessionUiState
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.workout.mmss

/**
 * End of a ride: totals, the FTP test outcome and, when the ride suggests the FTP or the max HR of
 * the profile is off, a warning (with a one-tap fix when a value is proposed).
 */
@Composable
fun SessionSummaryScreen(
    state: SessionUiState,
    onApply: (profileId: Long, issue: ThresholdIssue, value: Int) -> Unit,
    onClose: () -> Unit,
) {
    val result = state.result
    var applied by remember { mutableStateOf(setOf<ThresholdIssue>()) }
    var testApplied by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Séance terminée", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        if (result != null) {
            Text(
                "%.1f km · %s · %d W de moyenne".format(result.distanceKm, mmss(result.movingTimeS), result.avgPowerW),
                style = MaterialTheme.typography.bodyLarge,
            )
            result.ftpTest?.let { t ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Résultat du test FTP", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Puissance moyenne sur 20 min : ${t.avgPowerW} W")
                        Text("FTP = 95 % : ${t.ftpW} W", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = { onApply(result.profileId, ThresholdIssue.FTP_TOO_LOW, t.ftpW); testApplied = true },
                            enabled = !testApplied,
                        ) { Text(if (testApplied) "FTP enregistrée" else "Enregistrer ${t.ftpW} W dans le profil") }
                    }
                }
            }
            if (result.ftpTestIncomplete) {
                Text(
                    "Test FTP non concluant : les 20 minutes d'effort n'ont pas été menées jusqu'au bout.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            for (w in result.warnings) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = PouifteTheme.colors.warningContainer),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("⚠ Attention", fontWeight = FontWeight.Bold, color = PouifteTheme.colors.onWarningContainer)
                        Text(w.message, color = PouifteTheme.colors.onWarningContainer)
                        val value = w.suggestedValue
                        if (value != null) {
                            val done = w.issue in applied
                            val label = if (w.issue == ThresholdIssue.MAX_HR_TOO_LOW) "FC max $value bpm" else "FTP $value W"
                            OutlinedButton(
                                onClick = { onApply(result.profileId, w.issue, value); applied = applied + w.issue },
                                enabled = !done,
                            ) { Text(if (done) "Enregistré" else "Mettre à jour : $label") }
                        }
                    }
                }
            }
        }
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Fermer") }
    }
}
