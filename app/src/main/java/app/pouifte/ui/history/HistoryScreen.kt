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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pouifte.R
import app.pouifte.data.SessionEntity
import app.pouifte.domain.i18n.Lang
import app.pouifte.ui.components.EmptyState
import app.pouifte.ui.components.PouifteTopBar
import app.pouifte.ui.components.ChartCard
import app.pouifte.ui.components.StatTile
import app.pouifte.ui.rememberLang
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

/**
 * Date formatters following the current locale, created inside a Composable via
 * [rememberHistoryFormatters] (a top-level val would go stale after a language change).
 * The full-date pattern differs per language and lives in the string resources.
 */
private class HistoryFormatters(locale: Locale, fullDatePattern: String) {
    val fullDate = DateTimeFormatter.ofPattern(fullDatePattern, locale).withZone(ZONE)
    val month = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
    val day = DateTimeFormatter.ofPattern("d", locale).withZone(ZONE)
    val dayShortMonth = DateTimeFormatter.ofPattern("MMM", locale).withZone(ZONE)
    val time = DateTimeFormatter.ofPattern("HH:mm", locale).withZone(ZONE)
}

@Composable
private fun rememberHistoryFormatters(): HistoryFormatters {
    val fullDatePattern = stringResource(R.string.history_date_full_pattern)
    return remember(fullDatePattern) { HistoryFormatters(Locale.getDefault(), fullDatePattern) }
}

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
            title = { Text(stringResource(R.string.history_delete_dialog_title)) },
            text = { Text(stringResource(R.string.history_delete_dialog_message)) },
            confirmButton = {
                TextButton(onClick = { confirmingDelete = false; viewModel.delete(current.session) }) { Text(stringResource(R.string.history_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text(stringResource(R.string.history_cancel)) } },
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
                    title = if (detailOnly) current?.tripName ?: stringResource(R.string.history_session)
                    else stringResource(R.string.history_title, profileName),
                    onBack = if (detailOnly) ({ viewModel.close() }) else onBack,
                    actions = {
                        if (current != null) {
                            IconButton(onClick = { confirmingDelete = true }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.history_delete_session_cd))
                            }
                            current.fitFile?.let { file ->
                                IconButton(onClick = { shareFit(context, file) }) {
                                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.history_share_fit_cd))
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
                        title = stringResource(R.string.history_empty_title),
                        message = stringResource(R.string.history_empty_message),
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
    val formatters = rememberHistoryFormatters()
    val groups = remember(sessions) {
        sessions.groupBy { YearMonth.from(Instant.ofEpochMilli(it.startedAtMs).atZone(ZONE)) }.toList()
    }
    LazyColumn(
        modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        for ((month, monthSessions) in groups) {
            item(key = "month-$month") { MonthHeader(month, monthSessions, formatters) }
            items(monthSessions, key = { it.id }) { session ->
                SessionRow(session, selected = session.id == selectedId, onClick = { onOpen(session) }, formatters = formatters)
            }
        }
    }
}

/** Month name with the month's totals, so the volume is visible at a glance. */
@Composable
private fun MonthHeader(month: YearMonth, sessions: List<SessionEntity>, formatters: HistoryFormatters) {
    val km = sessions.sumOf { it.distanceM } / 1000
    val seconds = sessions.sumOf { it.movingTimeS }
    Column(Modifier.padding(top = Spacing.s)) {
        Text(
            formatters.month.format(month).replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            pluralStringResource(
                R.plurals.history_month_sessions,
                sessions.size,
                sessions.size, km, hoursMinutes(seconds),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SessionRow(session: SessionEntity, selected: Boolean, onClick: () -> Unit, formatters: HistoryFormatters) {
    val lang = rememberLang()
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
                Text(formatters.day.format(started), style = Numerals.m)
                Text(formatters.dayShortMonth.format(started), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f).padding(horizontal = Spacing.m)) {
                Text(
                    formatters.time.format(started) + (workoutName(session.workoutId, lang)?.let { " · $it" } ?: ""),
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
                Text(stringResource(R.string.history_avg_watts), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

private fun workoutName(id: String?, lang: Lang): String? =
    id?.let { app.pouifte.domain.workout.WorkoutCatalog.byId(it, lang)?.name }

private fun hoursMinutes(totalS: Int): String {
    val h = totalS / 3600
    val m = (totalS % 3600) / 60
    return if (h > 0) "%d h %02d".format(h, m) else "%d min".format(m)
}

@Composable
private fun SessionDetailPane(detail: SessionDetail, context: Context) {
    val formatters = rememberHistoryFormatters()
    val lang = rememberLang()
    val session = detail.session
    var selectedSampleIndex by remember(session.id) { mutableStateOf<Int?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Column {
            Text(detail.tripName ?: stringResource(R.string.history_session), style = MaterialTheme.typography.headlineSmall)
            Text(
                formatters.fullDate.format(Instant.ofEpochMilli(session.startedAtMs)).replaceFirstChar { it.uppercase() } +
                    (workoutName(session.workoutId, lang)?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            StatTile(stringResource(R.string.history_stat_distance), "%.2f".format(session.distanceM / 1000), Modifier.weight(1f), unit = "km")
            StatTile(stringResource(R.string.history_stat_duration), "%d:%02d".format(session.movingTimeS / 60, session.movingTimeS % 60), Modifier.weight(1f), unit = "min")
            StatTile(stringResource(R.string.history_stat_power_avg), "${session.avgPowerW}", Modifier.weight(1f), unit = "W", valueColor = PouifteTheme.colors.power)
            StatTile(stringResource(R.string.history_stat_power_max), "${session.maxPowerW}", Modifier.weight(1f), unit = "W")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            StatTile(stringResource(R.string.history_stat_energy), "%.0f".format(kcalOf(session)), Modifier.weight(1f), unit = "kcal · %.0f kJ".format(session.energyKj))
            StatTile(stringResource(R.string.history_stat_elevation), "%.0f".format(session.ascentM), Modifier.weight(1f), unit = "m")
            if (session.avgHeartRateBpm != null) {
                StatTile(stringResource(R.string.history_stat_hr_avg), "${session.avgHeartRateBpm}", Modifier.weight(1f), unit = "bpm", valueColor = PouifteTheme.colors.heartRate)
                StatTile(stringResource(R.string.history_stat_hr_max), "${session.maxHeartRateBpm ?: "—"}", Modifier.weight(1f), unit = "bpm")
            } else {
                StatTile(stringResource(R.string.history_stat_hr), "—", Modifier.weight(2f), unit = stringResource(R.string.history_no_sensor))
            }
        }

        if (detail.samples.size >= 2) {
            selectedSampleIndex?.let { index ->
                detail.samples.getOrNull(index)?.let { sample ->
                    val elapsed = "%d:%02d".format(sample.tS / 60, sample.tS % 60)
                    val clock = formatters.time.format(
                        Instant.ofEpochMilli(session.startedAtMs + sample.tS * 1000L),
                    )
                    Text(
                        "%s · %s · %s".format(stringResource(R.string.history_stat_duration), elapsed, clock),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val onSampleSelected: (Int) -> Unit = { selectedSampleIndex = it }
            ChartCard(
                stringResource(R.string.history_chart_power),
                detail.samples.map { it.powerW.toFloat() },
                PouifteTheme.colors.power,
                selectedIndex = selectedSampleIndex,
                onSelectedIndexChange = onSampleSelected,
            )
            // Keep one slot per second: NaN leaves a gap instead of shifting the shared time axis.
            val heartRates = detail.samples.map { it.heartRateBpm?.toFloat() ?: Float.NaN }
            if (heartRates.count { !it.isNaN() } >= 2) {
                ChartCard(
                    stringResource(R.string.history_chart_hr), heartRates, PouifteTheme.colors.heartRate,
                    selectedIndex = selectedSampleIndex, onSelectedIndexChange = onSampleSelected,
                )
            }
            val cadences = detail.samples.map { it.cadenceRpm?.toFloat() ?: Float.NaN }
            if (cadences.count { !it.isNaN() } >= 2) {
                ChartCard(
                    stringResource(R.string.history_chart_cadence), cadences, PouifteTheme.colors.cadenceOk,
                    selectedIndex = selectedSampleIndex, onSelectedIndexChange = onSampleSelected,
                )
            }
        }

        if (detail.zoneSeconds.isNotEmpty()) ZonesCard(detail.zoneSeconds)

        detail.fitFile?.let { file ->
            OutlinedButton(onClick = { shareFit(context, file) }) {
                Icon(Icons.Default.Share, null)
                Text(stringResource(R.string.history_share_fit_button, file.length() / 1024), Modifier.padding(start = Spacing.s))
            }
        }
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
        Text(stringResource(R.string.history_zones_title), style = MaterialTheme.typography.titleSmall)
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
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.history_share_chooser)))
}
