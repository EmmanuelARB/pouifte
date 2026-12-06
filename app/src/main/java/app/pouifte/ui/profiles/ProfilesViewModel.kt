package app.pouifte.ui.profiles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.pouifte.data.ProfileEntity
import app.pouifte.data.ProfileRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfilesUiState(
    val profiles: List<ProfileEntity> = emptyList(),
    val selectedId: Long? = null,
) {
    val selected: ProfileEntity? get() = profiles.firstOrNull { it.id == selectedId }
}

class ProfilesViewModel(private val repository: ProfileRepository) : ViewModel() {
    val state: StateFlow<ProfilesUiState> =
        combine(repository.observeProfiles, repository.observeLastProfileId) { profiles, selectedId ->
            ProfilesUiState(profiles, selectedId)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfilesUiState())

    fun select(profile: ProfileEntity) {
        viewModelScope.launch { repository.select(profile.id) }
    }

    /** Saves a new or edited profile; returns null on success or an error message. */
    suspend fun save(profile: ProfileEntity): String? = try {
        repository.upsert(profile)
        null
    } catch (e: IllegalArgumentException) {
        e.message
    }

    class Factory(private val repository: ProfileRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ProfilesViewModel(repository) as T
    }
}
