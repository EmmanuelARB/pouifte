package app.pouifte.ui.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.pouifte.data.KeysStore
import app.pouifte.data.ProfileEntity
import app.pouifte.data.TripEntity
import app.pouifte.data.TripRepository
import app.pouifte.domain.trip.Geocoded
import app.pouifte.domain.trip.PhotonGeocoder
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TripsUiState(
    val trips: List<TripEntity> = emptyList(),
    val keysMissing: Boolean = false,
    /** Trips being prepared right now, with their current phase. */
    val progress: Map<Long, app.pouifte.service.PrepStatus> = emptyMap(),
)

class TripsViewModel(
    private val profile: ProfileEntity,
    private val repository: TripRepository,
    keysStore: KeysStore,
) : ViewModel() {
    val state: StateFlow<TripsUiState> = combine(
        repository.observeForProfile(profile.id),
        app.pouifte.service.PreparationProgress.flow,
        keysStore.keys,
    ) { trips, progress, keys -> TripsUiState(trips = trips, keysMissing = keys == null, progress = progress) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            TripsUiState(keysMissing = !keysStore.isConfigured),
        )

    /** Address search (Photon, "please be fair": one query per keystroke batch is the caller's job). */
    suspend fun search(query: String): List<Geocoded> =
        if (query.isBlank()) emptyList()
        else withContext(Dispatchers.IO) { PhotonGeocoder.search(query, limit = 5) }

    /** Creates the trip in DRAFT; returns its id, or null if insertion failed. */
    fun createTrip(start: Geocoded, end: Geocoded, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val id = repository.createDraft(profile.id, start, end)
            onCreated(id)
        }
    }

    fun delete(trip: TripEntity) {
        viewModelScope.launch { repository.delete(trip) }
    }

    class Factory(
        private val profile: ProfileEntity,
        private val repository: TripRepository,
        private val keysStore: KeysStore,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            TripsViewModel(profile, repository, keysStore) as T
    }
}
