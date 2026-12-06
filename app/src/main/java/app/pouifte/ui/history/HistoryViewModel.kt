package app.pouifte.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.pouifte.data.PouifteDatabase
import app.pouifte.data.ProfileEntity
import app.pouifte.data.SessionEntity
import app.pouifte.data.SessionSampleEntity
import app.pouifte.data.TripDao
import app.pouifte.domain.hr.HrZones
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class SessionDetail(
    val session: SessionEntity,
    val samples: List<SessionSampleEntity>,
    val tripName: String?,
    val zoneSeconds: Map<Int, Int>,
    val fitFile: File?,
)

class HistoryViewModel(
    private val profile: ProfileEntity,
    database: PouifteDatabase,
    private val exportsDir: File,
) : ViewModel() {
    private val sessionDao = database.sessionDao()
    private val tripDao: TripDao = database.tripDao()

    val sessions: StateFlow<List<SessionEntity>> = sessionDao.observeSessionsForProfile(profile.id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selected = MutableStateFlow<SessionDetail?>(null)
    val selected: StateFlow<SessionDetail?> = _selected.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    fun open(session: SessionEntity) {
        viewModelScope.launch {
            _loading.value = true
            val samples = withContext(Dispatchers.IO) { sessionDao.samplesForSession(session.id) }
            val tripName = session.tripId?.let { id -> tripDao.getById(id)?.name }
            val zones = if (profile.maxHeartRateBpm > 0) {
                HrZones.timeInZones(samples.map { it.heartRateBpm }, profile.maxHeartRateBpm)
            } else {
                emptyMap()
            }
            val fit = withContext(Dispatchers.IO) {
                File(exportsDir, "session-${session.id}.fit").takeIf { it.exists() }
            }
            _selected.value = SessionDetail(session, samples, tripName, zones, fit)
            _loading.value = false
        }
    }

    /** Removes the session, its samples and its exported FIT file. */
    fun delete(session: SessionEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                sessionDao.deleteSession(session.id)
                File(exportsDir, "session-${session.id}.fit").delete()
            }
            _selected.value = null
        }
    }

    fun close() {
        _selected.value = null
    }

    class Factory(
        private val profile: ProfileEntity,
        private val database: PouifteDatabase,
        private val exportsDir: File,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HistoryViewModel(profile, database, exportsDir) as T
    }
}
