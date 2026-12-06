package app.pouifte.ui.trips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TopAppBar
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
            TopAppBar(
                title = { Text(profileName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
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
                AssistChip(
                    onClick = {},
                    label = { Text("Clés absentes : adb push secrets.properties (voir KeysStore)") },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            if (state.trips.isEmpty()) {
                Text(
                    "Aucun voyage. Crée le premier avec le bouton +.",
                    Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                LazyColumn {
                    items(state.trips, key = { it.id }) { trip ->
                        val previewable = TripStatus.fromString(trip.status).let {
                            it == TripStatus.READY || it == TripStatus.FROZEN || it == TripStatus.FINISHED
                        }
                        Card(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                                .then(if (previewable) Modifier.clickable { onOpenPreview(trip) } else Modifier),
                            colors = CardDefaults.cardColors(),
                        ) {
                            ListItem(
                                headlineContent = { Text(trip.name) },
                                supportingContent = {
                                    val prep = state.progress[trip.id]
                                    if (prep == null) {
                                        Text(tripSummary(trip))
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("Préparation : ${prep.text}")
                                            // Determinate while a phase counts tiles or images, otherwise a moving bar.
                                            if (prep.fraction != null) {
                                                LinearProgressIndicator(progress = { prep.fraction }, modifier = Modifier.fillMaxWidth())
                                            } else {
                                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                            }
                                        }
                                    }
                                },
                                trailingContent = {
                                    Row {
                                        when (TripStatus.fromString(trip.status)) {
                                            TripStatus.DRAFT, TripStatus.PREPARING ->
                                                if (trip.id in state.progress) {
                                                    CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 3.dp)
                                                } else IconButton(
                                                onClick = {
                                                    if (isOnMeteredNetwork()) confirmingMobileData = trip
                                                    else onStartPreparation(trip)
                                                },
                                            ) {
                                                Icon(
                                                    Icons.Default.Refresh,
                                                    contentDescription = if (trip.status == TripStatus.PREPARING.name) {
                                                        "Reprendre"
                                                    } else {
                                                        "Préparer"
                                                    },
                                                )
                                            }
                                            TripStatus.READY, TripStatus.FROZEN -> IconButton(
                                                onClick = { onStartSession(trip) },
                                            ) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = "Rouler")
                                            }.also {
                                                IconButton(onClick = { onStartWorkout(trip) }) {
                                                    Icon(Icons.Default.FitnessCenter, contentDescription = "Entraînement")
                                                }
                                            }
                                            else -> Unit
                                        }
                                        IconButton(onClick = { onDelete(trip) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Supprimer")
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun tripSummary(trip: TripEntity): String = buildString {
    when (TripStatus.fromString(trip.status)) {
        TripStatus.DRAFT -> append("brouillon, à préparer")
        TripStatus.PREPARING -> append("préparation interrompue : relance-la pour reprendre")
        TripStatus.READY -> {
            append("%.0f km".format(trip.totalDistanceM / 1000))
            append(" · %.0f m D+".format(trip.totalAscentM))
            append(" · prêt")
        }
        TripStatus.FROZEN -> {
            append("%.0f / %.0f km".format(trip.progressM / 1000, trip.totalDistanceM / 1000))
        }
        TripStatus.FINISHED -> append("terminé")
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
