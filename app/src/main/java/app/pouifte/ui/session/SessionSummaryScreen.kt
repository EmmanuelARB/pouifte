package app.pouifte.ui.session

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pouifte.R
import app.pouifte.domain.workout.ThresholdIssue
import app.pouifte.session.SessionUiState
import app.pouifte.ui.components.CenteredContent
import app.pouifte.ui.components.ChartCard
import app.pouifte.ui.components.StatTile
import app.pouifte.ui.theme.DarkSurface
import app.pouifte.ui.theme.Numerals
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.theme.Spacing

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
    DarkSurface {
        CenteredContent(Modifier.safeDrawingPadding()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                    Box(
                        Modifier.size(72.dp).background(PouifteTheme.colors.accentContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.EmojiEvents, null, Modifier.size(40.dp), tint = PouifteTheme.colors.accent)
                    }
                    Column {
                        Text(
                            stringResource(if (state.discarded) R.string.summary_title_discarded else R.string.summary_title_done),
                            style = MaterialTheme.typography.headlineLarge,
                        )
                        Text(
                            stringResource(
                                if (state.discarded) R.string.summary_discarded_note else R.string.summary_well_done,
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = PouifteTheme.colors.accent,
                        )
                    }
                }
                if (result != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        StatTile(stringResource(R.string.summary_stat_distance), "%.1f".format(result.distanceKm), Modifier.weight(1f), unit = "km")
                        StatTile(stringResource(R.string.summary_stat_duration), clock(result.movingTimeS), Modifier.weight(1f))
                        StatTile(
                            stringResource(R.string.summary_stat_avg_power), "${result.avgPowerW}", Modifier.weight(1f),
                            unit = "W", valueColor = PouifteTheme.colors.power,
                        )
                    }
                    result.charts?.let { c ->
                        val colors = PouifteTheme.colors
                        ChartCard(
                            stringResource(if (c.targetW != null) R.string.summary_power_vs_target_chart else R.string.summary_power_chart),
                            c.powerW, colors.power,
                            reference = c.targetW, referenceColor = colors.accent,
                            referenceLabel = stringResource(R.string.summary_chart_target_legend),
                        )
                        ChartCard(stringResource(R.string.summary_hr_chart), c.heartRateBpm, colors.heartRate)
                        ChartCard(stringResource(R.string.summary_cadence_chart), c.cadenceRpm, colors.cadenceOk)
                    }
                    result.ftpTest?.let { t ->
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        ) {
                            Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                Text(stringResource(R.string.summary_ftp_test_title), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.summary_ftp_20min, t.avgPowerW), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.summary_ftp_95, t.ftpW), style = Numerals.m, color = PouifteTheme.colors.accent)
                                Button(
                                    onClick = { onApply(result.profileId, ThresholdIssue.FTP_TOO_LOW, t.ftpW); testApplied = true },
                                    enabled = !testApplied,
                                ) {
                                    Text(
                                        stringResource(
                                            if (testApplied) R.string.summary_ftp_saved else R.string.summary_save_ftp,
                                            t.ftpW,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    if (result.ftpTestIncomplete) {
                        Text(
                            stringResource(R.string.summary_ftp_incomplete),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    for (w in result.warnings) {
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = PouifteTheme.colors.warningContainer),
                        ) {
                            Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                    Icon(Icons.Default.Warning, null, tint = PouifteTheme.colors.onWarningContainer)
                                    Text(stringResource(R.string.summary_warning_title), fontWeight = FontWeight.Bold, color = PouifteTheme.colors.onWarningContainer, style = MaterialTheme.typography.titleMedium)
                                }
                                Text(w.message, color = PouifteTheme.colors.onWarningContainer, style = MaterialTheme.typography.bodyLarge)
                                val value = w.suggestedValue
                                if (value != null) {
                                    val done = w.issue in applied
                                    val label = if (w.issue == ThresholdIssue.MAX_HR_TOO_LOW) {
                                        stringResource(R.string.summary_max_hr_label, value)
                                    } else {
                                        stringResource(R.string.summary_ftp_label, value)
                                    }
                                    OutlinedButton(
                                        onClick = { onApply(result.profileId, w.issue, value); applied = applied + w.issue },
                                        enabled = !done,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PouifteTheme.colors.onWarningContainer),
                                        border = BorderStroke(1.dp, PouifteTheme.colors.onWarningContainer.copy(alpha = 0.6f)),
                                    ) {
                                        Text(
                                            if (done) stringResource(R.string.summary_saved)
                                            else stringResource(R.string.summary_update, label),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Text(stringResource(R.string.summary_close), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/** 62 min 05 s → "1:02:05"; under an hour → "42:05". */
private fun clock(totalS: Int): String =
    if (totalS >= 3600) "%d:%02d:%02d".format(totalS / 3600, totalS % 3600 / 60, totalS % 60)
    else "%d:%02d".format(totalS / 60, totalS % 60)
