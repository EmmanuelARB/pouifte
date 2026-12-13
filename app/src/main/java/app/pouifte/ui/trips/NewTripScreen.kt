package app.pouifte.ui.trips

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TripOrigin
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.pouifte.R
import app.pouifte.domain.trip.Geocoded
import app.pouifte.ui.components.PouifteTopBar
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * Full-screen trip creation: departure and arrival, each resolved through an address search
 * (Photon) before the trip can be created. Same inputs and callbacks as the former dialog.
 */
@Composable
fun NewTripScreen(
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

    BackHandler(onBack = onCancel)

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
                // Keep the raw cause only; the user-visible sentence is built in the Composable.
                error = e.message ?: e.javaClass.simpleName
            }
            searchingFor = null
        }
    }

    fun pick(target: String, candidate: Geocoded) {
        if (target == "departure") departure = candidate else arrival = candidate
        results = emptyList()
        resultsFor = null
    }

    Scaffold(topBar = { PouifteTopBar(title = stringResource(R.string.newtrip_title), onBack = onCancel) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
                AddressCard(
                    title = stringResource(R.string.newtrip_departure),
                    icon = Icons.Default.TripOrigin,
                    query = departureQuery,
                    onQueryChange = { departureQuery = it },
                    chosen = departure,
                    onChange = { departure = null },
                    searching = searchingFor == "departure",
                    searchEnabled = true,
                    searchLabel = stringResource(R.string.newtrip_search_departure),
                    results = if (resultsFor == "departure") results else emptyList(),
                    onSearch = { runSearch("departure") },
                    onPick = { pick("departure", it) },
                    modifier = Modifier.weight(1f),
                )
                AddressCard(
                    title = stringResource(R.string.newtrip_arrival),
                    icon = Icons.Default.Flag,
                    query = arrivalQuery,
                    onQueryChange = { arrivalQuery = it },
                    chosen = arrival,
                    onChange = { arrival = null },
                    searching = searchingFor == "arrival",
                    searchEnabled = departure != null,
                    searchLabel = stringResource(R.string.newtrip_search_arrival),
                    results = if (resultsFor == "arrival") results else emptyList(),
                    onSearch = { runSearch("arrival") },
                    onPick = { pick("arrival", it) },
                    modifier = Modifier.weight(1f),
                    hint = if (departure == null) stringResource(R.string.newtrip_hint_choose_departure) else null,
                )
            }
            if (results.isEmpty() && searchingFor == null && departure != null && arrival == null) {
                Text(stringResource(R.string.newtrip_choose_arrival), style = MaterialTheme.typography.bodyMedium)
            }
            if (error != null) Text(stringResource(R.string.newtrip_search_error, error!!), color = MaterialTheme.colorScheme.error)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.newtrip_cancel)) }
                Button(
                    onClick = { departure?.let { d -> arrival?.let { a -> onCreate(d, a) } } },
                    enabled = departure != null && arrival != null,
                    modifier = Modifier.padding(start = Spacing.s),
                ) { Text(stringResource(R.string.newtrip_create)) }
            }
        }
    }
}

/** One end of the trip: a search field, then the chosen address once a result was picked. */
@Composable
private fun AddressCard(
    title: String,
    icon: ImageVector,
    query: String,
    onQueryChange: (String) -> Unit,
    chosen: Geocoded?,
    onChange: () -> Unit,
    searching: Boolean,
    searchEnabled: Boolean,
    searchLabel: String,
    results: List<Geocoded>,
    onSearch: () -> Unit,
    onPick: (Geocoded) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    Card(
        modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            if (chosen != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Icon(Icons.Default.CheckCircle, null, tint = PouifteTheme.colors.success)
                    Text(chosen.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = onChange) { Text(stringResource(R.string.newtrip_change)) }
                }
            } else {
                OutlinedTextField(
                    query, onQueryChange,
                    label = { Text(stringResource(R.string.newtrip_field_search_label, title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    Button(onClick = onSearch, enabled = searchEnabled && !searching) {
                        if (searching) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Icon(Icons.Default.Search, null, Modifier.size(20.dp))
                        }
                        Text(if (searching) stringResource(R.string.newtrip_searching) else searchLabel, Modifier.padding(start = Spacing.s))
                    }
                    if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                results.forEach { candidate ->
                    ListItem(
                        headlineContent = { Text(candidate.label) },
                        supportingContent = { Text("%.5f, %.5f".format(candidate.lat, candidate.lon)) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                        modifier = Modifier.fillMaxWidth().clickable { onPick(candidate) },
                    )
                }
            }
        }
    }
}
