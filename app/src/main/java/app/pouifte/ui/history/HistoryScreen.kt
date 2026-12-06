package app.pouifte.ui.history

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pouifte.data.SessionEntity
import app.pouifte.ui.components.EmptyState
import app.pouifte.ui.components.PouifteTopBar
import app.pouifte.ui.components.Sparkline
import app.pouifte.ui.components.StatTile
import app.pouifte.ui.theme.Numerals
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.theme.Spacing
import app.pouifte.ui.theme.Zones
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val ZONE = ZoneId.systemDefault()
private val FULL_DATE = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy · HH:mm", Locale.FRENCH).withZone(ZONE)
private val MONTH = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.FRENCH)
private val DAY = DateTimeFormatter.ofPattern("d", Locale.FRENCH).withZone(ZONE)
private val DAY_SHORT_MONTH = DateTimeFormatter.ofPattern("MMM", Locale.FRENCH).withZone(ZONE)
private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.FRENCH).withZone(ZONE)

/** Widest layout that still shows the list and the detail side by side. */
private val MASTER_DETAIL_MIN_WIDTH = 840.dp

/**
 * Session history: sessions grouped by month on the left; the selected one with its tiles,
 * curves, cardio zones and FIT export on the right. On a narrow window the two are one after the other.
 */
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
    var confirmingDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val current = detail
    if (confirmingDelete && current != null) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("Supprimer cette séance ?") },
            text = { Text("Les mesures et le fichier FIT seront effacés. La progression du voyage ne change pas.") },
            confirmButton = {
                TextButton(onClick = { confirmingDelete = false; viewModel.delete(current.session) }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("Annuler") } },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= MASTER_DETAIL_MIN_WIDTH
        // Side by side, the first session is shown right away instead of an empty pane.
        LaunchedEffect(wide, sessions.firstOrNull()?.id, current == null) {
            if (wide && current == null) sessions.firstOrNull()?.let { viewModel.open(it) }
        }
        val detailOnly = !wide && current != null
        Scaffold(
            topBar = {
                PouifteTopBar(
                    title = if (detailOnly) current?.tripName ?: "Séance" else "Historique — $profileName",
                    onBack = if (detailOnly) ({ viewModel.close() }) else onBack,
                    actions = {
                        if (current != null) {
                            IconButton(onClick = { confirmingDelete = true }) {
                                Icon(Icons.Default.Delete, contentDescription = "Supprimer la séance")
                            }
                            current.fitFile?.let { file ->
                                IconButton(onClick = { shareFit(context, file) }) {
                                    Icon(Icons.Default.Share, contentDescription = "Partager le FIT")
                                }
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    sessions.isEmpty() && !loading -> EmptyState(
                        icon = Icons.Default.DirectionsBike,
                        title = "Aucune séance",
                        message = "Tes séances apparaîtront ici après ta première sortie.",
                    )
                    wide -> Row(Modifier.fillMaxSize()) {
                        SessionList(
                            sessions, current?.session?.id, { viewModel.open(it) },
                            Modifier.width(420.dp).fillMaxHeight(),
                        )
                        Box(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
                            if (current != null) SessionDetailPane(current, context)
                        }
                    }
                    current != null -> SessionDetailPane(current, context)
                    else -> SessionList(sessions, null, { viewModel.open(it) }, Modifier.fillMaxSize())
                }
            }
        }
    }
}

// ---- List ------------------------------------------------------------------------------------

@Composable
private fun SessionList(
    sessions: List<SessionEntity>,
    selectedId: Long?,
    onOpen: (SessionEntity) -> Unit,
    modifier: Modifier,
) {
    val groups = remember(sessions) {
        sessions.groupBy { YearMonth.from(Instant.ofEpochMilli(it.startedAtMs).atZone(ZONE)) }.toList()
    }
    LazyColumn(
        modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        for ((month, monthSessions) in groups) {
            item(key = "month-$month") { MonthHeader(month, monthSessions) }
            items(monthSessions, key = { it.id }) { session ->
                SessionRow(session, selected = session.id == selectedId, onClick = { onOpen(session) })
            }
        }
    }
}

/** Month name with the month's totals, so the volume is visible at a glance. */
@Composable
private fun MonthHeader(month: YearMonth, sessions: List<SessionEntity>) {
    val km = sessions.sumOf { it.distanceM } / 1000
    val seconds = sessions.sumOf { it.movingTimeS }
    Column(Modifier.padding(top = Spacing.s)) {
        Text(
            MONTH.format(month).replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            "%d séance%s · %.1f km · %s".format(sessions.size, if (sessions.size > 1) "s" else "", km, hoursMinutes(seconds)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SessionRow(session: SessionEntity, selected: Boolean, onClick: () -> Unit) {
    val started = Instant.ofEpochMilli(session.startedAtMs)
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 0.dp else 1.dp),
    ) {
        Row(Modifier.padding(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(DAY.format(started), style = Numerals.m)
                Text(DAY_SHORT_MONTH.format(started), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f).padding(horizontal = Spacing.m)) {
                Text(
                    TIME.format(started) + (workoutName(session.workoutId)?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "%.2f km · %d min".format(session.distanceM / 1000, session.movingTimeS / 60),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    buildString {
                        session.avgHeartRateBpm?.let { append("%d bpm".format(it)) }
                        if (kcalOf(session) > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("%.0f kcal".format(kcalOf(session)))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${session.avgPowerW}", style = Numerals.m, color = PouifteTheme.colors.power)
                Text("W moy", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---- Detail ----------------------------------------------------------------------------------

/**
 * Calories of a session: the stored value, or derived from the mechanical work for sessions
 * recorded before the calories field existed (1 kJ ≈ 1 kcal).
 */
private fun kcalOf(s: SessionEntity): Double =
    if (s.caloriesKcal > 0.0) s.caloriesKcal else app.pouifte.domain.physics.Energy.kcalFromWorkKj(s.energyKj)

private fun workoutName(id: String?): String? =
    id?.let { app.pouifte.domain.workout.WorkoutCatalog.byId(it)?.name }

private fun hoursMinutes(totalS: Int): String {
    val h = totalS / 3600
    val m = (totalS % 3600) / 60
    return if (h > 0) "%d h %02d".format(h, m) else "%d min".format(m)
}

@Composable
private fun SessionDetailPane(detail: SessionDetail, context: Context) {
    val session = detail.session
    val maxHr = detail.samples.mapNotNull { it.heartRateBpm }.maxOrNull()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Column {
            Text(detail.tripName ?: "Séance", style = MaterialTheme.typography.headlineSmall)
            Text(
                FULL_DATE.format(Instant.ofEpochMilli(session.startedAtMs)).replaceFirstChar { it.uppercase() } +
                    (workoutName(session.workoutId)?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            StatTile("Distance", "%.2f".format(session.distanceM / 1000), Modifier.weight(1f), unit = "km")
            StatTile("Durée", "%d:%02d".format(session.movingTimeS / 60, session.movingTimeS % 60), Modifier.weight(1f), unit = "min")
            StatTile("Puissance moy", "${session.avgPowerW}", Modifier.weight(1f), unit = "W", valueColor = PouifteTheme.colors.power)
            StatTile("Puissance max", "${session.maxPowerW}", Modifier.weight(1f), unit = "W")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            StatTile("Énergie", "%.0f".format(kcalOf(session)), Modifier.weight(1f), unit = "kcal · %.0f kJ".format(session.energyKj))
            StatTile("Dénivelé", "%.0f".format(session.ascentM), Modifier.weight(1f), unit = "m")
            if (session.avgHeartRateBpm != null) {
                StatTile("Cardio moy", "${session.avgHeartRateBpm}", Modifier.weight(1f), unit = "bpm", valueColor = PouifteTheme.colors.heartRate)
                StatTile("Cardio max", "${session.maxHeartRateBpm ?: "—"}", Modifier.weight(1f), unit = "bpm")
            } else {
                StatTile("Cardio", "—", Modifier.weight(2f), unit = "pas de capteur")
            }
        }

        if (detail.samples.isNotEmpty()) {
            ChartCard("Puissance (W)", detail.samples.map { it.powerW.toFloat() }, PouifteTheme.colors.power)
            if (maxHr != null) {
                // Skipping the absent values: a strap that syncs late must not drag the scale to 0.
                val heartRates = detail.samples.mapNotNull { it.heartRateBpm?.toFloat() }
                if (heartRates.size >= 2) ChartCard("Cardio (bpm)", heartRates, PouifteTheme.colors.heartRate)
            }
        }

        if (detail.zoneSeconds.isNotEmpty()) ZonesCard(detail.zoneSeconds)

        detail.fitFile?.let { file ->
            OutlinedButton(onClick = { shareFit(context, file) }) {
                Icon(Icons.Default.Share, null)
                Text("Partager le fichier FIT (${file.length() / 1024} Ko)", Modifier.padding(start = Spacing.s))
            }
        }
    }
}

@Composable
private fun ChartCard(title: String, values: List<Float>, color: Color) {
    if (values.size < 2) return
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium)
            .padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                "min %d · max %d".format(values.min().roundToInt(), values.max().roundToInt()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Sparkline(values, color, height = 110.dp)
    }
}

/** Time per heart-rate zone as horizontal bars, in the zone colours used on the ride screen. */
@Composable
private fun ZonesCard(zoneSeconds: Map<Int, Int>) {
    val total = zoneSeconds.values.sum().coerceAtLeast(1)
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium)
            .padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Text("Temps par zone cardio", style = MaterialTheme.typography.titleSmall)
        for (zone in 1..5) {
            val seconds = zoneSeconds[zone] ?: 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Z$zone", Modifier.width(36.dp), style = Numerals.xs, color = Zones.hr(zone))
                LinearProgressIndicator(
                    progress = { seconds.toFloat() / total },
                    Modifier.weight(1f).height(10.dp),
                    color = Zones.hr(zone),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    drawStopIndicator = {},
                )
                Text(
                    "%d min %02d s (%.0f %%)".format(seconds / 60, seconds % 60, 100.0 * seconds / total),
                    Modifier.width(190.dp).padding(start = Spacing.m),
                    style = Numerals.xs.copy(fontSize = 15.sp),
                )
            }
        }
    }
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
