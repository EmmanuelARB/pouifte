package app.pouifte

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import app.pouifte.data.PouifteDatabase
import app.pouifte.data.ProfileRepository
import app.pouifte.data.SettingsStore
import app.pouifte.ui.profiles.ProfilesScreen
import app.pouifte.ui.profiles.ProfilesViewModel
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    private val database by lazy {
        Room.databaseBuilder(this, PouifteDatabase::class.java, "pouifte.db").build()
    }
    private val repository by lazy {
        ProfileRepository(database.profileDao(), SettingsStore(this))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                val profilesViewModel: ProfilesViewModel =
                    viewModel(factory = ProfilesViewModel.Factory(repository))
                val state by profilesViewModel.state.collectAsStateWithLifecycle()
                ProfilesScreen(
                    state = state,
                    onSelect = { profilesViewModel.select(it) },
                    onSave = { profilesViewModel.save(it) },
                    onDelete = { profile ->
                        lifecycleScope.launch { repository.delete(profile) }
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        database.close()
        super.onDestroy()
    }
}
