package app.pouifte.ui.history

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pouifte.data.SessionEntity
import app.pouifte.data.SessionSampleEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault())

/** Session history: the list, then one session with its curves, cardio zones and FIT export. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    profileName: String,
    viewModel: HistoryViewModel,
    onBack: () -> Unit,
) {
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val detail by viewModel.selected.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()

    val current = detail
    if (current != null) {
        SessionDetailScreen(
            profileName = profileName,
            detail = current,
            onBack = { viewModel.close() },
            onDelete = { viewModel.delete(current.session) },
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Historique — $profileName") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
    ) { padding ->
        if (sessions.isEmpty() && !loading) {
            Text(
                "Aucune séance enregistrée pour l'instant.",
                Modifier.padding(padding).padding(24.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(sessions, key = { it.id }) { session ->
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                        .clickable { viewModel.open(session) },
                ) {
                    ListItem(
                        headlineContent = {
                            Text(
                                DATE.format(Instant.ofEpochMilli(session.startedAtMs)) +
                                    (workoutName(session.workoutId)?.let { " · $it" } ?: ""),
                            )
                        },
                        supportingContent = { Text(sessionLine(session)) },
                    )
                }
            }
        }
    }
}

/**
 * Calories of a session: the stored value, or derived from the mechanical work for sessions
 * recorded before the calories field existed (1 kJ ≈ 1 kcal).
 */
private fun kcalOf(s: SessionEntity): Double =
    if (s.caloriesKcal > 0.0) s.caloriesKcal else app.pouifte.domain.physics.Energy.kcalFromWorkKj(s.energyKj)

private fun workoutName(id: String?): String? =
    id?.let { app.pouifte.domain.workout.WorkoutCatalog.byId(it)?.name }

private fun sessionLine(s: SessionEntity): String = buildString {
    append("%.2f km · %d min".format(s.distanceM / 1000, s.movingTimeS / 60))
    append(" · moy %d W".format(s.avgPowerW))
    s.avgHeartRateBpm?.let { append(" · %d bpm".format(it)) }
    if (kcalOf(s) > 0) append(" · %.0f kcal".format(kcalOf(s)))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionDetailScreen(
    profileName: String,
    detail: SessionDetail,
    onBack: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmingDelete by remember { mutableStateOf(false) }
    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("Supprimer cette séance ?") },
            text = { Text("Les mesures et le fichier FIT seront effacés. La progression du voyage ne change pas.") },
            confirmButton = {
                TextButton(onClick = { confirmingDelete = false; onDelete() }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("Annuler") } },
        )
    }
    val context = LocalContext.current
    val session = detail.session
    val maxHr = detail.samples.mapNotNull { it.heartRateBpm }.maxOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(detail.tripName ?: "Séance") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    IconButton(onClick = { confirmingDelete = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Supprimer la séance")
                    }
                    detail.fitFile?.let { file ->
                        IconButton(onClick = { shareFit(context, file) }) {
                            Icon(Icons.Default.Share, contentDescription = "Partager le FIT")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(DATE.format(Instant.ofEpochMilli(session.startedAtMs)), style = MaterialTheme.typography.titleMedium)
            Text(sessionLine(session), style = MaterialTheme.typography.bodyMedium)

            Stat("Distance", "%.2f km".format(session.distanceM / 1000))
            Stat("Durée", "%d min %02d s".format(session.movingTimeS / 60, session.movingTimeS % 60))
            Stat("Puissance", "moy %d W · max %d W".format(session.avgPowerW, session.maxPowerW))
            Stat("Énergie", "%.0f kJ · %.0f kcal".format(session.energyKj, kcalOf(session)))
            Stat("Dénivelé", "%.0f m".format(session.ascentM))
            Stat(
                "Cardio",
                if (session.avgHeartRateBpm != null) {
                    "moy %d · max %d bpm".format(session.avgHeartRateBpm, session.maxHeartRateBpm)
                } else {
                    "pas de capteur"
                },
            )

            if (detail.samples.isNotEmpty()) {
                Text("Puissance (W)", style = MaterialTheme.typography.titleSmall)
                Curve(detail.samples.map { it.powerW.toFloat() }, Color(0xFF1C7ED6))
                if (maxHr != null) {
                    // Skipping the absent values: a strap that syncs late must not drag the scale to 0.
                    val heartRates = detail.samples.mapNotNull { it.heartRateBpm?.toFloat() }
                    if (heartRates.size >= 2) {
                        Text("Cardio (bpm)", style = MaterialTheme.typography.titleSmall)
                        Curve(heartRates, Color(0xFFC92A2A))
                    }
                }
            }

            if (detail.zoneSeconds.isNotEmpty()) {
                Text("Temps par zone cardio", style = MaterialTheme.typography.titleSmall)
                val total = detail.zoneSeconds.values.sum().coerceAtLeast(1)
                detail.zoneSeconds.toSortedMap().forEach { (zone, seconds) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Z$zone", Modifier.padding(end = 8.dp), fontSize = 14.sp)
                        Text(
                            "%d min %02d s (%.0f %%)".format(seconds / 60, seconds % 60, 100.0 * seconds / total),
                            fontSize = 14.sp,
                        )
                    }
                }
            }

            detail.fitFile?.let { file ->
                TextButton(onClick = { shareFit(context, file) }) {
                    Text("Partager le fichier FIT (${file.length() / 1024} Ko)")
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Minimal line chart: values scaled to their own range, no axes (the numbers are above). */
@Composable
private fun Curve(values: List<Float>, color: Color) {
    if (values.size < 2) return
    val min = values.min()
    val max = values.max()
    val span = (max - min).coerceAtLeast(1f)
    Canvas(
        Modifier.fillMaxWidth().height(80.dp).background(Color(0xFFF7F5F0)),
    ) {
        val stepX = size.width / (values.size - 1)
        var prevX = 0f
        var prevY = 0f
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height * (1f - (v - min) / span) * 0.9f + size.height * 0.05f
            if (i > 0) {
                drawLine(color = color, start = Offset(prevX, prevY), end = Offset(x, y), strokeWidth = 2.5f)
            }
            prevX = x
            prevY = y
        }
    }
    Text(
        "min %d · max %d · %d points".format(min.roundToInt(), max.roundToInt(), values.size),
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** FIT files are shared through FileProvider (a plain file:// URI is refused since Android 7). */
private fun shareFit(context: Context, file: java.io.File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/vnd.garmin.fit"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Partager la séance"))
}
