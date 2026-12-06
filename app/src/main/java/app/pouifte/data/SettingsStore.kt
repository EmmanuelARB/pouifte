package app.pouifte.data

import android.content.Context
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** Small key-value preferences: last selected profile, image step. */
class SettingsStore(private val context: Context) {
    private val lastProfileId = longPreferencesKey("last_profile_id")

    private val imageStepKmKey = doublePreferencesKey("image_step_km")

    /** Distance between two street images, in km; read when a trip is prepared. */
    val observeImageStepKm: Flow<Double>
        get() = context.settingsDataStore.data.map { p -> p[imageStepKmKey] ?: DEFAULT_IMAGE_STEP_KM }

    suspend fun imageStepKm(): Double = observeImageStepKm.first()

    suspend fun setImageStepKm(km: Double) {
        require(km in IMAGE_STEP_CHOICES_KM) { "unsupported image step $km" }
        context.settingsDataStore.edit { p -> p[imageStepKmKey] = km }
    }

    val observeLastProfileId: Flow<Long?>
        get() = context.settingsDataStore.data.map { p -> p[lastProfileId] }

    suspend fun setLastProfileId(id: Long?) {
        context.settingsDataStore.edit { p ->
            if (id == null) p.remove(lastProfileId) else p[lastProfileId] = id
        }
    }

    companion object {
        const val DEFAULT_IMAGE_STEP_KM = 1.0
        val IMAGE_STEP_CHOICES_KM = listOf(0.5, 1.0, 2.0, 5.0)
    }
}
