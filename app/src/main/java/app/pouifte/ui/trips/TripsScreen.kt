package app.pouifte.ui.trips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import app.pouifte.service.PrepStatus
import app.pouifte.ui.components.EmptyState
import app.pouifte.ui.components.InfoChip
import app.pouifte.ui.components.StatusBadge
import app.pouifte.ui.theme.Numerals
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.theme.Spacing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.pouifte.ui.components.PouifteTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pouifte.data.TripEntity
import app.pouifte.data.TripStatus
import app.pouifte.domain.trip.Geocoded
import kotlinx.coroutines.launch

/** Typical download of a trip preparation (spike 2b: 175 MB), shown in the mobile data warning. */
private const val PREPARATION_MB_HINT = 175

/** Trips of the selected profile; creation searches addresses with Photon. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsScreen(
    profileName: String,
    state: TripsUiState,
    onBack: () -> Unit,
    onSearch: suspend (String) -> List<Geocoded>,
    onCreate: (start: Geocoded, end: Geocoded) -> Unit,
    onStartPreparation: (TripEntity) -> Unit,
    isOnMeteredNetwork: () -> Boolean,
    onStartSession: (TripEntity) -> Unit,
    onOpenPreview: (TripEntity) -> Unit,
    onStartWorkout: (TripEntity) -> Unit,
    onOpenHistory: () -> Unit,
    onDelete: (TripEntity) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var confirmingMobileData by remember { mutableStateOf<TripEntity?>(null) }
    confirmingMobileData?.let { trip ->
        AlertDialog(
            onDismissRequest = { confirmingMobileData = null },
            title = { Text("Données mobiles") },
            text = {
                Text(
                    "Tu n'es pas sur un Wi-Fi. La préparation de « ${trip.name} » télécharge la carte " +
                        "et les images de rue : environ $PREPARATION_MB_HINT Mo, et davantage si le " +
                        "trajet est long. Continuer quand même ?",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmingMobileData = null
                    onStartPreparation(trip)
                }) { Text("Télécharger") }
            },
            dismissButton = { TextButton(onClick = { confirmingMobileData = null }) { Text("Annuler") } },
        )
    }
    if (creating) {
        NewTripDialog(
            onSearch = onSearch,
            onCancel = { creating = false },
            onCreate = { start, end ->
                creating = false
                onCreate(start, end)
            },
        )
    }

    Scaffold(
        topBar = {
            PouifteTopBar(
                title = profileName,
                onBack = onBack,
                actions = {
                    IconButton(onClick = onOpenHistory) {
                        Icon(Icons.Default.History, contentDescription = "Historique")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { creating = true }) {
                Icon(Icons.Default.Add, contentDescription = "Nouveau voyage")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.keysMissing) {
                KeysBanner(Modifier.padding(start = Spacing.l, end = Spacing.l, top = Spacing.l))
            }
            if (state.trips.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.Route,
                    title = "Aucun voyage",
                    message = "Crée le premier avec le bouton +.",
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 400.dp),
                    contentPadding = PaddingValues(Spacing.l),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.l),
                    verticalArrangement = Arrangement.spacedBy(Spacing.l),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.trips, key = { it.id }) { trip ->
                        TripCard(
                            trip = trip,
                            progress = state.progress[trip.id],
                            onOpenPreview = { onOpenPreview(trip) },
                            onPrepare = {
                                if (isOnMeteredNetwork()) confirmingMobileData = trip
                                else onStartPreparation(trip)
                            },
                            onRide = { onStartSession(trip) },
                            onWorkout = { onStartWorkout(trip) },
                            onDelete = { onDelete(trip) },
                        )
                    }
                }
            }
        }
    }
}

/** Shown while the ORS / Mapillary keys are missing: trips cannot be prepared without them. */
@Composable
private fun KeysBanner(modifier: Modifier = Modifier) {
    val colors = PouifteTheme.colors
    Row(
        modifier.fillMaxWidth().background(colors.warningContainer, MaterialTheme.shapes.medium)
            .padding(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Icon(Icons.Default.Key, null, tint = colors.onWarningContainer)
        Text(
            "Clés API absentes : à saisir dans Réglages",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onWarningContainer,
        )
    }
}

/**
 * One trip: name and status badge, "⋮" menu (delete lives there, away from the ride buttons),
 * distance figures, a progress bar and the actions that fit the status. The elevation profile
 * is not drawn here: it lives in the route file, which the list does not load.
 */
@Composable
private fun TripCard(
    trip: TripEntity,
    progress: PrepStatus?,
    onOpenPreview: () -> Unit,
    onPrepare: () -> Unit,
    onRide: () -> Unit,
    onWorkout: () -> Unit,
    onDelete: () -> Unit,
) {
    val status = TripStatus.fromString(trip.status)
    val previewable = status == TripStatus.READY || status == TripStatus.FROZEN || status == TripStatus.FINISHED
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    val elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    val content: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(trip.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TripStatusBadge(status, preparing = progress != null)
                }
                TripMenu(onDelete)
            }
            val distanceKm = trip.totalDistanceM / 1000
            if (progress != null) {
                Text("Préparation : ${progress.text}", style = MaterialTheme.typography.bodyMedium)
                // Determinate while a phase counts tiles or images, otherwise a moving bar.
                if (progress.fraction != null) {
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            } else when (status) {
                TripStatus.DRAFT -> Text("À préparer : carte et images de rue à télécharger.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TripStatus.PREPARING -> Text("Préparation interrompue : relance-la pour reprendre.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    val doneKm = if (status == TripStatus.FINISHED) distanceKm else trip.progressM / 1000
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        InfoChip("Distance", "%.0f km".format(distanceKm))
                        InfoChip("D+", "%.0f m".format(trip.totalAscentM))
                    }
                    if (status != TripStatus.READY) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("%.0f / %.0f km".format(doneKm, distanceKm), style = Numerals.xs)
                            Text(
                                "%.0f %%".format(if (distanceKm > 0) 100 * doneKm / distanceKm else 0.0),
                                style = Numerals.xs, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { if (distanceKm > 0) (doneKm / distanceKm).toFloat().coerceIn(0f, 1f) else 0f },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = PouifteTheme.colors.routeDone,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        drawStopIndicator = {},
                    )
                }
            }
            when (status) {
                TripStatus.DRAFT, TripStatus.PREPARING -> if (progress == null) {
                    Button(onClick = onPrepare) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(20.dp))
                        Text(
                            if (status == TripStatus.PREPARING) "Reprendre la préparation" else "Préparer",
                            Modifier.padding(start = Spacing.s),
                        )
                    }
                }
                TripStatus.READY, TripStatus.FROZEN -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Button(onClick = onRide) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp))
                        Text("Rouler", Modifier.padding(start = Spacing.s))
                    }
                    FilledTonalButton(onClick = onWorkout) {
                        Icon(Icons.Default.FitnessCenter, null, Modifier.size(20.dp))
                        Text("Entraînement", Modifier.padding(start = Spacing.s))
                    }
                }
                TripStatus.FINISHED -> Unit
            }
        }
    }
    if (previewable) {
        Card(onClick = onOpenPreview, shape = MaterialTheme.shapes.large, colors = colors, elevation = elevation, content = content)
    } else {
        Card(shape = MaterialTheme.shapes.large, colors = colors, elevation = elevation, content = content)
    }
}

@Composable
private fun TripStatusBadge(status: TripStatus, preparing: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val colors = PouifteTheme.colors
    val (text, container, content) = when {
        preparing -> Triple("préparation", colors.warningContainer, colors.onWarningContainer)
        status == TripStatus.DRAFT -> Triple("brouillon", scheme.surfaceContainerHighest, scheme.onSurfaceVariant)
        status == TripStatus.PREPARING -> Triple("préparation", colors.warningContainer, colors.onWarningContainer)
        status == TripStatus.READY -> Triple("prêt", colors.accentContainer, colors.onAccentContainer)
        status == TripStatus.FROZEN -> Triple("en cours", scheme.primaryContainer, scheme.onPrimaryContainer)
        else -> Triple("terminé", scheme.surfaceContainerHighest, scheme.onSurface)
    }
    StatusBadge(text, container, content)
}

/** "⋮" overflow menu: delete is one step away from the ride buttons. */
@Composable
private fun TripMenu(onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Plus d'actions")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Supprimer", color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

/** Departure and arrival, each resolved through an address search before creating the trip. */
@Composable
private fun NewTripDialog(
    onSearch: suspend (String) -> List<Geocoded>,
    onCancel: () -> Unit,
    onCreate: (start: Geocoded, end: Geocoded) -> Unit,
) {
    var departureQuery by remember { mutableStateOf("") }
    var departure by remember { mutableStateOf<Geocoded?>(null) }
    var arrivalQuery by remember { mutableStateOf("") }
    var arrival by remember { mutableStateOf<Geocoded?>(null) }
    var results by remember { mutableStateOf<List<Geocoded>>(emptyList()) }
    var resultsFor by remember { mutableStateOf<String?>(null) }   // "departure" or "arrival"
    var searchingFor by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun runSearch(target: String) {
        if (departureQuery.isBlank() || (target == "arrival" && arrivalQuery.isBlank())) return
        searchingFor = target
        error = null
        scope.launch {
            try {
                results = onSearch(if (target == "departure") departureQuery else arrivalQuery)
                resultsFor = target
            } catch (e: Exception) {
                results = emptyList()
                error = "Recherche impossible : ${e.message ?: e.javaClass.simpleName}"
            }
            searchingFor = null
        }
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Nouveau voyage") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    departureQuery,
                    { departureQuery = it },
                    label = { Text(if (departure == null) "Départ (rechercher)" else "Départ : ${departure!!.label}") },
                    singleLine = true,
                )
                if (departure == null) {
                    TextButton(onClick = { runSearch("departure") }) {
                        Text(if (searchingFor == "departure") "Recherche…" else "Rechercher le départ")
                    }
                }
                OutlinedTextField(
                    arrivalQuery,
                    { arrivalQuery = it },
                    label = { Text(if (arrival == null) "Arrivée (rechercher)" else "Arrivée : ${arrival!!.label}") },
                    singleLine = true,
                )
                if (departure != null && arrival == null) {
                    TextButton(onClick = { runSearch("arrival") }) {
                        Text(if (searchingFor == "arrival") "Recherche…" else "Rechercher l'arrivée")
                    }
                }
                results.forEach { candidate ->
                    ListItem(
                        headlineContent = { Text(candidate.label) },
                        supportingContent = {
                            Text("%.5f, %.5f".format(candidate.lat, candidate.lon))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (resultsFor == "departure") departure = candidate else arrival = candidate
                                results = emptyList()
                                resultsFor = null
                            },
                    )
                }
                if (results.isEmpty() && searchingFor == null && departure != null && arrival == null) {
                    Text(
                        "Choisis l'arrivée, puis recherche-la.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { departure?.let { d -> arrival?.let { a -> onCreate(d, a) } } },
                enabled = departure != null && arrival != null,
            ) { Text("Créer") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Annuler") } },
    )
}
