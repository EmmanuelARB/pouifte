package app.pouifte

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import app.pouifte.data.KeysStore
import app.pouifte.data.PouifteDatabase
import app.pouifte.data.ProfileRepository
import app.pouifte.data.SettingsStore
import app.pouifte.data.TripFiles
import app.pouifte.data.TripRepository
import app.pouifte.ui.profiles.ProfilesScreen
import app.pouifte.ui.profiles.ProfilesViewModel
import app.pouifte.ui.trips.TripsScreen
import app.pouifte.ui.trips.TripsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    private val database by lazy {
        Room.databaseBuilder(this, PouifteDatabase::class.java, "pouifte.db").build()
    }
    private val settings by lazy { SettingsStore(this) }
    private val profileRepository by lazy { ProfileRepository(database.profileDao(), settings) }
    private val tripRepository by lazy { TripRepository(database.tripDao(), TripFiles(this)) }
    private val keysStore by lazy { KeysStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme { PouifteNav() }
        }
    }

    @Composable
    private fun PouifteNav() {
        val navController = rememberNavController()
        NavHost(navController, startDestination = "profiles") {
            composable("profiles") {
                val profilesViewModel: ProfilesViewModel =
                    viewModel(factory = ProfilesViewModel.Factory(profileRepository))
                val state by profilesViewModel.state.collectAsStateWithLifecycle()
                ProfilesScreen(
                    state = state,
                    onSelect = { profile ->
                        profilesViewModel.select(profile)
                        navController.navigate("trips/${profile.id}")
                    },
                    onSave = { profilesViewModel.save(it) },
                    onDelete = { profile ->
                        lifecycleScope.launch {
                            // Room cascades the trip rows; their files must go the same way,
                            // so collect the trips before deleting the profile.
                            val trips = database.tripDao().observeForProfile(profile.id).first()
                            profileRepository.delete(profile)
                            trips.forEach { tripRepository.files.delete(it.id) }
                        }
                    },
                )
            }
            composable("trips/{profileId}") { entry ->
                val profileId = entry.arguments?.getString("profileId")?.toLongOrNull() ?: return@composable
                val profilesViewModel: ProfilesViewModel =
                    viewModel(factory = ProfilesViewModel.Factory(profileRepository))
                val profilesState by profilesViewModel.state.collectAsStateWithLifecycle()
                val profile = profilesState.profiles.firstOrNull { it.id == profileId }
                val tripsViewModel: TripsViewModel = remember(profileId) {
                    // remember + manual construction: the profile list is small and cached.
                    TripsViewModel(
                        profile ?: app.pouifte.data.ProfileEntity(
                            id = profileId, name = "?", riderMassKg = 75.0,
                            riderHeightM = 1.75, createdAtMs = 0,
                        ),
                        tripRepository,
                        keysStore,
                    )
                }
                val tripsState by tripsViewModel.state.collectAsStateWithLifecycle()
                TripsScreen(
                    profileName = profile?.name ?: "?",
                    state = tripsState,
                    onBack = { navController.popBackStack() },
                    onSearch = { tripsViewModel.search(it) },
                    onCreate = { start, end ->
                        tripsViewModel.createTrip(start, end) { /* trip appears in the list */ }
                    },
                    onStartPreparation = { trip ->
                        // Wired to the preparation service once it exists; for now it flips the
                        // status so the flow is visible end to end.
                        lifecycleScope.launch { tripRepository.updateStatus(trip.id, app.pouifte.data.TripStatus.PREPARING) }
                    },
                    onDelete = { tripsViewModel.delete(it) },
                )
            }
        }
    }

    override fun onDestroy() {
        database.close()
        super.onDestroy()
    }
}
