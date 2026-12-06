package app.pouifte.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** Small key-value preferences: last selected profile, image step. */
class SettingsStore(private val context: Context) {
    private val lastProfileId = longPreferencesKey("last_profile_id")

    val observeLastProfileId: Flow<Long?>
        get() = context.settingsDataStore.data.map { p -> p[lastProfileId] }

    suspend fun setLastProfileId(id: Long?) {
        context.settingsDataStore.edit { p ->
            if (id == null) p.remove(lastProfileId) else p[lastProfileId] = id
        }
    }
}
